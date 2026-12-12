from datetime import date
from decimal import Decimal
from unittest import TestCase
from unittest.mock import MagicMock, Mock, patch
from uuid import UUID

from fastapi import HTTPException

from services import reportes
from services.ejecucion_presupuestaria import resumir_ejecucion
from services.errores import MovimientoRechazado
from soporte_unitario import cargar_router, escalar, lista_sql


alertas = cargar_router("alertas")
USUARIO, AVISO, GRUPO = (UUID(int=i) for i in range(1, 4))
DESDE, HASTA = date(2026, 12, 1), date(2026, 12, 9)


class AlertasTest(TestCase):
    # Verifica que generar avisos repetidamente no duplique registros por umbral.
    def test_hu35_la_generacion_de_avisos_pide_un_registro_por_umbral(self):
        motor = MagicMock()
        conexion = motor.begin.return_value.__enter__.return_value
        avisos = [{"id": AVISO, "umbral": 80, "leida": False}]
        conexion.execute.side_effect = [None, lista_sql(avisos), None, lista_sql(avisos)]
        with patch.object(alertas, "engine", motor):
            self.assertEqual(alertas.listar_alertas(USUARIO), avisos)
            self.assertEqual(alertas.listar_alertas(USUARIO), avisos)
        for indice in (0, 2):
            solicitud = conexion.execute.call_args_list[indice]
            self.assertIn("ON CONFLICT (budget_id, threshold_percent) DO NOTHING", str(solicitud.args[0]))
            self.assertEqual(solicitud.args[1], {"usuario": USUARIO})

    # Verifica que repetir la lectura conserve su primera fecha y que solo el titular acceda.
    def test_hu35_lectura_repetida_preserva_la_primera_fecha_y_exige_titular(self):
        motor = MagicMock()
        conexion = motor.begin.return_value.__enter__.return_value
        ajeno = UUID(int=4)
        conexion.execute.side_effect = [escalar(AVISO), escalar(AVISO), escalar(None)]
        with patch.object(alertas, "engine", motor):
            alertas.leer_alerta(AVISO, USUARIO)
            alertas.leer_alerta(AVISO, USUARIO)
            with self.assertRaises(HTTPException) as error:
                alertas.leer_alerta(AVISO, ajeno)
        self.assertEqual(error.exception.status_code, 404)
        consulta, parametros = conexion.execute.call_args.args
        self.assertIn("COALESCE(read_at, CURRENT_TIMESTAMP)", str(consulta))
        self.assertIn("user_id = :usuario", str(consulta))
        self.assertEqual(parametros, {"aviso": AVISO, "usuario": ajeno})


class ReportesTest(TestCase):
    # Verifica el cálculo del ejecutado, restante y porcentaje incluso con límite cero.
    def test_hu23_calcula_ejecutado_restante_y_porcentaje_sin_dividir_por_cero(self):
        resultado = resumir_ejecucion({"limite": "160.00", "ejecutado": "10.00", "moneda": "PEN"})
        self.assertEqual(resultado["restante"], Decimal("150.00"))
        self.assertEqual(resultado["porcentaje"], Decimal("6.25"))
        sin_limite = resumir_ejecucion({"limite": 0, "ejecutado": 0, "moneda": "USD"})
        self.assertEqual(sin_limite["porcentaje"], Decimal("0"))

    # Verifica que el porcentaje de cada categoría se calcule sobre el total de su tipo.
    def test_hu36_calcula_cada_porcentaje_sobre_el_total_de_su_tipo(self):
        conexion = Mock()
        conexion.execute.return_value = lista_sql([
            {"tipo": "EXPENSE", "categoria": "Comida", "importe": Decimal("30")},
            {"tipo": "EXPENSE", "categoria": "Transporte", "importe": Decimal("10")},
            {"tipo": "INCOME", "categoria": "Salario", "importe": Decimal("100")},
        ])
        resultado = reportes.movimientos(conexion, USUARIO, DESDE, HASTA, "USD")
        self.assertEqual([r["porcentaje"] for r in resultado[3:]], [75, 25, 100])

    # Verifica que el resumen respete periodo y moneda y mantenga importes exactos.
    def test_hu37_el_resumen_usa_periodo_moneda_e_importes_exactos(self):
        conexion = Mock()
        conexion.execute.return_value = lista_sql([
            {"tipo": "EXPENSE", "categoria": "Comida", "importe": Decimal("1.01")},
            {"tipo": "INCOME", "categoria": "Salario", "importe": Decimal("10.00")},
        ])
        resultado = reportes.movimientos(conexion, USUARIO, DESDE, HASTA, "USD")
        self.assertEqual([r["importe"] for r in resultado[:3]], list(map(Decimal, ["10.00", "1.01", "8.99"])))
        self.assertEqual({r["moneda"] for r in resultado}, {"USD"})
        self.assertEqual(conexion.execute.call_args.args[1],
                         {"usuario": USUARIO, "desde": DESDE, "hasta": HASTA, "moneda": "USD"})

    # Verifica que un periodo sin movimientos reporte totales en cero.
    def test_hu37_devuelve_totales_en_cero_cuando_no_hay_movimientos(self):
        conexion = Mock()
        conexion.execute.return_value = lista_sql([])
        resultado = reportes.movimientos(conexion, USUARIO, DESDE, HASTA, "PEN")
        self.assertEqual([r["importe"] for r in resultado], [0, 0, 0])

    # Verifica que presupuesto y meta compartan los filtros del reporte de planificación.
    def test_hu38_usa_los_importes_de_presupuesto_y_meta_con_el_mismo_filtro(self):
        conexion = Mock()
        conexion.execute.side_effect = [
            lista_sql([{"nombre": "Comida", "cuenta": None, "fecha": DESDE, "limite": Decimal("100.00"),
                        "moneda": "PEN", "ejecutado": Decimal("30.00")}]),
            lista_sql([{"nombre": "Viaje", "objetivo": Decimal("80.00"), "reservado": Decimal("20.00")}]),
        ]
        presupuesto, meta = reportes.planificacion(conexion, USUARIO, DESDE, HASTA, "PEN")
        self.assertEqual((presupuesto["tipo"], presupuesto["restante"]), ("BUDGET", Decimal("70.00")))
        self.assertEqual((meta["tipo"], meta["fecha"], meta["porcentaje"]), ("GOAL", HASTA, Decimal("25.00")))
        for llamada in conexion.execute.call_args_list:
            self.assertEqual(llamada.args[1], {"usuario": USUARIO, "desde": DESDE, "hasta": HASTA, "moneda": "PEN"})

    # Verifica que se deniegue el reporte de un grupo ajeno antes de consultar sus cuotas.
    def test_hu39_rechaza_el_reporte_de_un_grupo_ajeno_antes_de_leer_cuotas(self):
        conexion = Mock()
        conexion.execute.return_value = Mock(**{"mappings.return_value.one_or_none.return_value": None})
        with self.assertRaises(MovimientoRechazado) as error:
            reportes.grupo(conexion, USUARIO, GRUPO, DESDE, HASTA, "USD")
        self.assertEqual(error.exception.status_code, 404)
        conexion.execute.assert_called_once()
        self.assertEqual(conexion.execute.call_args.args[1], {"grupo": GRUPO, "usuario": USUARIO})