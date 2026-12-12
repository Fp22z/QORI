from datetime import date
from decimal import Decimal
from unittest import TestCase
from unittest.mock import MagicMock
from uuid import UUID

from services.ingresos import registrar_ingreso
from soporte_unitario import escalar, fila


class IngresosTest(TestCase):
    # Verifica que el ingreso conserve su importe y que un reintento reutilice el mismo registro.
    def test_hu08_conserva_el_importe_y_reintenta_sin_insertar_otro_ingreso(self):
        motor = MagicMock()
        conexion = motor.begin.return_value.__enter__.return_value
        usuario, cuenta, categoria, solicitud, ingreso = (UUID(int=i) for i in range(1, 6))
        fecha = date(2025, 1, 2)
        conexion.execute.side_effect = [
            None, fila(None), escalar(date(2025, 1, 1)), escalar(categoria), escalar(ingreso),
        ]
        argumentos = (motor, usuario, cuenta, categoria, fecha, Decimal("19.25"), solicitud)
        self.assertEqual(registrar_ingreso(*argumentos), ingreso)
        parametros = conexion.execute.call_args.args[1]
        self.assertEqual(parametros["amount"], Decimal("19.25"))
        self.assertEqual(parametros["key"], str(solicitud))
        conexion.execute.reset_mock()
        conexion.execute.side_effect = [None, fila({"id": ingreso, "request_hash": parametros["hash"]})]
        self.assertEqual(registrar_ingreso(*argumentos), ingreso)
        self.assertEqual(conexion.execute.call_count, 2)