import importlib.util
import sqlite3
import sys
import unittest
from contextlib import contextmanager
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch
from uuid import UUID

from fastapi import FastAPI, HTTPException
from fastapi.testclient import TestClient
from sqlalchemy.exc import IntegrityError


def cargar_cuentas():
    ruta = Path(__file__).resolve().parents[1] / "routers" / "cuentas.py"
    spec = importlib.util.spec_from_file_location("cuentas_bajo_prueba", ruta)
    modulo = importlib.util.module_from_spec(spec)

    def sin_sesion_real(*args):
        raise AssertionError("Estas pruebas no usan Supabase")

    with patch.dict(sys.modules, {
        "database": SimpleNamespace(engine=None),
        "routers.auth": SimpleNamespace(obtener_usuario=sin_sesion_real),
        "routers.session": SimpleNamespace(require_user_id=sin_sesion_real),
    }):
        spec.loader.exec_module(modulo)
    return modulo


cuentas = cargar_cuentas()


class EdicionCuentasTest(unittest.TestCase):
    def setUp(self):
        self.usuario = UUID(int=1)
        self.otro = UUID(int=2)
        self.cuenta = UUID(int=11)
        self.duplicado = UUID(int=12)
        self.archivada = UUID(int=13)
        self.ajena = UUID(int=14)
        self.sql = sqlite3.connect(":memory:", check_same_thread=False)
        self.sql.row_factory = sqlite3.Row
        self.addCleanup(self.sql.close)
        self.sql.executescript("""
            CREATE TABLE accounts (
                id TEXT PRIMARY KEY, user_id TEXT, name TEXT, type TEXT, currency TEXT,
                opening_on TEXT, opening_balance TEXT, status TEXT
            );
            CREATE UNIQUE INDEX accounts_active_name
                ON accounts(user_id, currency, lower(trim(name))) WHERE status = 'ACTIVE';
            CREATE TABLE transactions (account_id TEXT, amount TEXT);
        """)
        self.sql.executemany("INSERT INTO accounts VALUES (?, ?, ?, ?, ?, ?, ?, ?)", [
            (str(self.cuenta), str(self.usuario), "Principal", "CASH", "PEN", "2026-01-01", "42.50", "ACTIVE"),
            (str(self.duplicado), str(self.usuario), "Reserva", "BANK", "PEN", "2026-01-01", "0.00", "ACTIVE"),
            (str(self.archivada), str(self.usuario), "Archivada", "CASH", "PEN", "2026-01-01", "0.00", "ARCHIVED"),
            (str(self.ajena), str(self.otro), "Otra", "CASH", "PEN", "2026-01-01", "1.00", "ACTIVE"),
        ])
        self.sql.execute("INSERT INTO transactions VALUES (?, ?)", (str(self.cuenta), "50.00"))
        self.sql.commit()
        self.consultas = []
        parche = patch.object(cuentas, "engine", SimpleNamespace(connect=self.conectar, begin=self.transaccion))
        parche.start()
        self.addCleanup(parche.stop)

        self.app = FastAPI()
        self.app.include_router(cuentas.router)
        self.app.dependency_overrides[cuentas.require_user_id] = lambda: self.usuario
        self.cliente = TestClient(self.app)
        self.addCleanup(self.cliente.close)

    @contextmanager
    def conectar(self):
        yield self

    @contextmanager
    def transaccion(self):
        with self.sql:
            yield self

    def execute(self, sentencia, params):
        sql = str(sentencia).replace("qori.", "")
        self.consultas.append((sql, params))
        valores = {k: str(v) if isinstance(v, UUID) else v for k, v in params.items()}
        try:
            row = self.sql.execute(sql, valores).fetchone()
        except sqlite3.IntegrityError as error:
            # Simula el diagnóstico que psycopg devuelve para el índice de nombres activos.
            diagnostico = SimpleNamespace(diag=SimpleNamespace(constraint_name="accounts_active_name"))
            raise IntegrityError(sql, params, diagnostico) from error
        return Resultado(dict(row) if row is not None else None)

    def ruta(self, id=None):
        return f"/cuentas/{id or self.cuenta}"

    def test_consulta_los_datos_actuales_de_la_cuenta(self):
        respuesta = self.cliente.get(self.ruta())
        self.assertEqual(respuesta.status_code, 200)
        self.assertEqual(respuesta.json(), {
            "id": str(self.cuenta), "name": "Principal", "type": "CASH",
            "currency": "PEN", "opening_on": "2026-01-01",
        })
        self.assertTrue(self.consultas[0][0].lstrip().startswith("SELECT"))

    def test_actualiza_metadatos_sin_cambiar_identidad_saldo_ni_movimientos(self):
        respuesta = self.cliente.patch(self.ruta(), json={"name": "  Cuenta diaria  ", "type": "BANK"})
        self.assertEqual(respuesta.status_code, 200)
        self.assertEqual(respuesta.json(), {
            "id": str(self.cuenta), "name": "Cuenta diaria", "type": "BANK",
            "currency": "PEN", "opening_on": "2026-01-01",
        })
        actual = self.sql.execute("SELECT * FROM accounts WHERE id = ?", (str(self.cuenta),)).fetchone()
        self.assertEqual((actual["user_id"], actual["opening_balance"], actual["status"]),
                         (str(self.usuario), "42.50", "ACTIVE"))
        self.assertEqual([tuple(fila) for fila in self.sql.execute("SELECT * FROM transactions")],
                         [(str(self.cuenta), "50.00")])
        self.assertEqual(len(self.consultas), 1)

    def test_cuentas_ajenas_archivadas_o_inexistentes_comparten_el_404(self):
        for id in (self.ajena, self.archivada, UUID(int=99)):
            with self.subTest(id=id):
                consulta = self.cliente.get(self.ruta(id))
                edicion = self.cliente.patch(self.ruta(id), json={"name": "Cambio", "type": "BANK"})
                self.assertEqual((consulta.status_code, edicion.status_code), (404, 404))
                self.assertEqual(consulta.json(), edicion.json())

    def test_rechaza_campos_financieros_y_datos_invalidos(self):
        validos = {"name": "Mi cuenta", "type": "CASH"}
        for datos in (
            {"name": "  ", "type": "CASH"}, {"name": "x" * 121, "type": "BANK"},
            {"name": "Cuenta", "type": "CRYPTO"}, {"name": "Cuenta"},
            {**validos, "opening_balance": "1.00"}, {**validos, "currency": "USD"},
            {**validos, "opening_on": "2026-02-01"}, {**validos, "status": "ARCHIVED"},
            {**validos, "user_id": str(self.otro)}, {**validos, "id": str(self.ajena)},
        ):
            self.assertEqual(self.cliente.patch(self.ruta(), json=datos).status_code, 422, datos)
        self.assertEqual(self.cliente.get("/cuentas/invalida").status_code, 422)
        self.assertEqual(self.consultas, [])

    def test_nombre_duplicado_da_409_y_conserva_la_cuenta(self):
        respuesta = self.cliente.patch(self.ruta(), json={"name": " RESERVA ", "type": "BANK"})
        self.assertEqual(respuesta.status_code, 409)
        self.assertEqual(self.cliente.get(self.ruta()).json()["name"], "Principal")

    def test_sesion_invalida_no_accede_a_base_de_datos(self):
        def denegar():
            raise HTTPException(401, "Sesión inválida")

        self.app.dependency_overrides[cuentas.require_user_id] = denegar
        self.assertEqual(self.cliente.get(self.ruta()).status_code, 401)
        self.assertEqual(self.cliente.patch(self.ruta(), json={"name": "Cambio", "type": "BANK"}).status_code, 401)
        self.assertEqual(self.consultas, [])


class Resultado:
    def __init__(self, row):
        self.row = row

    def mappings(self):
        return self

    def one_or_none(self):
        return self.row
