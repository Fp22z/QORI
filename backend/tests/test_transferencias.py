from concurrent.futures import ThreadPoolExecutor
from uuid import UUID

from sqlalchemy.exc import SQLAlchemyError

from test_corregir_movimientos import MovimientosConDatos, Resultado, movimientos, uid


class TransferenciasTest(MovimientosConDatos):
    # Prepara cuentas de destino y casos de monedas y titulares distintos.
    def setUp(self):
        super().setUp()
        self.fallar_insercion = False
        self.bloqueos = []
        self.sql.executescript("""
            DROP TABLE internal_transfers;
            CREATE TABLE internal_transfers (
                id TEXT PRIMARY KEY DEFAULT (lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) ||
                   '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6)))),
                user_id, from_account_id, to_account_id, amount, description, occurred_on,
                status, confirmed_at, idempotency_key, request_hash, UNIQUE(user_id,idempotency_key)
            );
        """)
        self.sql.executemany("INSERT INTO accounts VALUES (?, ?, ?, ?, '2020-01-01', ?, ?)", [
            (uid(7), uid(100), "Destino", "PEN", "ACTIVE", 5),
            (uid(8), uid(100), "Dólares", "USD", "ACTIVE", 0),
            (uid(9), uid(200), "Ajena", "PEN", "ACTIVE", 0),
            (uid(10), uid(100), "Archivada", "PEN", "ARCHIVED", 0),
        ])
        self.sql.commit()

    # Ejecuta SQL de transferencias y registra sus bloqueos para las pruebas.
    def execute(self, sentencia, params=None):
        sql = str(sentencia)
        if "pg_advisory_xact_lock" in sql:
            return Resultado([])
        if "ORDER BY id" in sql and "FOR UPDATE" in sql:
            self.bloqueos.append(sql)
        datos = super().execute(sentencia, params)
        if self.fallar_insercion and "INSERT INTO qori.internal_transfers" in sql:
            raise SQLAlchemyError("Fallo inmediatamente después de insertar")
        return datos

    # Construye los datos de una transferencia con valores predeterminados.
    def datos_transferencia(self, **cambios):
        return {
            "from_account_id": uid(1), "to_account_id": uid(7), "amount": "25.00",
            "description": "Ahorros", "request_id": uid(300), **cambios,
        }

    # Envía la solicitud de transferencia con los cambios indicados.
    def transferir(self, **cambios):
        return self.cliente.post("/movimientos/transferencias", json=self.datos_transferencia(**cambios))

    # Calcula el saldo disponible de la cuenta de destino.
    def saldo_destino(self):
        return self.execute(movimientos.AVAILABLE_BALANCE_SQL, {
            "user_id": uid(100), "account_id": uid(7),
        }).scalar_one()

    # Registra una transferencia y devuelve el identificador de su movimiento.
    def registrar_transferencia(self):
        respuesta = self.transferir()
        self.assertEqual(respuesta.status_code, 201, respuesta.text)
        return respuesta.json()["id"]

    # Cuenta los registros de transferencia almacenados en SQLite.
    def filas(self):
        return self.sql.execute("SELECT count(*) FROM internal_transfers").fetchone()[0]

    # Verifica que la transferencia actualice ambos saldos y aparezca en el historial.
    def test_transferencia_actualiza_los_dos_saldos_y_aparece_como_transferencia(self):
        self.assertEqual((self.saldo(), self.saldo_destino()), (35, 5))
        transfer_id = self.registrar_transferencia()
        self.assertEqual((self.saldo(), self.saldo_destino()), (10, 30))
        self.assertEqual(self.filas(), 1)
        self.assertEqual(len(self.bloqueos), 1)
        self.assertEqual(self.sql.execute("SELECT count(*) FROM transactions").fetchone()[0], 2)
        for cuenta in (uid(1), uid(7)):
            respuesta = self.cliente.get("/movimientos/transferencias", params={"cuenta_id": cuenta})
            self.assertEqual(respuesta.status_code, 200, respuesta.text)
            item, = respuesta.json()["items"]
            self.assertEqual((item["id"], item["type"], item["description"]), (transfer_id, "TRANSFER", "Ahorros"))
            self.assertEqual(item["account"]["id"], uid(1))
            self.assertEqual(item["to_account"]["id"], uid(7))
            self.assertFalse(item["can_manage"])
        self.assertEqual(len(self.cliente.get("/movimientos").json()["items"]), 2)

    # Verifica que las reservas se descuenten del saldo al validar una transferencia.
    def test_saldo_insuficiente_incluye_reservas(self):
        self.assertEqual(self.transferir(amount="36").status_code, 422)
        self.assertEqual((self.filas(), self.saldo(), self.saldo_destino()), (0, 35, 5))
        self.assertEqual(self.transferir(amount="35").status_code, 201)
        self.assertEqual(self.saldo(), 0)

    # Verifica que se rechacen cuentas inválidas, ajenas o de distinta moneda.
    def test_no_acepta_cuentas_ajenas_archivadas_inexistentes_iguales_o_moneda_distinta(self):
        for cuenta, estado in ((1, 422), (8, 422), (9, 404), (10, 404), (999, 404)):
            with self.subTest(cuenta=cuenta):
                respuesta = self.transferir(to_account_id=uid(cuenta))
                self.assertEqual(respuesta.status_code, estado)
                self.assertEqual(respuesta.json()["detail"]["code"], "TRANSFERENCIA_RECHAZADA")
        self.assertEqual(self.transferir(amount="0").status_code, 422)
        self.assertEqual(self.filas(), 0)

    # Verifica que repetir los mismos datos no debite otra vez y los cambios de datos fallen.
    def test_repite_mismo_id_sin_debitar_y_rechaza_datos_diferentes(self):
        transfer_id = self.registrar_transferencia()
        repetida = self.transferir(amount="25", description="  Ahorros  ")
        self.assertEqual((repetida.status_code, repetida.json()["id"]), (201, transfer_id))
        self.assertEqual(self.transferir(amount="26").status_code, 409)
        self.assertEqual(self.transferir(description="Otro concepto").status_code, 409)
        self.assertEqual((self.filas(), self.saldo(), self.saldo_destino()), (1, 10, 30))

    # Verifica la confirmación indeterminada, el estado registrado y el aislamiento por titular.
    def test_consulta_confirmacion_incierta_y_aisla_titulares(self):
        ruta = f"/movimientos/transferencias/confirmaciones/{uid(300)}"
        self.assertEqual(self.cliente.get(ruta).json()["resultado"], "INDETERMINADO")
        transfer_id = self.registrar_transferencia()
        self.assertEqual(self.cliente.get(ruta).json(), {
            "resultado": "REGISTRADO", "id": transfer_id, "estado": "CONFIRMED",
        })
        self.app.dependency_overrides[movimientos.require_user_id] = lambda: UUID(uid(200))
        self.assertEqual(self.cliente.get(ruta).json(), {"resultado":"INDETERMINADO","id":None,"estado":None})
        self.assertEqual(self.cliente.get("/movimientos/transferencias").json()["items"], [])

    # Verifica que un fallo posterior a insertar revierta el registro y sus efectos.
    def test_falla_despues_del_insert_y_la_transaccion_revierte_ambos_efectos(self):
        self.fallar_insercion = True
        self.assertEqual(self.transferir().status_code, 503)
        self.assertEqual((self.filas(), self.saldo(), self.saldo_destino()), (0, 35, 5))

    # Verifica que transferencias concurrentes no consuman el mismo saldo dos veces.
    def test_concurrencia_simulada_no_permite_consumir_el_saldo_dos_veces(self):
        # Envía una transferencia con un identificador de solicitud propio.
        def enviar(n):
            return self.transferir(request_id=uid(n)).status_code

        with ThreadPoolExecutor(max_workers=2) as executor:
            estados = list(executor.map(enviar, (300, 301)))
        self.assertCountEqual(estados, [201, 422])
        self.assertEqual((self.filas(), self.saldo(), self.saldo_destino()), (1, 10, 30))
