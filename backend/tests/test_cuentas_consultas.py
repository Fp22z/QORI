from datetime import date
from decimal import Decimal
from unittest import TestCase
from unittest.mock import MagicMock, patch
from uuid import UUID

from pydantic import ValidationError

from soporte_unitario import cargar_router, escalar, filas, lista_sql


cuentas = cargar_router("cuentas")
categorias = cargar_router("categorias")
saldos = cargar_router("saldos")
USUARIO = UUID(int=1)


class CuentasConsultasTest(TestCase):
    # Verifica que una cuenta en USD conserve su saldo inicial al crearla.
    def test_hu05_guarda_una_cuenta_usd_con_su_saldo_original(self):
        datos = cuentas.CreateAccountRequest(name="  Reserva  ", type="BANK", currency="USD", opening_balance="45.50")
        motor = MagicMock()
        conexion = motor.begin.return_value.__enter__.return_value
        conexion.execute.return_value = escalar(UUID(int=2))
        with patch.object(cuentas, "engine", motor):
            self.assertEqual(cuentas.insert_account(datos, USUARIO), UUID(int=2))
        parametros = conexion.execute.call_args.args[1]
        self.assertEqual(parametros["user_id"], USUARIO)
        self.assertEqual(parametros["name"], "Reserva")
        self.assertEqual((parametros["currency"], parametros["opening_balance"]), ("USD", Decimal("45.50")))

    # Verifica que la creación de cuentas rechace monedas fuera del catálogo.
    def test_hu05_rechaza_moneda_fuera_del_catalogo(self):
        with self.assertRaises(ValidationError):
            cuentas.CreateAccountRequest(name="Caja", type="CASH", currency="EUR", opening_balance="0")

    # Verifica que se listen las cuentas propias y que un resultado vacío sea válido.
    def test_hu06_lista_las_cuentas_del_usuario_y_admite_un_resultado_vacio(self):
        motor = MagicMock()
        conexion = motor.connect.return_value.__enter__.return_value
        conexion.execute.side_effect = [
            filas([{"id": UUID(int=2), "name": "Caja", "currency": "PEN", "opening_on": date(2026, 1, 1),
                    "available_balance": Decimal("7.00"), "reserved_balance": Decimal("0.00")}]),
            filas([]),
        ]
        with patch.object(cuentas, "engine", motor):
            lista = cuentas.list_accounts(USUARIO)
            self.assertEqual(cuentas.list_accounts(USUARIO), [])
        self.assertEqual([cuenta.currency for cuenta in lista], ["PEN"])
        self.assertEqual([llamada.args[1] for llamada in conexion.execute.call_args_list],
                         [{"user_id": USUARIO}, {"user_id": USUARIO}])

    # Verifica que los selectores de categorías consulten por tipo de movimiento.
    def test_hu07_solicita_un_catalogo_para_cada_tipo_de_movimiento(self):
        motor = MagicMock()
        conexion = motor.connect.return_value.__enter__.return_value
        conexion.execute.side_effect = [
            filas([{"id": UUID(int=2), "name": "Sueldo"}]),
            filas([{"id": UUID(int=3), "name": "Comida"}]),
        ]
        with patch.object(categorias, "engine", motor):
            ingresos = categorias.list_categories("INCOME", USUARIO)
            gastos = categorias.list_categories("EXPENSE", USUARIO)
        self.assertEqual(([c.name for c in ingresos], [c.name for c in gastos]), (["Sueldo"], ["Comida"]))
        self.assertEqual([llamada.args[1]["type"] for llamada in conexion.execute.call_args_list],
                         ["INCOME", "EXPENSE"])

    # Verifica que los saldos se sumen por separado para cada moneda.
    def test_hu10_suma_saldos_solo_dentro_de_la_misma_moneda(self):
        motor = MagicMock()
        conexion = motor.connect.return_value.__enter__.return_value
        conexion.execute.return_value = lista_sql([
            {"id": UUID(int=i), "name": f"Cuenta {i}", "type": "CASH", "currency": moneda,
             "opening_balance": Decimal("0"), "registered_balance": Decimal(registrado),
             "reserved_balance": Decimal(reservado)}
            for i, (moneda, registrado, reservado) in enumerate(
                [("PEN", "10.10", "2.00"), ("PEN", "0.75", "0"), ("USD", "45.50", "5.00")], start=2
            )
        ])
        with patch.object(saldos, "engine", motor):
            resultado = saldos.list_balances(USUARIO)
        totales = {total.currency: total for total in resultado.totals}
        self.assertEqual(totales["PEN"].registered_balance, Decimal("10.85"))
        self.assertEqual(totales["USD"].registered_balance, Decimal("45.50"))
        self.assertEqual(totales["USD"].available_balance, Decimal("40.50"))