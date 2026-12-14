from datetime import date, timedelta
from decimal import Decimal
from unittest import TestCase
from unittest.mock import Mock, patch
from uuid import UUID

from pydantic import ValidationError

from models.agenda import CrearProgramacion
from services import agenda
from services.errores import MovimientoRechazado
from soporte_unitario import escalar, fila, filas, lista_sql


USUARIO, OCURRENCIA, CUENTA, CATEGORIA = (UUID(int=i) for i in range(1, 5))
HOY = date(2026, 12, 9)


class AgendaTest(TestCase):
    def test_rechaza_nuevas_programaciones_retroactivas_sin_insertar(self):
        datos = CrearProgramacion(solicitud_id=OCURRENCIA, cuenta_id=CUENTA, categoria_id=CATEGORIA,
                                  fecha=HOY - timedelta(days=1), tipo="EXPENSE",
                                  frecuencia="MONTHLY", importe="20.00")
        conexion = Mock()
        conexion.execute.return_value.scalar_one_or_none.return_value = None
        with patch.object(agenda, "hoy_lima", return_value=HOY), self.assertRaises(MovimientoRechazado) as error:
            agenda.programar(conexion, USUARIO, datos)
        self.assertEqual(error.exception.detail["code"], "FECHA_AGENDA_INVALIDA")
        self.assertTrue(all("INSERT" not in str(c.args[0]) for c in conexion.execute.call_args_list))

    # Verifica que programar cree una recurrencia sin insertar un movimiento inmediato.
    def test_hu32_programa_sin_crear_un_movimiento(self):
        datos = CrearProgramacion(solicitud_id=OCURRENCIA, cuenta_id=CUENTA, categoria_id=CATEGORIA,
                                  tipo="EXPENSE", importe="10.00", fecha=HOY, frecuencia="WEEKLY")
        conexion = Mock()
        conexion.execute.side_effect = [None, escalar(None), escalar(OCURRENCIA)]
        with patch.object(agenda, "hoy_lima", return_value=HOY), \
                patch.object(agenda, "cuenta_del_movimiento") as validar, \
                patch.object(agenda, "guardar_movimiento") as guardar:
            self.assertEqual(agenda.programar(conexion, USUARIO, datos), {"id": OCURRENCIA})
        validar.assert_called_once_with(conexion, USUARIO, CUENTA, CATEGORIA, "EXPENSE", HOY)
        guardar.assert_not_called()
        parametros = conexion.execute.call_args.args[1]
        self.assertEqual((parametros["fecha"], parametros["frecuencia"]), (HOY, "WEEKLY"))

    # Verifica que el cálculo mensual recupere el día inicial tras febrero.
    def test_hu32_fecha_mensual_recupera_el_dia_original(self):
        inicio = date(2027, 1, 31)
        febrero = agenda.siguiente_fecha(inicio, inicio, "MONTHLY", 1)
        self.assertEqual(febrero, date(2027, 2, 28))
        self.assertEqual(agenda.siguiente_fecha(febrero, inicio, "MONTHLY", 1), date(2027, 3, 31))

    # Verifica que la recurrencia anual vuelva a usar el 29 de febrero en año bisiesto.
    def test_hu32_recurrencia_anual_recupera_el_29_de_febrero(self):
        self.assertEqual(
            agenda.siguiente_fecha(date(2027, 2, 28), date(2024, 2, 29), "YEARLY", 1),
            date(2028, 2, 29),
        )

    # Verifica que los importes inválidos o con más de dos decimales no sean aceptados.
    def test_hu32_rechaza_importes_no_positivos_o_con_mas_de_dos_decimales(self):
        for importe in ("0", "-1", "1.001"):
            with self.subTest(importe=importe), self.assertRaises(ValidationError):
                CrearProgramacion(solicitud_id=OCURRENCIA, cuenta_id=CUENTA, categoria_id=CATEGORIA,
                                  fecha=HOY, tipo="EXPENSE", frecuencia="WEEKLY", importe=importe)

    # Verifica que una ocurrencia vencida use la fecha efectiva de confirmación.
    def test_hu33_confirmar_crea_un_movimiento_efectivo_con_su_fecha(self):
        movimiento = UUID(int=5)
        conexion = Mock()
        conexion.execute.return_value = fila({
            "status": "PENDING", "scheduled_for": HOY - timedelta(days=2), "account_id": CUENTA, "category_id": CATEGORIA,
            "operation_type": "EXPENSE", "amount": Decimal("10.00"), "description": "Servicio",
        })
        with patch.object(agenda, "hoy_lima", return_value=HOY), \
                patch.object(agenda, "cuenta_del_movimiento"), \
                patch.object(agenda, "guardar_movimiento", return_value=movimiento) as guardar:
            agenda.revisar(conexion, USUARIO, OCURRENCIA, True)
        guardar.assert_called_once()
        self.assertEqual(guardar.call_args.args[4:7], ("EXPENSE", Decimal("10.00"), HOY))
        self.assertEqual(conexion.execute.call_args.args[1],
                         {"estado": "CONFIRMED", "movimiento": movimiento, "ocurrencia": OCURRENCIA})

    # Verifica que confirmar otra vez una ocurrencia no cree un segundo gasto.
    def test_hu33_reconfirmar_no_crea_segundo_gasto(self):
        conexion = Mock()
        conexion.execute.return_value = fila({"status": "CONFIRMED"})
        with patch.object(agenda, "guardar_movimiento") as guardar:
            agenda.revisar(conexion, USUARIO, OCURRENCIA, True)
        guardar.assert_not_called()
        conexion.execute.assert_called_once()

    # Verifica que descartar una ocurrencia no cree un movimiento y la marque omitida.
    def test_hu33_descartar_no_crea_movimiento(self):
        conexion = Mock()
        conexion.execute.return_value = fila({"status": "PENDING"})
        with patch.object(agenda, "guardar_movimiento") as guardar:
            agenda.revisar(conexion, USUARIO, OCURRENCIA, False)
        guardar.assert_not_called()
        self.assertEqual(conexion.execute.call_args.args[1],
                         {"estado": "SKIPPED", "movimiento": None, "ocurrencia": OCURRENCIA})

    # Verifica que no se pueda confirmar una ocurrencia antes de su fecha.
    def test_hu33_rechaza_confirmar_antes_de_la_fecha(self):
        conexion = Mock()
        conexion.execute.return_value = fila({"status": "PENDING", "scheduled_for": HOY + timedelta(days=1)})
        with patch.object(agenda, "hoy_lima", return_value=HOY), self.assertRaises(MovimientoRechazado) as error:
            agenda.revisar(conexion, USUARIO, OCURRENCIA, True)
        self.assertEqual(error.exception.detail["code"], "OCURRENCIA_AUN_NO_VENCE")

    # Verifica que el calendario devuelva las fechas y estados consultados tras preparar ocurrencias.
    def test_hu34_calendario_conserva_las_fechas_y_estados_de_la_consulta(self):
        manana = HOY + timedelta(days=1)
        registros = [{"fecha": HOY, "estado": "CONFIRMED"}, {"fecha": manana, "estado": "PENDING"}]
        conexion = Mock()
        conexion.execute.return_value = filas(registros)
        with patch.object(agenda, "preparar_ocurrencias") as preparar:
            self.assertEqual(agenda.calendario(conexion, USUARIO, HOY, manana), registros)
        preparar.assert_called_once_with(conexion, USUARIO, manana)
        self.assertEqual(conexion.execute.call_args.args[1], {"usuario": USUARIO, "desde": HOY, "hasta": manana})

    # Verifica que solo se generen ocurrencias hasta el límite y fecha de fin de la programación.
    def test_hu34_genera_solo_las_fechas_dentro_del_periodo_y_del_fin(self):
        fin = HOY + timedelta(days=1)
        conexion = Mock()
        conexion.execute.side_effect = [
            lista_sql([{"id": OCURRENCIA, "starts_on": HOY, "ends_on": fin, "next_due_on": HOY,
                        "frequency": "DAILY", "interval_count": 1}]),
            None, None,
        ]
        agenda.preparar_ocurrencias(conexion, USUARIO, fin + timedelta(days=5))
        self.assertEqual(conexion.execute.call_args_list[1].args[1]["fechas"], [HOY, fin])
        self.assertEqual(conexion.execute.call_args.args[1]["estado"], "COMPLETED")