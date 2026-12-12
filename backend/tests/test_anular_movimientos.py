from concurrent.futures import ThreadPoolExecutor
from uuid import UUID

from test_corregir_movimientos import MovimientosConDatos, movimientos, uid


class AnularMovimientosTest(MovimientosConDatos):
    # Envía la solicitud de anulación para el movimiento indicado.
    def anular(self, n):
        return self.cliente.patch(f"/movimientos/{uid(n)}/anular")

    # Verifica que anular un ingreso corregido conserve su identidad e historial.
    def test_anula_ingreso_con_el_importe_corregido_y_conserva_confirmacion_historial(self):
        self.sql.execute("UPDATE accounts SET opening_balance = 60")
        self.sql.commit()
        self.assertEqual(self.cliente.patch(self.ruta(11), json=self.datos(amount="45")).status_code, 200)
        self.assertEqual(self.saldo(), 80)
        otra = tuple(self.sql.execute("SELECT * FROM transactions WHERE id = ?", (uid(12),)).fetchone())
        respuesta = self.anular(11)
        self.assertEqual(respuesta.status_code, 204, respuesta.text)
        self.assertEqual(self.saldo(), 35)
        fila = self.sql.execute("""
            SELECT id, amount, status, cancelled_at, idempotency_key, request_hash
            FROM transactions WHERE id = ?
        """, (uid(11),)).fetchone()
        self.assertEqual((fila["id"], fila["status"]), (uid(11), "CANCELLED"))
        self.assertEqual(float(fila["amount"]), 45)
        self.assertIsNotNone(fila["cancelled_at"])
        self.assertEqual((fila["idempotency_key"], fila["request_hash"]), (uid(21), "huella-original"))
        self.assertEqual(tuple(self.sql.execute("SELECT * FROM transactions WHERE id = ?", (uid(12),)).fetchone()), otra)
        historial = self.cliente.get("/movimientos", params={"tipo": "INCOME", "cuenta_id": uid(1)}).json()["items"]
        self.assertEqual([(m["id"], m["status"], m["can_manage"]) for m in historial],
                         [(uid(11), "CANCELLED", False)])
        confirmacion = self.cliente.get(f"/movimientos/confirmaciones/{uid(21)}").json()
        self.assertEqual((confirmacion["id"], confirmacion["estado"]), (uid(11), "CANCELLED"))

    # Verifica que anular un gasto restituya el saldo una sola vez.
    def test_anula_gasto_y_restituye_saldo_exactamente_una_vez(self):
        self.assertEqual(self.saldo(), 35)
        self.assertEqual(self.anular(12).status_code, 204)
        self.assertEqual(self.saldo(), 55)
        self.assertEqual(self.anular(12).status_code, 204)
        self.assertEqual(self.saldo(), 55)
        self.assertEqual(self.escrituras, 1)

    # Verifica que no se anule un ingreso si se comprometen reservas activas.
    def test_rechaza_anular_ingreso_si_compromete_reservas(self):
        # Sin la reserva quedarían exactamente cero.
        self.sql.execute("UPDATE accounts SET opening_balance = 20")
        self.sql.commit()
        respuesta = self.anular(11)
        self.assertEqual(respuesta.status_code, 422)
        self.assertEqual(respuesta.json()["detail"]["code"], "SALDO_INSUFICIENTE")
        self.assertEqual(self.escrituras, 0)
        self.assertEqual(self.saldo(), 45)

    # Verifica que se rechacen movimientos ajenos, incompatibles o de cuentas archivadas.
    def test_rechaza_ajeno_pendiente_incompatible_y_cuenta_archivada(self):
        self.app.dependency_overrides[movimientos.require_user_id] = lambda: UUID(uid(200))
        self.assertEqual(self.anular(12).status_code, 404)
        self.app.dependency_overrides[movimientos.require_user_id] = lambda: UUID(uid(100))
        for status, source in (("PENDING", "MANUAL"), ("CONFIRMED", "RECURRING")):
            self.sql.execute("UPDATE transactions SET status=?, source=? WHERE id=?", (status, source, uid(12)))
            self.sql.commit()
            self.assertEqual(self.anular(12).status_code, 409)
        self.sql.execute("UPDATE transactions SET status='CONFIRMED', source='MANUAL' WHERE id=?", (uid(12),))
        self.sql.execute("UPDATE accounts SET status='ARCHIVED'")
        self.sql.commit()
        self.assertEqual(self.anular(12).status_code, 409)
        self.assertEqual(self.escrituras, 0)

    # Verifica que un movimiento anulado ya no se pueda corregir.
    def test_no_permite_corregir_un_movimiento_anulado(self):
        datos = self.datos(12, amount="10")
        self.assertEqual(self.anular(12).status_code, 204)
        self.assertEqual(self.cliente.get(self.ruta(12)).status_code, 409)
        self.assertEqual(self.cliente.patch(self.ruta(12), json=datos).status_code, 409)
        self.assertEqual(self.escrituras, 1)
        self.assertEqual(self.saldo(), 55)

    # Verifica que dos anulaciones simultáneas no reviertan el saldo dos veces.
    def test_solicitudes_simultaneas_no_revierten_dos_veces(self):
        with ThreadPoolExecutor(max_workers=2) as executor:
            respuestas = list(executor.map(self.anular, (12, 12)))
        self.assertEqual([r.status_code for r in respuestas], [204, 204])
        self.assertEqual(self.escrituras, 1)
        self.assertEqual(self.saldo(), 55)
