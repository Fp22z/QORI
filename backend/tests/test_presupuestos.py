import importlib.util
import sqlite3
import sys
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
from pathlib import Path
from threading import Barrier
from types import SimpleNamespace
from unittest.mock import patch
from uuid import UUID

from fastapi import HTTPException
from sqlalchemy.exc import IntegrityError, SQLAlchemyError

from test_corregir_movimientos import MovimientosConDatos, Resultado, uid


# Importa el router de presupuestos con las dependencias externas sustituidas.
def cargar_presupuestos():
    ruta = Path(__file__).resolve().parents[1] / "routers" / "presupuestos.py"
    spec = importlib.util.spec_from_file_location("presupuestos_bajo_prueba", ruta)
    modulo = importlib.util.module_from_spec(spec)

    # Impide que las pruebas dependan de una sesión real de Supabase.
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
    # Prepara presupuestos, cuentas y categorías en SQLite para cada prueba.
    def setUp(self):
        super().setUp()
        self.bloqueos_ambito = []
        self.sql.executescript("""
            CREATE TABLE profiles(user_id TEXT PRIMARY KEY);
            CREATE TABLE budgets (
                id TEXT PRIMARY KEY DEFAULT (lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) ||
                   '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6)))),
                user_id TEXT NOT NULL, category_id TEXT, account_id TEXT, month_start TEXT NOT NULL, currency TEXT NOT NULL,
                amount TEXT NOT NULL, alert_threshold_percent INTEGER NOT NULL, status TEXT DEFAULT 'ACTIVE',
                deactivated_at TEXT, CHECK ((status = 'INACTIVE') = (deactivated_at IS NOT NULL))
            );
            CREATE UNIQUE INDEX budgets_category_all_accounts ON budgets(user_id, month_start, currency, category_id)
                WHERE category_id IS NOT NULL AND account_id IS NULL;
            CREATE UNIQUE INDEX budgets_category_by_account ON budgets(user_id, month_start, currency, category_id, account_id)
                WHERE account_id IS NOT NULL;
            CREATE UNIQUE INDEX budgets_general ON budgets(user_id, month_start, currency)
                WHERE category_id IS NULL;
        """)
        self.ejecutar_sql("005_presupuestos_activos.sql")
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

    # Ejecuta el script SQL de esquema solicitado sobre la base de prueba.
    def ejecutar_sql(self, nombre):
        ruta = Path(__file__).resolve().parents[2] / "BBDD" / nombre
        self.sql.executescript(ruta.read_text(encoding="utf-8").replace("qori.", ""))

    # Adapta las consultas del router a SQLite y simula conflictos de índices.
    def execute(self, sentencia, params=None):
        sql = str(sentencia).replace("qori.", "")
        if "pg_advisory_xact_lock(" in sql:
            self.bloqueos_ambito.append(params["key"])
            return Resultado([])
        if "FROM budgets b" in sql:
            filas = self.sql.execute(sql, {k: str(v) for k, v in params.items()}).fetchall()
            return Resultado([dict(fila) for fila in filas])
        try:
            return super().execute(sentencia, params)
        except sqlite3.IntegrityError as error:
            columnas = str(error)
            if "budgets.account_id" in columnas:
                indice = "budgets_category_by_account"
            elif "budgets.category_id" in columnas:
                indice = "budgets_category_all_accounts"
            else:
                indice = "budgets_general"
            diagnostico = SimpleNamespace(diag=SimpleNamespace(constraint_name=indice))
            raise IntegrityError(str(sentencia), params, diagnostico) from error

    # Sustituye la identidad autenticada por el titular indicado.
    def autenticar(self, titular):
        self.app.dependency_overrides[presupuestos.require_user_id] = lambda: UUID(uid(titular))

    # Crea un presupuesto con valores predeterminados y cambios opcionales.
    def crear(self, **cambios):
        datos = {"category_id": uid(3), "month_start": "2026-12-01", "currency": "PEN", "amount": "120.25"}
        return self.cliente.post("/presupuestos", json={**datos, **cambios})

    # Lista presupuestos y verifica que la consulta termine correctamente.
    def listar(self):
        respuesta = self.cliente.get("/presupuestos")
        self.assertEqual(respuesta.status_code, 200)
        return respuesta.json()

    # Verifica que presupuestos propios y del sistema no alteren movimientos ni saldos.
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

    # Verifica la creación de un presupuesto general mensual una vez por moneda.
    def test_hu21_crea_el_presupuesto_mensual_sin_categoria_una_vez_por_moneda(self):
        pen = self.crear(general=True, category_id=None)
        usd = self.crear(general=True, category_id=None, currency="USD")
        self.assertEqual((pen.status_code, usd.status_code), (201, 201))
        self.assertIsNone(pen.json()["category_id"])
        self.assertIsNone(pen.json()["account_id"])
        self.assertEqual(pen.json()["month_start"], "2026-12-01")
        self.assertEqual(self.crear(general=True, category_id=None).status_code, 409)

    # Verifica que importes, periodos, monedas y campos inválidos sean rechazados.
    def test_rechaza_importes_periodos_monedas_y_campos_invalidos(self):
        for cambio in ({"amount": "0"}, {"amount": "-3"}, {"amount": "12.345"},
                       {"month_start": "2026-12-15"}, {"month_start": "2026-02-30"},
                       {"currency": "EUR"}, {"category_id": None}, {"user_id": uid(200)}):
            with self.subTest(cambio=cambio):
                self.assertEqual(self.crear(**cambio).status_code, 422)
        self.assertEqual(self.listar(), [])

    # Verifica que solo se acepten categorías activas de gasto disponibles para el usuario.
    def test_rechaza_categorias_de_ingreso_ajenas_archivadas_o_inexistentes(self):
        for id in (2, 42, 43, 999):
            with self.subTest(id=id):
                self.assertEqual(self.crear(category_id=uid(id)).status_code, 422)
        self.assertEqual(self.listar(), [])

    # Verifica que presupuestos desactivados puedan recrearse conservando sus registros.
    def test_recrea_general_y_por_cuenta_sin_perder_inactivos(self):
        for ambito in ({}, {"account_id": uid(51)}):
            with self.subTest(ambito=ambito):
                primero = self.crear(**ambito).json()
                self.assertEqual(self.crear(**ambito).status_code, 409)
                self.assertEqual(self.desactivar(primero["id"]).status_code, 204)
                segundo = self.crear(**ambito)
                self.assertEqual(segundo.status_code, 201)
                self.assertNotEqual(primero["id"], segundo.json()["id"])
                self.assertEqual(self.crear(**ambito).status_code, 409)
                self.assertIn({**primero, "status": "INACTIVE"}, self.listar())
                self.assertIn(segundo.json(), self.listar())
        self.assertEqual(len(self.listar()), 4)

    # Verifica que las migraciones de índices reviertan transaccionalmente ante duplicados.
    def test_reversion_transaccional_se_detiene_si_hay_duplicados_historicos(self):
        self.ejecutar_sql("rollback/005_presupuestos_activos.sql")
        original = self.crear().json()
        self.assertEqual(self.desactivar(original["id"]).status_code, 204)
        self.assertEqual(self.crear().status_code, 409)

        self.ejecutar_sql("005_presupuestos_activos.sql")
        self.assertEqual(self.crear().status_code, 201)
        listado = self.listar()
        with self.assertRaises(sqlite3.IntegrityError):
            self.ejecutar_sql("rollback/005_presupuestos_activos.sql")
        self.sql.rollback()
        self.assertEqual(self.listar(), listado)
        self.assertEqual(self.crear().status_code, 409)

    # Verifica el aislamiento por titular y la presencia de presupuestos generales heredados.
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

    # Verifica que coexistan límites generales y por cuenta en ámbitos compatibles.
    def test_coexisten_presupuestos_generales_y_por_cuentas_distintas(self):
        self.assertEqual(self.crear(amount="300").status_code, 201)
        for cuenta in (1, 51):
            respuesta = self.crear(account_id=uid(cuenta))
            self.assertEqual(respuesta.status_code, 201, respuesta.text)
            self.assertEqual(respuesta.json()["account_id"], uid(cuenta))
            self.assertEqual(self.crear(account_id=uid(cuenta), amount="130").status_code, 409)
        self.assertEqual(self.crear(account_id=uid(52), currency="USD").status_code, 201)
        self.assertEqual(self.crear(account_id=None).status_code, 409)
        self.assertEqual({fila["account_name"] for fila in self.listar()}, {None, "Caja", "Banco", "Dólares"})

    # Verifica que se rechacen cuentas ajenas, archivadas, inexistentes o de otra moneda.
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

    # Verifica que el nombre de una cuenta archivada se conserve y el listado siga aislado.
    def test_mantiene_el_nombre_de_una_cuenta_archivada_y_aisla_el_listado(self):
        creado = self.crear(account_id=uid(51)).json()
        self.sql.execute("UPDATE accounts SET status = 'ARCHIVED' WHERE id = ?", (uid(51),))
        self.sql.commit()
        self.assertEqual(self.listar(), [creado])
        self.assertEqual(creado["account_name"], "Banco")
        self.autenticar(200)
        self.assertEqual(self.listar(), [])

    # Envía una actualización con el importe y versión anterior indicados.
    def editar(self, presupuesto_id, amount="180.50", previous_amount="120.25", **extras):
        return self.cliente.patch(f"/presupuestos/{presupuesto_id}", json={
            "amount": amount, "previous_amount": previous_amount, **extras,
        })

    # Envía la solicitud para desactivar el presupuesto indicado.
    def desactivar(self, presupuesto_id):
        return self.cliente.patch(f"/presupuestos/{presupuesto_id}/desactivar")

    # Verifica que editar solo cambie el importe en los ámbitos general y por cuenta.
    def test_edita_solo_importe_y_conserva_ambos_ambitos(self):
        general = self.crear().json()
        por_cuenta = self.crear(account_id=uid(51)).json()
        for original in (general, por_cuenta):
            with self.subTest(presupuesto=original["id"]):
                self.assertEqual(self.editar(original["id"]).status_code, 204)
                actual = next(fila for fila in self.listar() if fila["id"] == original["id"])
                self.assertEqual(actual, {**original, "amount": "180.50"})

    # Verifica que la edición rechace importes inválidos y cambios en campos inmutables.
    def test_rechaza_importe_invalido_y_campos_fijos_al_editar(self):
        original = self.crear().json()
        for cambios in ({"amount": "0"}, {"amount": "-1"}, {"amount": "5.555"},
                        {"amount": "100000000000000000.00"}, {"previous_amount": None},
                        {"category_id": uid(41)}, {"account_id": uid(51)}, {"currency": "USD"},
                        {"month_start": "2027-01-01"}, {"status": "INACTIVE"}):
            with self.subTest(cambios=cambios):
                self.assertEqual(self.editar(original["id"], **cambios).status_code, 422)
        self.assertEqual(self.listar(), [original])

    # Verifica que otro usuario no pueda editar ni desactivar presupuestos ajenos.
    def test_rechaza_editar_o_desactivar_presupuesto_ajeno_o_inexistente(self):
        original = self.crear().json()
        self.autenticar(200)
        for presupuesto in (original["id"], uid(999)):
            self.assertEqual(self.editar(presupuesto).status_code, 404)
            self.assertEqual(self.desactivar(presupuesto).status_code, 404)
        self.autenticar(100)
        self.assertEqual(self.listar(), [original])

    # Verifica que repetir una edición sea inocuo y que una versión obsoleta falle.
    def test_no_aplica_reintento_ni_sobrescribe_una_edicion_posterior(self):
        presupuesto = self.crear().json()["id"]
        self.assertEqual(self.editar(presupuesto).status_code, 204)
        cambios = self.sql.total_changes
        self.assertEqual(self.editar(presupuesto).status_code, 204)
        self.assertEqual(self.sql.total_changes, cambios)
        self.assertEqual(self.editar(presupuesto, amount="222.10", previous_amount="180.50").status_code, 204)
        self.assertEqual(self.editar(presupuesto).status_code, 409)
        self.assertEqual(self.listar()[0]["amount"], "222.10")

    # Verifica que desactivar conserve el presupuesto y que los reintentos no escriban.
    def test_desactiva_sin_borrar_presupuesto_e_ignora_repeticiones(self):
        original = self.crear(account_id=uid(51)).json()
        presupuesto = original["id"]
        self.assertEqual(self.desactivar(presupuesto).status_code, 204)
        fila = self.sql.execute("SELECT status, deactivated_at FROM budgets WHERE id = ?", (presupuesto,)).fetchone()
        self.assertEqual(fila["status"], "INACTIVE")
        self.assertIsNotNone(fila["deactivated_at"])
        cambios = self.sql.total_changes
        self.assertEqual(self.desactivar(presupuesto).status_code, 204)
        self.assertEqual(self.editar(presupuesto).status_code, 409)
        self.assertEqual(self.sql.total_changes, cambios)
        self.assertEqual(self.listar(), [{**original, "status": "INACTIVE"}])

    # Verifica que editar y desactivar no alteren movimientos, cuentas ni reservas.
    def test_edicion_y_desactivacion_conservan_movimientos_cuentas_y_reservas(self):
        saldo = self.saldo()
        tablas = ("transactions", "accounts", "goal_reservations", "internal_transfers")
        antes = {tabla: self.sql.execute(f"SELECT * FROM {tabla}").fetchall() for tabla in tablas}
        presupuesto = self.crear().json()["id"]
        self.assertEqual(self.editar(presupuesto).status_code, 204)
        self.assertEqual(self.desactivar(presupuesto).status_code, 204)
        for tabla, filas in antes.items():
            self.assertEqual(self.sql.execute(f"SELECT * FROM {tabla}").fetchall(), filas)
        self.assertEqual(self.saldo(), saldo)

    # Comprueba que una respuesta indique el código y mensaje de límites incoherentes.
    def comprobar_conflicto(self, respuesta, mensaje):
        self.assertEqual(respuesta.status_code, 422, respuesta.text)
        detalle = respuesta.json()["detail"]
        self.assertEqual(detalle["code"], "LIMITE_PRESUPUESTARIO_INCOHERENTE")
        self.assertIn(mensaje, detalle["mensaje"])

    # Verifica que los límites por cuenta se comparen con los demás límites del ámbito.
    def test_crea_y_edita_presupuesto_por_cuenta_sumando_los_otros(self):
        self.assertEqual(self.crear(amount="400").status_code, 201)
        self.assertEqual(self.crear(account_id=uid(51), amount="150").status_code, 201)
        self.comprobar_conflicto(self.crear(account_id=uid(1), amount="300"), "S/ 450.00")
        self.assertEqual(len(self.listar()), 2)
        cuenta = self.crear(account_id=uid(1), amount="250")
        self.assertEqual(cuenta.status_code, 201, cuenta.text)
        presupuesto_id = cuenta.json()["id"]
        self.comprobar_conflicto(self.editar(presupuesto_id, "250.01", "250"), "S/ 400.01")
        self.assertEqual(self.editar(presupuesto_id, "240", "250").status_code, 204)

    # Verifica que el límite general cubra la suma de presupuestos por cuenta.
    def test_crea_y_edita_general_contra_la_suma_de_limites(self):
        for cuenta, amount in ((1, "300"), (51, "150")):
            self.assertEqual(self.crear(account_id=uid(cuenta), amount=amount).status_code, 201)
        self.comprobar_conflicto(self.crear(amount="350"), "S/ 450.00")
        general = self.crear(amount="500")
        self.assertEqual(general.status_code, 201, general.text)
        presupuesto_id = general.json()["id"]
        self.comprobar_conflicto(self.editar(presupuesto_id, "449.99", "500"), "Ajusta primero")
        self.assertEqual(self.editar(presupuesto_id, "450", "500").status_code, 204)

    # Verifica el reporte de incoherencias heredadas y su corrección explícita.
    def test_reporta_incoherencia_heredada_y_solo_la_corrige_por_accion_explicita(self):
        general = self.crear(amount="350").json()
        for cuenta, importe in ((1, "300"), (51, "150")):
            self.sql.execute("""
                INSERT INTO budgets (user_id, category_id, account_id, month_start, currency, amount,
                                     alert_threshold_percent)
                VALUES (?, ?, ?, '2026-12-01', 'PEN', ?, 100)
            """, (uid(100), uid(3), uid(cuenta), importe))
        self.sql.commit()
        ruta = Path(__file__).resolve().parents[2] / "BBDD/consultas/presupuestos_incoherentes.sql"
        auditoria = ruta.read_text(encoding="utf-8").replace("qori.", "")
        informe = self.sql.execute(auditoria).fetchall()
        self.assertEqual([(fila["presupuesto_general_id"], fila["exceso"]) for fila in informe],
                         [(general["id"], 100)])
        self.assertEqual(len(self.listar()), 3)
        self.assertEqual(self.editar(general["id"], "450", "350").status_code, 204)
        self.assertEqual(self.sql.execute(auditoria).fetchall(), [])

    # Verifica que los presupuestos inactivos no participen en validaciones de límites.
    def test_ignora_generales_y_especificos_inactivos(self):
        general = self.crear(amount="300").json()
        self.assertEqual(self.desactivar(general["id"]).status_code, 204)
        cuenta = self.crear(account_id=uid(1), amount="500")
        self.assertEqual(cuenta.status_code, 201, cuenta.text)
        self.assertEqual(self.editar(cuenta.json()["id"], "600", "500").status_code, 204)
        otro_mes = {"month_start": "2027-01-01"}
        cuenta = self.crear(account_id=uid(1), amount="500", **otro_mes).json()
        self.assertEqual(self.desactivar(cuenta["id"]).status_code, 204)
        self.assertEqual(self.crear(amount="100", **otro_mes).status_code, 201)

    # Verifica que las comparaciones de límites se aíslen por ámbito y titular.
    def test_aisla_comparaciones_por_categoria_mes_moneda_y_usuario(self):
        self.autenticar(200)
        self.assertEqual(self.crear(category_id=uid(41), amount="20").status_code, 201)
        self.autenticar(100)
        self.assertEqual(self.crear(category_id=uid(41), account_id=uid(1), amount="350").status_code, 201)
        self.assertEqual(self.crear(amount="30").status_code, 201)
        self.assertEqual(self.crear(account_id=uid(52), currency="USD", amount="400").status_code, 201)
        self.assertEqual(self.crear(account_id=uid(1), month_start="2027-01-01", amount="500").status_code, 201)

    # Ejecuta dos operaciones simultáneas y verifica que usen el mismo bloqueo de ámbito.
    def ejecutar_en_paralelo(self, primero, segundo):
        inicio = Barrier(2)

        # Espera que ambas operaciones intenten ejecutarse antes de devolver sus estados.
        def solicitar(operacion):
            inicio.wait(timeout=5)
            return operacion().status_code

        self.bloqueos_ambito.clear()
        with ThreadPoolExecutor(max_workers=2) as pool:
            respuestas = list(pool.map(solicitar, [primero, segundo]))
        self.assertEqual(len(self.bloqueos_ambito), 2)
        self.assertEqual(self.bloqueos_ambito[0], self.bloqueos_ambito[1])
        return sorted(respuestas)

    # Verifica que dos creaciones incompatibles simultáneas no superen los límites.
    def test_creaciones_simultaneas_general_y_especifico_incompatibles(self):
        codigos = self.ejecutar_en_paralelo(
            lambda: self.crear(amount="300"),
            lambda: self.crear(account_id=uid(1), amount="350"),
        )
        self.assertEqual(codigos, [201, 422])
        self.assertEqual(len(self.listar()), 1)

    # Verifica que ediciones simultáneas mantengan coherentes los límites general y específico.
    def test_ediciones_simultaneas_no_dejan_el_especifico_por_encima(self):
        general = self.crear(amount="400").json()
        cuenta = self.crear(account_id=uid(1), amount="200").json()
        codigos = self.ejecutar_en_paralelo(
            lambda: self.editar(general["id"], "250", "400"),
            lambda: self.editar(cuenta["id"], "350", "200"),
        )
        self.assertEqual(codigos, [204, 422])
        limites = {fila["id"]: Decimal(fila["amount"]) for fila in self.listar()}
        self.assertLessEqual(limites[cuenta["id"]], limites[general["id"]])

    # Verifica que la creación y edición concurrentes usen el mismo bloqueo.
    def test_creacion_y_edicion_simultaneas_respetan_el_mismo_bloqueo(self):
        general = self.crear(amount="400").json()
        codigos = self.ejecutar_en_paralelo(
            lambda: self.editar(general["id"], "250", "400"),
            lambda: self.crear(account_id=uid(1), amount="350"),
        )
        self.assertIn(codigos, ([204, 422], [201, 422]))

    # Verifica que la concurrencia entre presupuestos específicos no exceda el general.
    def test_concurrencia_entre_dos_especificos_que_superarian_la_suma(self):
        self.assertEqual(self.crear(amount="400").status_code, 201)
        codigos = self.ejecutar_en_paralelo(
            lambda: self.crear(account_id=uid(1), amount="250"),
            lambda: self.crear(account_id=uid(51), amount="250"),
        )
        self.assertEqual(codigos, [201, 422])
        self.assertEqual(len(self.listar()), 2)

    # Verifica que recreaciones concurrentes dejen un único presupuesto activo.
    def test_recreaciones_simultaneas_mantienen_un_solo_activo(self):
        anterior = self.crear().json()
        self.assertEqual(self.desactivar(anterior["id"]).status_code, 204)
        self.assertEqual(self.ejecutar_en_paralelo(self.crear, self.crear), [201, 409])
        self.assertEqual(sorted(fila["status"] for fila in self.listar()), ["ACTIVE", "INACTIVE"])

    # Envía la solicitud para restaurar el presupuesto indicado.
    def restaurar(self, presupuesto_id):
        return self.cliente.patch(f"/presupuestos/{presupuesto_id}/restaurar")

    # Verifica el orden de archivados y que restaurar conserve la identidad e idempotencia.
    def test_archivados_ordenados_y_restauracion_idempotente_conserva_identidad(self):
        antiguo = self.crear().json()
        reciente = self.crear(category_id=uid(41)).json()
        activo = self.crear(currency="USD").json()
        for presupuesto in (antiguo, reciente):
            self.assertEqual(self.desactivar(presupuesto["id"]).status_code, 204)
        self.sql.execute("UPDATE budgets SET deactivated_at = '2020-01-01' WHERE id = ?", (antiguo["id"],))
        self.sql.commit()
        self.assertEqual([fila["id"] for fila in self.listar()], [activo["id"], reciente["id"], antiguo["id"]])

        self.assertEqual(self.restaurar(antiguo["id"]).status_code, 204)
        cambios = self.sql.total_changes
        self.assertEqual(self.restaurar(antiguo["id"]).status_code, 204)
        self.assertEqual(self.sql.total_changes, cambios)
        self.assertIn(antiguo, self.listar())
        fila = self.sql.execute("SELECT deactivated_at FROM budgets WHERE id = ?", (antiguo["id"],)).fetchone()
        self.assertIsNone(fila["deactivated_at"])

    # Verifica que restaurar rechace duplicados y conserve el presupuesto archivado.
    def test_restauracion_rechaza_duplicado_activo_y_conserva_archivado(self):
        for datos in ({}, {"account_id": uid(51)}):
            anterior = self.crear(**datos).json()
            self.assertEqual(self.desactivar(anterior["id"]).status_code, 204)
            activo = self.crear(**datos).json()
            self.assertEqual(activo["status"], "ACTIVE")
            respuesta = self.restaurar(anterior["id"])
            self.assertEqual(respuesta.status_code, 409, respuesta.text)
            self.assertIn("otro presupuesto activo", respuesta.json()["detail"])
            self.assertIn({**anterior, "status": "INACTIVE"}, self.listar())

    # Verifica que se restaure solo si los límites acumulados siguen siendo coherentes.
    def test_restaura_solo_si_cumple_el_limite_acumulado_en_ambos_ambitos(self):
        general = self.crear(amount="350").json()
        self.assertEqual(self.desactivar(general["id"]).status_code, 204)
        cuenta = self.crear(account_id=uid(1), amount="300").json()
        self.assertEqual(self.crear(account_id=uid(51), amount="150").status_code, 201)
        self.comprobar_conflicto(self.restaurar(general["id"]), "S/ 450.00")
        self.assertEqual(self.desactivar(cuenta["id"]).status_code, 204)
        self.assertEqual(self.restaurar(general["id"]).status_code, 204)
        self.comprobar_conflicto(self.restaurar(cuenta["id"]), "S/ 450.00")
        self.assertIn({**cuenta, "status": "INACTIVE"}, self.listar())
        self.assertIn(general, self.listar())

    # Verifica que un presupuesto archivado ajeno no sea visible ni restaurable.
    def test_presupuesto_archivado_ajeno_no_es_visible_ni_restaurable(self):
        anterior = self.crear().json()
        self.assertEqual(self.desactivar(anterior["id"]).status_code, 204)
        self.autenticar(200)
        self.assertEqual(self.listar(), [])
        self.assertEqual(self.restaurar(anterior["id"]).status_code, 404)
        self.autenticar(100)
        self.assertIn({**anterior, "status": "INACTIVE"}, self.listar())

    # Verifica que restaurar y crear simultáneamente deje un único presupuesto activo.
    def test_crear_y_restaurar_equivalentes_en_paralelo_dejan_un_activo(self):
        anterior = self.crear().json()
        self.assertEqual(self.desactivar(anterior["id"]).status_code, 204)
        codigos = self.ejecutar_en_paralelo(lambda: self.restaurar(anterior["id"]), self.crear)
        self.assertIn(codigos, ([201, 409], [204, 409]))
        self.assertEqual(sum(fila["status"] == "ACTIVE" for fila in self.listar()), 1)

    # Verifica que se rechace una sesión inválida y se informe el fallo de base de datos.
    def test_rechaza_sesion_invalida_y_reporta_fallo_de_base_de_datos(self):
        # Simula la dependencia de autenticación rechazando todas las solicitudes.
        def denegar():
            raise HTTPException(401, "Sesión inválida")

        presupuesto = self.crear().json()["id"]
        self.app.dependency_overrides[presupuestos.require_user_id] = denegar
        self.assertEqual(self.crear().status_code, 401)
        self.assertEqual(self.cliente.get("/presupuestos").status_code, 401)
        self.assertEqual(self.editar(presupuesto).status_code, 401)
        self.assertEqual(self.desactivar(presupuesto).status_code, 401)
        self.assertEqual(self.restaurar(presupuesto).status_code, 401)
        self.autenticar(100)
        with patch.object(self, "execute", side_effect=SQLAlchemyError("Error aislado")):
            self.assertEqual(self.editar(presupuesto).status_code, 503)
            self.assertEqual(self.desactivar(presupuesto).status_code, 503)
            self.assertEqual(self.crear().status_code, 503)
            self.assertEqual(self.cliente.get("/presupuestos").status_code, 503)
