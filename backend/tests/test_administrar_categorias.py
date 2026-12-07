import importlib.util
import sqlite3
import sys
import unittest
from contextlib import contextmanager
from datetime import date
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch
from uuid import UUID

from fastapi import FastAPI, HTTPException
from fastapi.testclient import TestClient
from sqlalchemy.exc import IntegrityError

from test_movimientos import movimientos


def cargar_categorias():
    ruta = Path(__file__).resolve().parents[1] / "routers" / "categorias.py"
    spec = importlib.util.spec_from_file_location("categorias_bajo_prueba", ruta)
    modulo = importlib.util.module_from_spec(spec)

    def sin_sesion_real():
        raise AssertionError("Estas pruebas no usan Supabase")

    with patch.dict(sys.modules, {
        "database": SimpleNamespace(engine=None),
        "routers.session": SimpleNamespace(require_user_id=sin_sesion_real),
    }):
        spec.loader.exec_module(modulo)
    return modulo


categorias = cargar_categorias()


class AdministrarCategoriasTest(unittest.TestCase):
    def setUp(self):
        self.usuario, self.otro = UUID(int=1), UUID(int=2)
        self.propia, self.ajena, self.sistema, self.reserva = (UUID(int=n) for n in range(11, 15))
        self.cuenta, self.movimiento = UUID(int=21), UUID(int=22)
        self.sql = sqlite3.connect(":memory:", check_same_thread=False)
        self.sql.row_factory = sqlite3.Row
        self.addCleanup(self.sql.close)
        self.sql.executescript("""
            CREATE TABLE profiles(user_id TEXT PRIMARY KEY);
            CREATE TABLE categories (
                id TEXT PRIMARY KEY DEFAULT (lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) ||
                   '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6)))),
                user_id TEXT, name TEXT, type TEXT, is_system BOOLEAN DEFAULT 0,
                status TEXT DEFAULT 'ACTIVE', archived_at TEXT
            );
            CREATE UNIQUE INDEX categories_user_name ON categories(user_id,type,lower(trim(name)))
                WHERE NOT is_system AND status = 'ACTIVE';
            CREATE TABLE accounts(id, user_id, name, currency, status, opening_on);
            CREATE TABLE transactions (
                id, user_id, account_id, category_id, type, amount, occurred_on, description,
                status, idempotency_key, request_hash
            );
        """)
        self.sql.executemany("INSERT INTO profiles VALUES (?)", [(str(self.usuario),), (str(self.otro),)])
        self.sql.executemany("""
            INSERT INTO categories (id,user_id,name,type,is_system) VALUES (?,?,?, 'INCOME', ?)
        """, [
            (str(self.propia), str(self.usuario), "Salario", 0),
            (str(self.ajena), str(self.otro), "Ajena", 0),
            (str(self.sistema), None, "Común", 1),
            (str(self.reserva), str(self.usuario), "Reserva", 0),
        ])
        self.sql.execute("INSERT INTO accounts VALUES (?, ?, 'Principal', 'PEN', 'ACTIVE', '2024-01-01')",
                         (str(self.cuenta), str(self.usuario)))
        self.sql.execute("""
            INSERT INTO transactions VALUES (?, ?, ?, ?, 'INCOME', '19.25', '2024-01-01',
                NULL, 'CONFIRMED', NULL, NULL)
        """, (str(self.movimiento), str(self.usuario), str(self.cuenta), str(self.propia)))
        self.sql.execute("ALTER TABLE transactions ADD COLUMN source TEXT NOT NULL DEFAULT 'MANUAL'")
        self.sql.commit()
        self.consultas = []
        motor = SimpleNamespace(connect=self.conectar, begin=self.transaccion)
        self.app = FastAPI()
        for modulo in (categorias, movimientos):
            parche = patch.object(modulo, "engine", motor)
            parche.start()
            self.addCleanup(parche.stop)
            self.app.include_router(modulo.router)
            self.app.dependency_overrides[modulo.require_user_id] = lambda: self.usuario
        self.cliente = TestClient(self.app)
        self.addCleanup(self.cliente.close)

    @contextmanager
    def conectar(self):
        yield self

    @contextmanager
    def transaccion(self):
        with self.sql:
            yield self

    def execute(self, sentencia, params=None):
        sql = str(sentencia)
        self.consultas.append(sql)
        if "SET TRANSACTION" in sql or "pg_advisory_xact_lock" in sql:
            return Resultado([])
        comando = (sql.replace("qori.", "").replace("FOR UPDATE", "")
                   .replace("FOR SHARE", "").replace("btrim(", "trim("))
        valores = {k: str(v) if isinstance(v, UUID) else v for k, v in params.items()}
        try:
            filas = self.sql.execute(comando, valores).fetchall()
            if "SELECT opening_on" in sql:
                return Resultado([(date.fromisoformat(fila[0]),) for fila in filas])
            return Resultado(filas)
        except sqlite3.IntegrityError as error:
            diagnostico = SimpleNamespace(diag=SimpleNamespace(constraint_name="categories_user_name"))
            raise IntegrityError(sql, params, diagnostico) from error

    def listar(self, administracion=False, tipo="INCOME"):
        ruta = "/categorias/administracion" if administracion else "/categorias"
        respuesta = self.cliente.get(ruta, params={"tipo": tipo})
        self.assertEqual(respuesta.status_code, 200)
        return respuesta.json()

    def desactivar(self, id=None):
        return self.cliente.patch(f"/categorias/{id or self.propia}/desactivar")

    def test_crea_categoria_propia_recorta_nombre_y_la_incluye_en_el_selector(self):
        nueva = self.cliente.post("/categorias", json={"name": "  Compras  ", "type": "EXPENSE"})
        self.assertEqual(nueva.status_code, 201)
        datos = nueva.json()
        self.assertEqual(datos["name"], "Compras")
        self.assertFalse(datos["is_system"])
        self.assertEqual(datos["status"], "ACTIVE")
        self.assertEqual(self.listar(tipo="EXPENSE"), [{"id": datos["id"], "name": "Compras"}])

    def test_renombra_sin_cambiar_el_uuid_tipo_o_movimiento_historico(self):
        previo = tuple(self.sql.execute("SELECT * FROM transactions").fetchone())
        respuesta = self.cliente.patch(f"/categorias/{self.propia}", json={"name": "Nómina"})
        self.assertEqual(respuesta.status_code, 200)
        self.assertEqual(respuesta.json()["id"], str(self.propia))
        self.assertEqual(tuple(self.sql.execute("""
            SELECT type,name FROM categories WHERE id = ?
        """, (str(self.propia),)).fetchone()), ("INCOME", "Nómina"))
        self.assertEqual(tuple(self.sql.execute("SELECT * FROM transactions").fetchone()), previo)
        historial = self.cliente.get("/movimientos").json()["items"]
        self.assertEqual([(m["id"], m["category"], m["amount"]) for m in historial], [
            (str(self.movimiento), "Nómina", "19.25")
        ])

    def test_desactivacion_repetida_conserva_historial_y_excluye_del_selector(self):
        self.assertEqual(self.desactivar().status_code, 204)
        self.assertEqual(self.desactivar().status_code, 204)
        self.assertEqual(sum("UPDATE qori.categories" in sql for sql in self.consultas), 1)
        opciones = self.listar()
        self.assertNotIn(str(self.propia), {item["id"] for item in opciones})
        administradas = {item["id"]: item for item in self.listar(administracion=True)}
        self.assertEqual(administradas[str(self.propia)]["status"], "ARCHIVED")
        self.assertTrue(administradas[str(self.sistema)]["is_system"])
        self.assertNotIn(str(self.ajena), administradas)

        historial = self.cliente.get("/movimientos").json()["items"]
        self.assertEqual([(m["id"], m["category"], m["amount"]) for m in historial], [
            (str(self.movimiento), "Salario", "19.25")
        ])
        nuevo = self.cliente.post("/movimientos/ingresos", json={
            "account_id": str(self.cuenta), "category_id": str(self.propia),
            "amount": "2.00", "occurred_on": "2024-01-01", "request_id": str(UUID(int=50))
        })
        self.assertEqual(nuevo.status_code, 422)
        self.assertEqual(nuevo.json()["detail"], "Selecciona una categoría de ingreso válida.")
        self.assertFalse(any("INSERT INTO qori.transactions" in sql for sql in self.consultas))

    def test_rechaza_modificar_ajenas_o_del_sistema(self):
        for id in (self.ajena, self.sistema, UUID(int=99)):
            with self.subTest(id=id):
                self.assertEqual(self.cliente.patch(f"/categorias/{id}", json={"name": "Cambio"}).status_code, 404)
                self.assertEqual(self.desactivar(id).status_code, 404)
        self.assertEqual({fila["name"] for fila in self.listar()}, {"Salario", "Común", "Reserva"})

    def test_valida_nombre_tipo_y_campos_protegidos(self):
        for datos in (
            {"name": "  ", "type": "INCOME"},
            {"name": "x" * 101, "type": "EXPENSE"},
            {"name": "Válido", "type": "TRANSFER"},
            {"name": "Válido", "type": "INCOME", "is_system": True},
        ):
            self.assertEqual(self.cliente.post("/categorias", json=datos).status_code, 422)
        self.assertEqual(self.cliente.patch(f"/categorias/{self.propia}", json={
            "name": "Cambio", "type": "EXPENSE",
        }).status_code, 422)
        self.assertEqual(self.consultas, [])

    def test_indice_impide_duplicados_propios_del_mismo_tipo(self):
        self.assertEqual(self.cliente.post("/categorias", json={"name": " salario ", "type": "INCOME"}).status_code, 409)
        self.assertEqual(self.cliente.post("/categorias", json={"name": " salario ", "type": "EXPENSE"}).status_code, 201)
        self.assertEqual(self.cliente.patch(f"/categorias/{self.propia}", json={"name": " RESERVA "}).status_code, 409)

    def dar_nombre_al_sistema(self, name="  SuElDo  "):
        self.sql.execute("UPDATE categories SET name = ? WHERE id = ?", (name, str(self.sistema)))
        self.sql.commit()

    def test_creacion_rechaza_nombre_del_sistema_activo_del_mismo_tipo(self):
        self.dar_nombre_al_sistema()
        respuesta = self.cliente.post("/categorias", json={"name": "  sueldo  ", "type": "INCOME"})
        self.assertEqual(respuesta.status_code, 409)
        self.assertEqual(respuesta.json(), {"detail": categorias.DUPLICATE_CATEGORY_NAME})
        self.assertFalse(any("INSERT INTO qori.categories" in sql for sql in self.consultas))
        self.assertEqual(self.cliente.post("/categorias", json={
            "name": "SUELDO", "type": "EXPENSE",
        }).status_code, 201)

    def test_renombrar_rechaza_nombre_del_sistema_y_conserva_el_nombre_original(self):
        self.dar_nombre_al_sistema()
        respuesta = self.cliente.patch(f"/categorias/{self.propia}", json={"name": "  SUELDO "})
        self.assertEqual(respuesta.status_code, 409)
        self.assertEqual(respuesta.json(), {"detail": categorias.DUPLICATE_CATEGORY_NAME})
        nombres = {item["id"]: item["name"] for item in self.listar(administracion=True)}
        self.assertEqual(nombres[str(self.propia)], "Salario")

    def test_categoria_del_sistema_archivada_y_categoria_ajena_no_reservan_nombres(self):
        self.dar_nombre_al_sistema()
        self.sql.execute("UPDATE categories SET status = 'ARCHIVED', archived_at = CURRENT_TIMESTAMP WHERE id = ?",
                         (str(self.sistema),))
        self.sql.commit()
        self.assertEqual(self.cliente.post("/categorias", json={
            "name": "Sueldo", "type": "INCOME",
        }).status_code, 201)
        self.assertEqual(self.cliente.patch(f"/categorias/{self.propia}", json={"name": "  AJENA  "}).status_code, 200)

    def test_duplicado_historico_puede_conservarse_o_renombrarse_sin_tocar_movimientos(self):
        self.dar_nombre_al_sistema("  SALARIO  ")
        previo = tuple(self.sql.execute("SELECT * FROM transactions").fetchone())
        sin_cambio = self.cliente.patch(f"/categorias/{self.propia}", json={"name": "Salario"})
        self.assertEqual(sin_cambio.status_code, 200)
        self.assertFalse(any("UPDATE qori.categories" in sql for sql in self.consultas))

        cambio = self.cliente.patch(f"/categorias/{self.propia}", json={"name": "Nómina"})
        self.assertEqual(cambio.status_code, 200)
        self.assertEqual(cambio.json()["id"], str(self.propia))
        self.assertEqual(tuple(self.sql.execute("SELECT * FROM transactions").fetchone()), previo)

    def test_operacion_pendiente_impide_desactivar(self):
        self.sql.execute("UPDATE transactions SET status = 'PENDING'")
        self.sql.commit()
        respuesta = self.desactivar()
        self.assertEqual(respuesta.status_code, 409)
        self.assertIn(str(self.propia), {item["id"] for item in self.listar()})

    def test_usuario_sin_sesion_no_llega_a_la_base_de_datos(self):
        def denegar():
            raise HTTPException(401, "Sesión inválida")

        self.app.dependency_overrides[categorias.require_user_id] = denegar
        self.assertEqual(self.cliente.get("/categorias/administracion?tipo=INCOME").status_code, 401)
        self.assertEqual(self.desactivar().status_code, 401)
        self.assertEqual(self.consultas, [])


class Resultado:
    def __init__(self, rows):
        self.rows = rows

    def mappings(self):
        return self

    def __iter__(self):
        return (dict(row) for row in self.rows)

    def all(self):
        return list(self)

    def one_or_none(self):
        return dict(self.rows[0]) if self.rows else None

    def scalar_one_or_none(self):
        return self.rows[0][0] if self.rows else None

    def scalar_one(self):
        return self.rows[0][0]
