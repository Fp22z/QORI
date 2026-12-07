import importlib.util
import sqlite3
import sys
from decimal import Decimal
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch
from uuid import UUID

from fastapi import HTTPException
from sqlalchemy.exc import IntegrityError, SQLAlchemyError

from test_corregir_movimientos import MovimientosConDatos, Resultado, uid


def cargar_presupuestos():
    ruta = Path(__file__).resolve().parents[1] / "routers" / "presupuestos.py"
    spec = importlib.util.spec_from_file_location("presupuestos_bajo_prueba", ruta)
    modulo = importlib.util.module_from_spec(spec)

    def sin_sesion_real():
        raise AssertionError("Estas pruebas no usan Supabase")

    with patch.dict(sys.modules, {
        "database": SimpleNamespace(engine=None),
        "routers.session": SimpleNamespace(require_user_id=sin_sesion_real),
    }):
        spec.loader.exec_module(modulo)
    return modulo


presupuestos = cargar_presupuestos()


class PresupuestosTest(MovimientosConDatos):
    def setUp(self):
        super().setUp()
        self.sql.executescript("""
            CREATE TABLE profiles(user_id TEXT PRIMARY KEY);
            CREATE TABLE budgets (
                id TEXT PRIMARY KEY DEFAULT (lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) ||
                   '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6)))),
                user_id TEXT NOT NULL, category_id TEXT, account_id TEXT, month_start TEXT NOT NULL, currency TEXT NOT NULL,
                amount TEXT NOT NULL, alert_threshold_percent INTEGER NOT NULL, status TEXT DEFAULT 'ACTIVE'
            );
            CREATE UNIQUE INDEX budgets_category_all_accounts ON budgets(user_id, month_start, currency, category_id)
                WHERE category_id IS NOT NULL AND account_id IS NULL;
            CREATE UNIQUE INDEX budgets_category_by_account ON budgets(user_id, month_start, currency, category_id, account_id)
                WHERE account_id IS NOT NULL;
            CREATE UNIQUE INDEX budgets_general ON budgets(user_id, month_start, currency)
                WHERE category_id IS NULL;
        """)
        self.sql.executemany("INSERT INTO profiles VALUES (?)", [(uid(100),), (uid(200),)])
        self.sql.executemany("INSERT INTO categories VALUES (?, ?, ?, ?, ?, ?)", [
            (uid(41), None, "EXPENSE", "Transporte", 1, "ACTIVE"),
            (uid(42), uid(200), "EXPENSE", "Ajena", 0, "ACTIVE"),
            (uid(43), uid(100), "EXPENSE", "Archivada", 0, "ARCHIVED"),
        ])
        self.sql.executemany("INSERT INTO accounts VALUES (?, ?, ?, ?, '2020-01-01', ?, 0)", [
            (uid(51), uid(100), "Banco", "PEN", "ACTIVE"),
            (uid(52), uid(100), "Dólares", "USD", "ACTIVE"),
            (uid(53), uid(100), "Antigua", "PEN", "ARCHIVED"),
            (uid(54), uid(200), "Ajena", "PEN", "ACTIVE"),
        ])
        self.sql.commit()
        parche = patch.object(presupuestos, "engine", SimpleNamespace(connect=self.conectar, begin=self.transaccion))
        parche.start()
        self.addCleanup(parche.stop)
        self.app.include_router(presupuestos.router)
        self.autenticar(100)

    def execute(self, sentencia, params=None):
        sql = str(sentencia).replace("qori.", "")
        if "FROM budgets b" in sql:
            filas = self.sql.execute(sql, {"user_id": str(params["user_id"])}).fetchall()
            return Resultado([dict(fila) for fila in filas])
        try:
            return super().execute(sentencia, params)
        except sqlite3.IntegrityError as error:
            indice = "budgets_category_by_account" if "budgets.account_id" in str(error) else "budgets_category_all_accounts"
            diagnostico = SimpleNamespace(diag=SimpleNamespace(constraint_name=indice))
            raise IntegrityError(str(sentencia), params, diagnostico) from error

    def autenticar(self, titular):
        self.app.dependency_overrides[presupuestos.require_user_id] = lambda: UUID(uid(titular))

    def crear(self, **cambios):
        datos = {"category_id": uid(3), "month_start": "2026-12-01", "currency": "PEN", "amount": "120.25"}
        return self.cliente.post("/presupuestos", json={**datos, **cambios})

    def listar(self):
        respuesta = self.cliente.get("/presupuestos")
        self.assertEqual(respuesta.status_code, 200)
        return respuesta.json()

    def test_crea_presupuesto_propio_y_del_sistema_sin_afectar_saldo_o_movimientos(self):
        saldo = self.saldo()
        movimientos = self.sql.execute("SELECT count(*) FROM transactions").fetchone()[0]
        propia = self.crear()
        sistema = self.crear(category_id=uid(41), currency="USD")
        self.assertEqual((propia.status_code, sistema.status_code), (201, 201), sistema.text)
        contenido = {fila["currency"]: fila for fila in self.listar()}
        self.assertEqual(contenido["PEN"], propia.json())
        self.assertIsNone(contenido["PEN"]["account_id"])
        self.assertIsNone(contenido["USD"]["account_id"])
        self.assertEqual(contenido["USD"], sistema.json())
        self.assertEqual(contenido["PEN"]["month_start"], "2026-12-01")
        self.assertEqual(Decimal(contenido["PEN"]["amount"]), Decimal("120.25"))
        self.assertEqual(contenido["USD"]["category_name"], "Transporte")
        self.assertEqual(self.saldo(), saldo)
        self.assertEqual(self.sql.execute("SELECT count(*) FROM transactions").fetchone()[0], movimientos)
        self.assertEqual(self.sql.execute("SELECT DISTINCT alert_threshold_percent FROM budgets").fetchone()[0], 100)

    def test_rechaza_importes_periodos_monedas_y_campos_invalidos(self):
        for cambio in ({"amount": "0"}, {"amount": "-3"}, {"amount": "12.345"},
                       {"month_start": "2026-12-15"}, {"month_start": "2026-02-30"},
                       {"currency": "EUR"}, {"category_id": None}, {"user_id": uid(200)}):
            with self.subTest(cambio=cambio):
                self.assertEqual(self.crear(**cambio).status_code, 422)
        self.assertEqual(self.listar(), [])

    def test_rechaza_categorias_de_ingreso_ajenas_archivadas_o_inexistentes(self):
        for id in (2, 42, 43, 999):
            with self.subTest(id=id):
                self.assertEqual(self.crear(category_id=uid(id)).status_code, 422)
        self.assertEqual(self.listar(), [])

    def test_un_presupuesto_por_usuario_categoria_mes_y_moneda_incluso_inactivo(self):
        self.assertEqual(self.crear().status_code, 201)
        self.assertEqual(self.crear(amount="500").status_code, 409)
        self.sql.execute("UPDATE budgets SET status = 'INACTIVE'")
        self.sql.commit()
        self.assertEqual(self.crear().status_code, 409)
        self.assertEqual(self.crear(currency="USD").status_code, 201)
        self.assertEqual(self.crear(month_start="2027-01-01").status_code, 201)
        self.assertEqual(self.crear(category_id=uid(41)).status_code, 201)
        self.assertEqual(len(self.listar()), 4)

    def test_listado_aislado_y_presupuesto_global_heredado(self):
        propia = self.crear(category_id=uid(41)).json()
        self.sql.execute("""
            INSERT INTO budgets (user_id,month_start,currency,amount,alert_threshold_percent)
            VALUES (?, '2026-12-01', 'PEN', '50', 100)
        """, (uid(100),))
        self.sql.commit()
        self.autenticar(200)
        self.assertEqual(self.listar(), [])
        ajena = self.crear(category_id=uid(41))
        self.assertEqual(ajena.status_code, 201)
        self.assertNotEqual(ajena.json()["id"], propia["id"])
        self.autenticar(100)
        listado = self.listar()
        self.assertEqual(len(listado), 2)
        self.assertIn(propia, listado)
        self.assertTrue(any(fila["category_id"] is None and fila["category_name"] is None for fila in listado))

    def test_coexisten_presupuestos_generales_y_por_cuentas_distintas(self):
        self.assertEqual(self.crear().status_code, 201)
        for cuenta in (1, 51):
            respuesta = self.crear(account_id=uid(cuenta))
            self.assertEqual(respuesta.status_code, 201, respuesta.text)
            self.assertEqual(respuesta.json()["account_id"], uid(cuenta))
            self.assertEqual(self.crear(account_id=uid(cuenta), amount="130").status_code, 409)
        self.assertEqual(self.crear(account_id=uid(52), currency="USD").status_code, 201)
        self.assertEqual(self.crear(account_id=None).status_code, 409)
        self.assertEqual({fila["account_name"] for fila in self.listar()}, {None, "Caja", "Banco", "Dólares"})

    def test_rechaza_cuentas_ajenas_archivadas_inexistentes_y_moneda_ajena(self):
        for cuenta in (53, 54, 99):
            respuesta = self.crear(account_id=uid(cuenta))
            self.assertEqual(respuesta.status_code, 422)
            self.assertIn("cuenta activa", respuesta.json()["detail"])
        respuesta = self.crear(account_id=uid(52))
        self.assertEqual(respuesta.status_code, 422)
        self.assertIn("moneda", respuesta.json()["detail"])
        self.assertEqual(self.crear(account_id="inválido").status_code, 422)
        self.assertEqual(self.listar(), [])

    def test_mantiene_el_nombre_de_una_cuenta_archivada_y_aisla_el_listado(self):
        creado = self.crear(account_id=uid(51)).json()
        self.sql.execute("UPDATE accounts SET status = 'ARCHIVED' WHERE id = ?", (uid(51),))
        self.sql.commit()
        self.assertEqual(self.listar(), [creado])
        self.assertEqual(creado["account_name"], "Banco")
        self.autenticar(200)
        self.assertEqual(self.listar(), [])

    def test_rechaza_sesion_invalida_y_reporta_fallo_de_base_de_datos(self):
        def denegar():
            raise HTTPException(401, "Sesión inválida")

        self.app.dependency_overrides[presupuestos.require_user_id] = denegar
        self.assertEqual(self.crear().status_code, 401)
        self.assertEqual(self.cliente.get("/presupuestos").status_code, 401)
        self.autenticar(100)
        with patch.object(self, "execute", side_effect=SQLAlchemyError("Error aislado")):
            self.assertEqual(self.crear().status_code, 503)
            self.assertEqual(self.cliente.get("/presupuestos").status_code, 503)
