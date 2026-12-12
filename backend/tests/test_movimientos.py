import importlib.util
import sqlite3
import sys
import unittest
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing, contextmanager
from datetime import date
from decimal import Decimal
from hashlib import sha256
from pathlib import Path
from threading import Barrier, Lock
from types import SimpleNamespace
from unittest.mock import MagicMock, Mock, patch
from uuid import uuid4

from fastapi import FastAPI, HTTPException
from fastapi.testclient import TestClient


# Carga el router de movimientos con dependencias externas sustituidas.
def cargar_movimientos():
    ruta = Path(__file__).resolve().parents[1] / "routers" / "movimientos.py"
    spec = importlib.util.spec_from_file_location("movimientos_bajo_prueba", ruta)
    modulo = importlib.util.module_from_spec(spec)

    # Impide que la prueba consulte una sesión real de Supabase.
    def sin_sesion_real():
        raise AssertionError("Estas pruebas no usan Supabase")

    with patch.dict(sys.modules, {
        "database": SimpleNamespace(engine=None),
        "routers.session": SimpleNamespace(require_user_id=sin_sesion_real),
    }):
        spec.loader.exec_module(modulo)
    return modulo


movimientos = cargar_movimientos()


# Prepara una respuesta simulada con el valor escalar indicado.
def escalar(valor):
    return Mock(**{"scalar_one.return_value": valor, "scalar_one_or_none.return_value": valor})


class RegistroGastosTest(unittest.TestCase):
    # Inicializa identificadores y fecha base para probar el registro de gastos.
    def setUp(self):
        self.usuario_id = uuid4()
        self.cuenta_id = uuid4()
        self.categoria_id = uuid4()
        self.movimiento_id = uuid4()
        self.apertura = date(2020, 1, 1)

    # Construye una solicitud de gasto con el importe indicado.
    def gasto(self, importe):
        return movimientos.CreateExpenseRequest(
            account_id=self.cuenta_id, category_id=self.categoria_id,
            occurred_on=self.apertura, amount=Decimal(importe), request_id=uuid4(),
        )

    # Crea un motor y conexión simulados con las respuestas SQL recibidas.
    def motor_simulado(self, *respuestas):
        motor = Mock()
        contexto = MagicMock()
        motor.begin.return_value = contexto
        conexion = contexto.__enter__.return_value
        conexion.execute.side_effect = respuestas
        return motor, conexion

    # Registra un gasto con saldo simulado y devuelve la respuesta y consultas.
    def registrar_con_saldo(self, gasto, saldo):
        motor, conexion = self.motor_simulado(
            None, None, Mock(**{"mappings.return_value.one_or_none.return_value": None}),
            escalar(self.apertura), escalar(self.categoria_id),
            escalar(saldo), escalar(self.movimiento_id),
        )
        with patch.object(movimientos, "engine", motor):
            respuesta = movimientos.create_expense(gasto, self.usuario_id)
        return respuesta, conexion.execute.call_args_list

    # Verifica que un gasto se registre cuando el saldo cubre el importe, incluso exacto.
    def test_registra_si_el_saldo_es_suficiente_o_exacto(self):
        for importe in ("70.00", "100.00"):
            with self.subTest(importe=importe):
                respuesta, consultas = self.registrar_con_saldo(self.gasto(importe), Decimal("100.00"))
                self.assertEqual(respuesta.model_dump(), {"id": self.movimiento_id})
                self.assertEqual(str(consultas[0].args[0]), "SET TRANSACTION ISOLATION LEVEL READ COMMITTED")
                self.assertIn("pg_advisory_xact_lock", str(consultas[1].args[0]))
                self.assertIn("FOR UPDATE", str(consultas[3].args[0]))
                consulta_saldo, parametros = consultas[5].args
                self.assertIn(":account_id", str(consulta_saldo))
                self.assertIn(":user_id", str(consulta_saldo))
                self.assertEqual(parametros, {"account_id": self.cuenta_id, "user_id": self.usuario_id})
                self.assertIn("INSERT INTO qori.transactions", str(consultas[6].args[0]))

    # Verifica que un gasto superior al saldo se rechace sin insertar movimientos.
    def test_rechaza_saldo_insuficiente_sin_insertar(self):
        motor, conexion = self.motor_simulado(
            None, None, Mock(**{"mappings.return_value.one_or_none.return_value": None}),
            escalar(self.apertura), escalar(self.categoria_id), escalar(Decimal("100.00")),
        )
        with patch.object(movimientos, "engine", motor), self.assertRaises(HTTPException) as error:
            movimientos.create_expense(self.gasto("100.01"), self.usuario_id)

        self.assertEqual(error.exception.status_code, 422)
        self.assertEqual(error.exception.detail["code"], "SALDO_INSUFICIENTE")
        self.assertEqual(conexion.execute.call_count, 6)

    # Verifica que un reintento devuelva el movimiento existente sin consultar el saldo.
    def test_reintento_devuelve_id_existente_sin_consultar_saldo(self):
        gasto = self.gasto("100.00")
        datos = f"EXPENSE|{gasto.account_id}|{gasto.category_id}|{gasto.occurred_on}|{gasto.amount:.2f}"
        previo = {"id": self.movimiento_id, "request_hash": sha256(datos.encode()).hexdigest()}
        motor, conexion = self.motor_simulado(
            None, None, Mock(**{"mappings.return_value.one_or_none.return_value": previo}),
        )
        with patch.object(movimientos, "engine", motor):
            respuesta = movimientos.create_expense(gasto, self.usuario_id)

        self.assertEqual(respuesta.id, self.movimiento_id)
        self.assertEqual(conexion.execute.call_count, 3)

    # Verifica que el saldo incluya solo movimientos confirmados y reservas activas propias.
    def test_formula_usa_confirmados_y_reservas_activas(self):
        _, consultas = self.registrar_con_saldo(self.gasto("10"), Decimal("117"))
        sql = str(consultas[5].args[0]).replace("qori.", "")
        # Datos sintéticos en un SELECT, sin tablas persistentes ni conexión al proyecto.
        datos = """
            WITH accounts(id, user_id, opening_balance, status) AS (
                VALUES ('cuenta', 'usuario', 100, 'ACTIVE')
            ), transactions(account_id, user_id, type, amount, status) AS (
                VALUES ('cuenta', 'usuario', 'INCOME', 40, 'CONFIRMED'),
                       ('cuenta', 'usuario', 'EXPENSE', 20, 'CONFIRMED'),
                       ('cuenta', 'usuario', 'EXPENSE', 40, 'PENDING'),
                       ('cuenta', 'otro', 'INCOME', 90, 'CONFIRMED')
            ), internal_transfers(from_account_id, to_account_id, user_id, amount, status) AS (
                VALUES ('otra', 'cuenta', 'usuario', 15, 'CONFIRMED'),
                       ('cuenta', 'otra', 'usuario', 11, 'CONFIRMED'),
                       ('cuenta', 'otra', 'usuario', 50, 'CANCELLED')
            ), goal_reservations(account_id, amount, status) AS (
                VALUES ('cuenta', 7, 'ACTIVE'), ('cuenta', 30, 'REVERSED'),
                       ('otra', 50, 'ACTIVE')
            )
        """
        with closing(sqlite3.connect(":memory:")) as conexion:
            saldo, = conexion.execute(datos + sql, {
                "account_id": "cuenta", "user_id": "usuario"
            }).fetchone()
        self.assertEqual(saldo, 117)

    # Verifica que dos gastos simultáneos compartan el bloqueo y no gasten el mismo saldo.
    def test_dos_gastos_simulados_comparten_el_bloqueo_de_cuenta(self):
        saldo = Decimal("100")
        bloqueo = Lock()
        antes_del_bloqueo = Barrier(2)
        insertados = []

        # Simula una transacción que mantiene el bloqueo de la cuenta hasta finalizar.
        @contextmanager
        def transaccion():
            nonlocal saldo
            conexion = Mock()
            cuenta_bloqueada = False
            importe = None

            # Simula cada consulta, el bloqueo y la inserción del gasto.
            def ejecutar(sentencia, parametros=None):
                nonlocal cuenta_bloqueada, importe
                sql = str(sentencia)
                if "idempotency_key = :key" in sql:
                    return Mock(**{"mappings.return_value.one_or_none.return_value": None})
                if "FOR UPDATE" in sql:
                    antes_del_bloqueo.wait(timeout=5)
                    cuenta_bloqueada = bloqueo.acquire(timeout=5)
                    self.assertTrue(cuenta_bloqueada)
                    return escalar(self.apertura)
                if "FOR SHARE" in sql:
                    return escalar(self.categoria_id)
                if "SELECT a.opening_balance" in sql:
                    self.assertTrue(cuenta_bloqueada)
                    return escalar(saldo)
                if "INSERT INTO qori.transactions" in sql:
                    self.assertTrue(cuenta_bloqueada)
                    importe = parametros["amount"]
                    return escalar(uuid4())
                self.assertTrue("SET TRANSACTION" in sql or "pg_advisory_xact_lock" in sql)

            conexion.execute.side_effect = ejecutar
            try:
                yield conexion
                if importe is not None:
                    saldo -= importe
                    insertados.append(importe)
            finally:
                if cuenta_bloqueada:
                    bloqueo.release()

        # Envía el gasto y devuelve el código de respuesta o el rechazo por saldo.
        def enviar(gasto):
            try:
                movimientos.create_expense(gasto, self.usuario_id)
                return 201
            except HTTPException as error:
                self.assertEqual(error.detail["code"], "SALDO_INSUFICIENTE")
                return error.status_code

        with patch.object(movimientos, "engine", SimpleNamespace(begin=transaccion)):
            with ThreadPoolExecutor(max_workers=2) as executor:
                estados = list(executor.map(enviar, (self.gasto("80"), self.gasto("80"))))

        self.assertCountEqual(estados, [201, 422])
        self.assertEqual(insertados, [Decimal("80")])
        self.assertEqual(saldo, Decimal("20"))


class ConsultaConfirmacionesTest(unittest.TestCase):
    # Prepara cliente, identidad y conexión para consultar confirmaciones.
    def setUp(self):
        self.usuario_id = uuid4()
        self.request_id = uuid4()
        self.movimiento_id = uuid4()
        self.ruta = f"/movimientos/confirmaciones/{self.request_id}"
        self.indeterminado = {
            "resultado": "INDETERMINADO", "id": None, "estado": None, "tipo": None
        }

        app = FastAPI()
        app.include_router(movimientos.router)
        app.dependency_overrides[movimientos.require_user_id] = lambda: self.usuario_id
        self.client = TestClient(app)
        self.addCleanup(self.client.close)

        self.motor = Mock()
        contexto = MagicMock()
        self.motor.connect.return_value = contexto
        self.conexion = contexto.__enter__.return_value
        parche = patch.object(movimientos, "engine", self.motor)
        parche.start()
        self.addCleanup(parche.stop)

    # Crea una fila UUID determinista para las respuestas de prueba.
    def simular_fila(self, titular, estado="CONFIRMED", tipo="EXPENSE"):
        # Ejecuta la consulta real sobre una fila sintética sin tablas persistentes.
        def ejecutar(sentencia, parametros):
            datos = """
                WITH transactions(user_id, idempotency_key, id, status, type) AS (
                    VALUES (:titular_fixture, :clave_fixture, :id_fixture, :estado_fixture, :tipo_fixture)
                )
            """
            sql = str(sentencia).replace("qori.transactions", "transactions")
            parametros_sql = {
                **parametros,
                "user_id": str(parametros["user_id"]),
                "titular_fixture": str(titular),
                "clave_fixture": str(self.request_id),
                "id_fixture": str(self.movimiento_id),
                "estado_fixture": estado,
                "tipo_fixture": tipo,
            }
            # Ejecuta el SELECT real contra una fila sintética, sin crear tablas.
            with closing(sqlite3.connect(":memory:")) as conexion:
                conexion.row_factory = sqlite3.Row
                fila = conexion.execute(datos + sql, parametros_sql).fetchone()
                return Mock(**{"mappings.return_value.one_or_none.return_value":
                               dict(fila) if fila is not None else None})

        self.conexion.execute.side_effect = ejecutar

    # Verifica que una clave propia registrada devuelva ID, estado y tipo.
    def test_consulta_confirmacion_registrada(self):
        self.simular_fila(self.usuario_id)
        respuesta = self.client.get(self.ruta)

        self.assertEqual(respuesta.status_code, 200)
        self.assertEqual(respuesta.json(), {
            "resultado": "REGISTRADO", "id": str(self.movimiento_id),
            "estado": "CONFIRMED", "tipo": "EXPENSE",
        })

    # Verifica que una clave inexistente se informe como indeterminada.
    def test_clave_inexistente_es_indeterminada(self):
        self.simular_fila(self.usuario_id)
        respuesta = self.client.get(f"/movimientos/confirmaciones/{uuid4()}")

        self.assertEqual(respuesta.status_code, 200)
        self.assertEqual(respuesta.json(), self.indeterminado)

    # Verifica que la clave de otro usuario no revele una confirmación registrada.
    def test_clave_de_otro_usuario_es_indeterminada(self):
        self.simular_fila(uuid4())
        respuesta = self.client.get(self.ruta)

        self.assertEqual(respuesta.status_code, 200)
        self.assertEqual(respuesta.json(), self.indeterminado)

    # Verifica que la respuesta conserve el estado y tipo almacenados.
    def test_conserva_estado_y_tipo_reales(self):
        for estado, tipo in (("PENDING", "INCOME"), ("CANCELLED", "EXPENSE")):
            with self.subTest(estado=estado, tipo=tipo):
                self.simular_fila(self.usuario_id, estado, tipo)
                respuesta = self.client.get(self.ruta)

                self.assertEqual(respuesta.status_code, 200)
                self.assertEqual(respuesta.json(), {
                    "resultado": "REGISTRADO", "id": str(self.movimiento_id),
                    "estado": estado, "tipo": tipo,
                })

    # Verifica que un UUID inválido produzca 422 sin consultar la base.
    def test_uuid_incorrecto_devuelve_422_sin_consultar(self):
        respuesta = self.client.get("/movimientos/confirmaciones/no-es-un-uuid")

        self.assertEqual(respuesta.status_code, 422)
        self.motor.connect.assert_not_called()

    # Verifica que la consulta use un único SELECT parametrizado y no abra transacción.
    def test_get_ejecuta_solo_un_select_parametrizado(self):
        self.simular_fila(self.usuario_id)
        respuesta = self.client.get(self.ruta)

        self.assertEqual(respuesta.status_code, 200)
        self.motor.connect.assert_called_once_with()
        self.motor.begin.assert_not_called()
        self.conexion.commit.assert_not_called()
        self.conexion.execute.assert_called_once()
        sentencia, parametros = self.conexion.execute.call_args.args
        self.assertTrue(str(sentencia).lstrip().startswith("SELECT"))
        self.assertEqual(parametros, {"user_id": self.usuario_id, "key": str(self.request_id)})
