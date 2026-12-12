from datetime import date
from decimal import Decimal
from unittest import TestCase
from unittest.mock import Mock, patch
from uuid import UUID

from pydantic import ValidationError

from models.metas import DatosMeta, ReservarMeta
from services.errores import MovimientoRechazado
from services.metas import editar_meta, listar_metas, porcentaje_meta
from services.reservas_metas import reservar_para_meta
from soporte_unitario import escalar, fila, lista_sql


USUARIO, META, CUENTA = UUID(int=1), UUID(int=2), UUID(int=3)


class MetasTest(TestCase):
    # Verifica que una meta no acepte un importe objetivo nulo o negativo.
    def test_hu24_rechaza_un_objetivo_no_positivo(self):
        with self.assertRaises(ValidationError):
            DatosMeta(name="Viaje", target_amount="0")

    # Verifica que editar una meta conserve su identidad y registre el cambio en auditoría.
    def test_hu24_edita_la_misma_meta_y_registra_el_cambio(self):
        anterior = {"id": META, "name": "Viaje", "target_amount": Decimal("200"), "currency": "PEN", "status": "ACTIVE"}
        actual = {**anterior, "name": "Matrícula", "target_amount": Decimal("300")}
        conexion = Mock()
        conexion.execute.side_effect = [fila(anterior), fila(actual)]
        with patch("services.metas.registrar_cambio") as auditar:
            resultado = editar_meta(conexion, USUARIO, META, DatosMeta(name="Matrícula", target_amount="300"))
        self.assertEqual(resultado["id"], META)
        self.assertEqual(resultado["target_amount"], Decimal("300"))
        self.assertEqual(auditar.call_args.args[2], "GOAL_UPDATED")
        self.assertEqual(auditar.call_args.args[4:], (anterior, actual))

    # Verifica que no se pueda reservar saldo de una cuenta en otra moneda.
    def test_hu25_rechaza_una_reserva_en_otra_moneda(self):
        conexion = Mock()
        conexion.execute.side_effect = [
            fila({"currency": "USD", "status": "ACTIVE", "opening_on": date(2026, 1, 1)}),
            fila(None), fila({"currency": "PEN", "status": "ACTIVE"}),
        ]
        datos = ReservarMeta(account_id=CUENTA, amount="10.50", request_id=UUID(int=4))
        with self.assertRaises(MovimientoRechazado) as error:
            reservar_para_meta(conexion, USUARIO, META, datos)
        self.assertEqual(error.exception.detail["code"], "MONEDAS_DISTINTAS")
        self.assertEqual(conexion.execute.call_count, 3)

    # Verifica que reservar para una meta inserte una reserva, no un movimiento.
    def test_hu25_persiste_la_reserva_sin_insertar_un_movimiento(self):
        registro = {"id": UUID(int=5), "goal_id": META, "account_id": CUENTA, "amount": Decimal("10.50")}
        conexion = Mock()
        conexion.execute.side_effect = [
            fila({"currency": "PEN", "status": "ACTIVE", "opening_on": date(2000, 1, 1)}),
            fila(None), fila({"currency": "PEN", "status": "ACTIVE"}), escalar(Decimal("10.50")), fila(registro),
        ]
        datos = ReservarMeta(account_id=CUENTA, amount="10.50", request_id=UUID(int=4))
        self.assertEqual(reservar_para_meta(conexion, USUARIO, META, datos), registro)
        consultas = [str(llamada.args[0]).strip() for llamada in conexion.execute.call_args_list]
        inserciones = [sql for sql in consultas if sql.startswith("INSERT")]
        self.assertEqual(len(inserciones), 1)
        self.assertTrue(inserciones[0].startswith("INSERT INTO qori.goal_reservations"))

    # Verifica el porcentaje de avance y el manejo de un objetivo cero.
    def test_hu26_muestra_el_avance_exactamente_y_protege_objetivo_cero(self):
        conexion = Mock()
        conexion.execute.return_value = lista_sql([
            {"id": META, "name": "Viaje", "target_amount": Decimal("80"), "reserved_amount": Decimal("25"),
             "currency": "PEN", "status": "ACTIVE"},
        ])
        self.assertEqual(listar_metas(conexion, USUARIO)[0]["progress_percent"], Decimal("31.25"))
        self.assertEqual(porcentaje_meta(Decimal("10"), Decimal("0")), Decimal("0"))