import sqlite3
import unittest
from contextlib import closing
from datetime import date
from unittest.mock import Mock, patch
from uuid import UUID

from fastapi import FastAPI, HTTPException
from fastapi.testclient import TestClient
from sqlalchemy.exc import SQLAlchemyError

from test_movimientos import movimientos


class HistorialMovimientosTest(unittest.TestCase):
    # Prepara un cliente autenticado y respuestas SQL simuladas para el historial.
    def setUp(self):
        self.usuario = UUID(int=1)
        self.otro = UUID(int=2)
        self.cuenta = UUID(int=11)
        self.archivada = UUID(int=12)
        self.cuenta_ajena = UUID(int=13)

        app = FastAPI()
        app.include_router(movimientos.router)
        app.dependency_overrides[movimientos.require_user_id] = lambda: self.usuario
        self.app = app
        self.cliente = TestClient(app)
        self.addCleanup(self.cliente.close)

        self.motor = Mock()
        contexto = self.motor.connect.return_value
        contexto.__enter__ = Mock(return_value=Mock())
        contexto.__exit__ = Mock(return_value=False)
        self.conexion = contexto.__enter__.return_value
        self.conexion.execute.side_effect = self.ejecutar_sql
        parche = patch.object(movimientos, "engine", self.motor)
        parche.start()
        self.addCleanup(parche.stop)

    # Genera un UUID determinista para poblar y comparar los fixtures.
    @staticmethod
    def id(numero):
        return str(UUID(int=numero))

    # Ejecuta la consulta del historial contra una base SQLite temporal de solo lectura.
    def ejecutar_sql(self, sentencia, parametros):
        sql = str(sentencia).replace("qori.", "")
        self.assertTrue(sql.lstrip().startswith("SELECT"))
        with closing(sqlite3.connect(":memory:")) as conexion:
            conexion.row_factory = sqlite3.Row
            conexion.executescript("""
                CREATE TABLE accounts(id, user_id, name, currency, status);
                CREATE TABLE categories(id, user_id, type, name, is_system);
                CREATE TABLE transactions(
                    id, user_id, account_id, category_id, type, occurred_on, amount, description, status
                );
            """)
            conexion.executemany("INSERT INTO accounts VALUES (?, ?, ?, ?, ?)", [
                (str(self.cuenta), str(self.usuario), "Efectivo", "PEN", "ACTIVE"),
                (str(self.archivada), str(self.usuario), "Ahorros", "USD", "ARCHIVED"),
                (str(self.cuenta_ajena), str(self.otro), "Cuenta ajena", "PEN", "ACTIVE"),
            ])
            conexion.executemany("INSERT INTO categories VALUES (?, ?, ?, ?, ?)", [
                (self.id(21), None, "INCOME", "Ingresos", 1),
                (self.id(22), str(self.usuario), "EXPENSE", "Alimentación", 0),
                (self.id(23), str(self.otro), "EXPENSE", "Categoría ajena", 0),
            ])
            conexion.executemany("INSERT INTO transactions VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", [
                (self.id(31), str(self.usuario), str(self.cuenta), self.id(21), "INCOME", "2026-01-03", "100.00", None, "CONFIRMED"),
                (self.id(32), str(self.usuario), str(self.cuenta), self.id(22), "EXPENSE", "2026-01-03", "15.25", "Almuerzo", "CONFIRMED"),
                (self.id(33), str(self.usuario), str(self.archivada), self.id(21), "INCOME", "2026-01-01", "70.00", None, "CONFIRMED"),
                (self.id(34), str(self.usuario), str(self.cuenta), self.id(22), "EXPENSE", "2026-01-04", "4.00", None, "PENDING"),
                (self.id(35), str(self.otro), str(self.cuenta_ajena), self.id(23), "EXPENSE", "2026-01-05", "9.00", None, "CONFIRMED"),
                (self.id(36), str(self.usuario), str(self.cuenta), self.id(22), "EXPENSE", "2026-01-06", "5.00", None, "CANCELLED"),
                (self.id(37), str(self.usuario), str(self.cuenta), self.id(23), "EXPENSE", "2026-01-01", "1.00", None, "CONFIRMED"),
            ])
            conexion.execute("ALTER TABLE transactions ADD COLUMN source TEXT NOT NULL DEFAULT 'MANUAL'")
            conexion.execute("PRAGMA query_only = ON")
            filas = [dict(fila) for fila in conexion.execute(
                sql, {k: str(v) if isinstance(v, (UUID, date)) else v for k, v in parametros.items()}
            )]
        return Resultado(filas)

    # Consulta el historial y verifica que la respuesta sea correcta y de solo lectura.
    def consultar(self, **params):
        respuesta = self.cliente.get("/movimientos", params=params)
        self.assertEqual(respuesta.status_code, 200, respuesta.text)
        self.motor.begin.assert_not_called()
        return respuesta.json()

    # Verifica que el filtro por tipo incluya anulados y marque las acciones disponibles.
    def test_filtra_por_tipo(self):
        items = self.consultar(tipo="EXPENSE")["items"]
        self.assertEqual([fila["id"] for fila in items], [self.id(36), self.id(32), self.id(37)])
        self.assertEqual(items[0]["status"], "CANCELLED")
        self.assertFalse(items[0]["can_manage"])
        self.assertEqual(items[1]["description"], "Almuerzo")
        self.assertEqual(items[1]["amount"], "15.25")
        self.assertEqual(items[1]["category"], "Alimentación")
        self.assertTrue(items[1]["can_manage"])

    # Verifica el filtro por cuenta e incluye cuentas archivadas como opciones.
    def test_filtra_por_cuenta_y_devuelve_opciones_incluida_archivada(self):
        data = self.consultar(cuenta_id=str(self.archivada), incluir_cuentas=True)
        self.assertEqual([fila["id"] for fila in data["items"]], [self.id(33)])
        self.assertEqual(data["items"][0]["account"]["currency"], "USD")
        self.assertEqual({cuenta["id"] for cuenta in data["accounts"]}, {
            str(self.cuenta), str(self.archivada)
        })

    # Verifica filtros inclusivos de fecha y su combinación con otros filtros.
    def test_filtra_por_fechas_inclusivas_y_combina_filtros(self):
        data = self.consultar(desde="2026-01-03", hasta="2026-01-03", tipo="INCOME", cuenta_id=str(self.cuenta))
        self.assertEqual([fila["id"] for fila in data["items"]], [self.id(31)])
        self.assertEqual(data["items"][0]["occurred_on"], "2026-01-03")
        self.assertEqual(len(self.consultar(hasta="2026-01-01")["items"]), 2)

    # Verifica el aislamiento por titular y la inclusión de anulados, pero no pendientes.
    def test_aisla_titular_e_incluye_anulados_sin_mostrar_pendientes(self):
        filas = self.consultar()["items"]
        self.assertEqual({fila["id"] for fila in filas}, {self.id(i) for i in (31, 32, 33, 36, 37)})
        self.assertIsNone(next(fila["category"] for fila in filas if fila["id"] == self.id(37)))
        self.app.dependency_overrides[movimientos.require_user_id] = lambda: self.otro
        self.assertEqual([fila["id"] for fila in self.consultar()["items"]], [self.id(35)])

    # Verifica las respuestas para historiales vacíos y cuentas ajenas.
    def test_historial_vacio_y_cuenta_ajena(self):
        self.assertEqual(self.consultar(cuenta_id=str(self.cuenta_ajena)), {
            "items": [], "next_cursor": None, "accounts": None
        })
        self.assertEqual(self.consultar(desde="2026-02-01")["items"], [])

    # Verifica el orden estable y la paginación cuando las fechas coinciden.
    def test_orden_estable_y_paginacion_en_empates(self):
        resultado = []
        filtros = {"limite": 1}
        for _ in range(5):
            data = self.consultar(**filtros)
            resultado.extend(fila["id"] for fila in data["items"])
            cursor = data["next_cursor"]
            if cursor is not None:
                filtros.update(antes_fecha=cursor["occurred_on"], antes_id=cursor["id"])
        self.assertIsNone(cursor)
        self.assertEqual(resultado, [self.id(i) for i in (36, 32, 31, 37, 33)])

    # Verifica que parámetros inválidos fallen y que errores SQL devuelvan 503.
    def test_entradas_invalidas_y_error_de_base_de_datos(self):
        for params in (
            {"tipo": "TRANSFER"}, {"cuenta_id": "invalido"}, {"desde": "2026-02-31"},
            {"desde": "2026-01-04", "hasta": "2026-01-01"},
            {"antes_fecha": "2026-01-03"}, {"limite": 101},
        ):
            with self.subTest(params=params):
                self.assertEqual(self.cliente.get("/movimientos", params=params).status_code, 422)
        self.motor.connect.assert_not_called()
        self.conexion.execute.side_effect = SQLAlchemyError()
        self.assertEqual(self.cliente.get("/movimientos").status_code, 503)

    # Verifica que una sesión no autenticada sea rechazada antes de consultar SQL.
    def test_rechaza_una_sesion_no_autenticada_antes_de_consultar(self):
        # Simula la dependencia de autenticación rechazando todas las solicitudes.
        def denegar():
            raise HTTPException(401, "Sesión inválida")

        self.app.dependency_overrides[movimientos.require_user_id] = denegar
        self.assertEqual(self.cliente.get("/movimientos").status_code, 401)
        self.motor.connect.assert_not_called()


class Resultado(list):
    # Devuelve el objeto como resultado mappings de SQLAlchemy.
    def mappings(self):
        return self

    # Devuelve todas las filas guardadas en el resultado.
    def all(self):
        return self
