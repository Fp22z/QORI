import sqlite3
import unittest
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from datetime import date, datetime
from decimal import Decimal
from threading import RLock
from types import SimpleNamespace
from unittest.mock import patch
from uuid import UUID

from fastapi import FastAPI
from fastapi.testclient import TestClient

from test_movimientos import movimientos


# Convierte un entero en una cadena UUID determinista para las pruebas.
def uid(n):
    return str(UUID(int=n))


class MovimientosConDatos(unittest.TestCase):
    # Prepara movimientos y cuentas SQLite junto con el cliente de prueba.
    def setUp(self):
        self.sql = sqlite3.connect(":memory:", check_same_thread=False)
        self.sql.row_factory = sqlite3.Row
        self.addCleanup(self.sql.close)
        self.lock = RLock()
        self.escrituras = 0
        self.sql.executescript("""
            CREATE TABLE accounts(id, user_id, name, currency, opening_on, status, opening_balance);
            CREATE TABLE categories(id, user_id, type, name, is_system, status);
            CREATE TABLE transactions(id PRIMARY KEY, user_id, account_id, category_id, type, amount,
                occurred_on, status, source, updated_at, idempotency_key, request_hash, description);
            CREATE TABLE internal_transfers(user_id, from_account_id, to_account_id, amount, status);
            CREATE TABLE goal_reservations(account_id, amount, status);
        """)
        self.sql.execute("INSERT INTO accounts VALUES (?, ?, 'Caja', 'PEN', '2020-01-01', 'ACTIVE', 10)",
                         (uid(1), uid(100)))
        self.sql.executemany("INSERT INTO categories VALUES (?, ?, ?, ?, ?, ?)", [
            (uid(2), None, "INCOME", "Sueldo", 1, "ACTIVE"),
            (uid(3), uid(100), "EXPENSE", "Alimentos", 0, "ACTIVE"),
            (uid(4), uid(200), "INCOME", "Ajena", 0, "ACTIVE"),
            (uid(5), uid(100), "INCOME", "Archivada", 0, "ARCHIVED"),
            (uid(6), uid(100), "INCOME", "Otra", 0, "ACTIVE"),
        ])
        self.sql.executemany("""
            INSERT INTO transactions VALUES (?, ?, ?, ?, ?, ?, '2024-01-01', 'CONFIRMED',
                  'MANUAL', '2024-01-02T12:00:00+00:00', ?, ?, NULL)
        """, [
            (uid(11), uid(100), uid(1), uid(2), "INCOME", 50, uid(21), "huella-original"),
            (uid(12), uid(100), uid(1), uid(3), "EXPENSE", 20, uid(22), "gasto-original"),
        ])
        self.sql.execute("ALTER TABLE transactions ADD COLUMN cancelled_at TEXT")
        self.sql.execute("INSERT INTO goal_reservations VALUES (?, 5, 'ACTIVE')", (uid(1),))
        self.sql.commit()

        motor = SimpleNamespace(connect=self.conectar, begin=self.transaccion)
        parche = patch.object(movimientos, "engine", motor)
        parche.start()
        self.addCleanup(parche.stop)
        self.app = FastAPI()
        self.app.include_router(movimientos.router)
        self.app.dependency_overrides[movimientos.require_user_id] = lambda: UUID(uid(100))
        self.cliente = TestClient(self.app)
        self.addCleanup(self.cliente.close)

    # Proporciona una conexión simulada protegida por el bloqueo de prueba.
    @contextmanager
    def conectar(self):
        with self.lock:
            yield self

    # Simula una transacción serializada, ya que SQLite no implementa FOR UPDATE.
    @contextmanager
    def transaccion(self):
        # Simula la exclusión de las filas. SQLite no ejecuta FOR UPDATE.
        with self.lock, self.sql:
            yield self

    # Ejecuta la consulta simulada y adapta UUID, fechas e importes a sus tipos.
    def execute(self, sentencia, params=None):
        sql = str(sentencia)
        if "SET TRANSACTION" in sql:
            return Resultado([])
        sql = sql.replace("qori.", "").replace("FOR UPDATE", "").replace("FOR SHARE", "")
        params = {k: str(v) if isinstance(v, (UUID, date, Decimal)) else v for k, v in params.items()}
        cursor = self.sql.execute(sql, params)
        if sql.lstrip().startswith("UPDATE transactions"):
            self.escrituras += 1
            self.sql.execute("UPDATE transactions SET updated_at = ? WHERE id = ?",
                             (f"2024-01-03T12:00:{self.escrituras:02d}+00:00", params["movement_id"]))
        filas = []
        for fila in cursor.fetchall():
            datos = dict(fila)
            for llave in ("opening_on", "occurred_on"):
                if llave in datos:
                    datos[llave] = date.fromisoformat(datos[llave])
            if "updated_at" in datos:
                datos["updated_at"] = datetime.fromisoformat(datos["updated_at"])
            if "amount" in datos:
                datos["amount"] = Decimal(str(datos["amount"]))
            if datos.get("category_id") is not None:
                datos["category_id"] = UUID(datos["category_id"])
            filas.append(datos)
        return Resultado(filas)

    # Construye la ruta de corrección para el movimiento indicado.
    def ruta(self, n):
        return f"/movimientos/{uid(n)}/correccion"

    # Obtiene los datos actuales del movimiento y aplica cambios opcionales.
    def datos(self, n=11, **cambios):
        detalle = self.cliente.get(self.ruta(n))
        self.assertEqual(detalle.status_code, 200, detalle.text)
        datos = detalle.json()
        self.assertEqual(datos["account"]["id"], uid(1))
        return {k: datos[k] for k in ("revision", "category_id", "occurred_on", "amount")} | cambios

    # Calcula el saldo disponible de la cuenta de prueba.
    def saldo(self):
        return self.execute(movimientos.AVAILABLE_BALANCE_SQL, {
            "user_id": uid(100), "account_id": uid(1)
        }).scalar_one()

class CorregirMovimientosTest(MovimientosConDatos):
    # Verifica que corregir un ingreso conserve identidad, confirmación e historial.
    def test_corrige_ingreso_conservando_identidad_confirmacion_e_historial(self):
        self.assertEqual(self.saldo(), 35)
        datos = self.datos(amount="45", category_id=uid(6), occurred_on="2024-02-01")
        respuesta = self.cliente.patch(self.ruta(11), json=datos)
        self.assertEqual(respuesta.status_code, 200, respuesta.text)
        self.assertEqual(respuesta.json(), {"id": uid(11)})
        self.assertEqual(self.saldo(), 30)
        self.assertEqual(tuple(self.sql.execute("""
            SELECT idempotency_key, request_hash, account_id, type FROM transactions WHERE id = ?
        """, (uid(11),)).fetchone()), (uid(21), "huella-original", uid(1), "INCOME"))
        confirmacion = self.cliente.get(f"/movimientos/confirmaciones/{uid(21)}").json()
        self.assertEqual((confirmacion["id"], confirmacion["estado"]), (uid(11), "CONFIRMED"))
        historial = self.cliente.get("/movimientos").json()["items"]
        self.assertEqual([(m["id"], m["amount"], m["category"]) for m in historial], [
            (uid(11), "45", "Otra"), (uid(12), "20", "Alimentos")
        ])

    # Verifica que un gasto pueda corregirse hasta consumir el saldo disponible exacto.
    def test_corrige_gasto_por_diferencia_hasta_saldo_disponible_cero(self):
        respuesta = self.cliente.patch(self.ruta(12), json=self.datos(12, amount="55"))
        self.assertEqual(respuesta.status_code, 200, respuesta.text)
        self.assertEqual(self.saldo(), 0)

    # Verifica que los cambios que excedan el saldo disponible se rechacen sin escribir.
    def test_rechaza_incremento_de_gasto_o_reduccion_de_ingreso_insuficiente(self):
        for n, importe in ((12, "56"), (11, "14")):
            respuesta = self.cliente.patch(self.ruta(n), json=self.datos(n, amount=importe))
            self.assertEqual(respuesta.status_code, 422)
            self.assertEqual(respuesta.json()["detail"]["code"], "SALDO_INSUFICIENTE")
        self.assertEqual(self.saldo(), 35)
        self.assertEqual(self.escrituras, 0)

    # Verifica que no se corrijan movimientos ajenos, incompatibles o de cuentas archivadas.
    def test_rechaza_otro_titular_movimientos_incompatibles_y_cuenta_archivada(self):
        datos = self.datos(amount="42")
        self.app.dependency_overrides[movimientos.require_user_id] = lambda: UUID(uid(200))
        self.assertEqual(self.cliente.get(self.ruta(11)).status_code, 404)
        self.assertEqual(self.cliente.patch(self.ruta(11), json=datos).status_code, 404)
        self.app.dependency_overrides[movimientos.require_user_id] = lambda: UUID(uid(100))

        for status, source in (("PENDING", "MANUAL"), ("CANCELLED", "MANUAL"), ("CONFIRMED", "RECURRING")):
            self.sql.execute("UPDATE transactions SET status=?, source=? WHERE id=?", (status, source, uid(11)))
            self.sql.commit()
            self.assertEqual(self.cliente.patch(self.ruta(11), json=datos).status_code, 409)
        self.sql.execute("UPDATE transactions SET status='CONFIRMED', source='MANUAL' WHERE id=?", (uid(11),))
        self.sql.execute("UPDATE accounts SET status='ARCHIVED'")
        self.sql.commit()
        self.assertEqual(self.cliente.get(self.ruta(11)).status_code, 409)
        self.assertEqual(self.cliente.patch(self.ruta(11), json=datos).status_code, 409)
        self.assertEqual(self.escrituras, 0)

    # Verifica la categoría, fecha e importe y que la cuenta original no se pueda cambiar.
    def test_valida_categoria_fecha_importe_y_cuenta_fija(self):
        for cambio in (
            {"category_id": uid(3)}, {"category_id": uid(4)}, {"category_id": uid(5)},
            {"occurred_on": "2019-01-01"}, {"occurred_on": "2999-01-01"},
            {"amount": "0"}, {"amount": "1.234"}, {"account_id": uid(9)}, {"type": "EXPENSE"},
        ):
            datos = self.datos(amount="45") | cambio
            self.assertEqual(self.cliente.patch(self.ruta(11), json=datos).status_code, 422, cambio)
        self.assertEqual(self.escrituras, 0)

    # Verifica que los reintentos no repitan cambios y las revisiones obsoletas no sobrescriban.
    def test_reintento_no_reaplica_y_revision_obsoleta_no_sobrescribe(self):
        primero = self.datos(amount="40")
        self.assertEqual(self.cliente.patch(self.ruta(11), json=primero).status_code, 200)
        self.assertEqual(self.cliente.patch(self.ruta(11), json=primero).status_code, 200)
        self.assertEqual(self.escrituras, 1)
        segundo = self.datos(amount="41")
        self.assertEqual(self.cliente.patch(self.ruta(11), json=segundo).status_code, 200)
        self.assertEqual(self.cliente.patch(self.ruta(11), json=primero).status_code, 409)
        self.assertEqual(self.saldo(), 26)
        self.assertEqual(self.escrituras, 2)

    # Verifica que dos correcciones con la misma revisión solo permitan guardar una.
    def test_correcciones_concurrentes_con_la_misma_revision(self):
        datos = self.datos()
        with ThreadPoolExecutor(max_workers=2) as executor:
            # Envía una corrección con el importe indicado usando la misma revisión.
            def guardar(importe):
                return self.cliente.patch(self.ruta(11), json={**datos, "amount": importe}).status_code
            estados = list(executor.map(guardar, ("40", "45")))
        self.assertCountEqual(estados, [200, 409])
        self.assertEqual(self.escrituras, 1)


    # Verifica que correcciones concurrentes de cuentas compartan el saldo disponible.
    def test_correcciones_de_movimientos_distintos_comparten_el_saldo_disponible(self):
        solicitudes = [(11, self.datos(11, amount="25")), (12, self.datos(12, amount="40"))]

        # Envía una corrección a la ruta del movimiento recibido.
        def guardar(solicitud):
            n, datos = solicitud
            return self.cliente.patch(self.ruta(n), json=datos).status_code

        with ThreadPoolExecutor(max_workers=2) as executor:
            estados = list(executor.map(guardar, solicitudes))
        self.assertCountEqual(estados, [200, 422])
        self.assertEqual(self.escrituras, 1)
        self.assertIn(self.saldo(), (10, 15))


class Resultado:
    # Conserva las filas que devolverá la consulta simulada.
    def __init__(self, filas):
        self.filas = filas

    # Devuelve este resultado como mappings de SQLAlchemy.
    def mappings(self):
        return self

    # Devuelve todas las filas simuladas.
    def all(self):
        return self.filas

    # Devuelve la primera fila o None si está vacío.
    def one_or_none(self):
        return self.filas[0] if self.filas else None

    # Devuelve el primer valor escalar o None si no hay fila.
    def scalar_one_or_none(self):
        return self.scalar_one() if self.filas else None

    # Devuelve el primer valor de la primera fila simulada.
    def scalar_one(self):
        return next(iter(self.filas[0].values()))
