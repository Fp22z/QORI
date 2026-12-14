import sqlite3
from decimal import Decimal
from unittest import TestCase
from unittest.mock import Mock, patch
from uuid import UUID

from pydantic import ValidationError

from models.grupos import CrearGrupo, RecibirLiquidacion, RegistrarGastoGrupo, RegistrarLiquidacion
from services import grupos, grupos_deudas, grupos_gastos, reportes
from services.errores import MovimientoRechazado
from services.grupos_gastos import calcular_cuotas
from soporte_unitario import escalar, fila, lista_sql


USUARIO, GRUPO, DEUDOR, ACREEDOR = (UUID(int=i) for i in range(1, 5))
CUENTA, CATEGORIA, SOLICITUD, PAGO = (UUID(int=i) for i in range(5, 9))


class GruposTest(TestCase):
    # Verifica que crear grupo agregue al propietario y que un reintento sea idempotente.
    def test_hu27_crea_al_responsable_como_miembro_y_respeta_el_reintento(self):
        datos = CrearGrupo(nombre="Viaje", solicitud_id=GRUPO)
        conexion = Mock()
        conexion.execute.side_effect = [escalar(GRUPO), None, escalar(None), escalar(GRUPO)]
        with patch.object(grupos, "auditar_grupo") as auditar:
            primera = grupos.crear_grupo(conexion, USUARIO, datos)
            segunda = grupos.crear_grupo(conexion, USUARIO, datos)
        self.assertEqual(primera, segunda)
        self.assertEqual(primera, {"id": GRUPO})
        membresia = conexion.execute.call_args_list[1]
        self.assertIn("'OWNER', 'ACTIVE'", str(membresia.args[0]))
        self.assertEqual(membresia.args[1]["usuario"], USUARIO)
        auditar.assert_called_once()

    # Verifica que solo el propietario pueda invitar participantes.
    def test_hu28_solo_el_propietario_puede_invitar(self):
        conexion = Mock()
        conexion.execute.return_value = fila({"rol": "MEMBER", "estado": "ACTIVE"})
        with self.assertRaises(MovimientoRechazado) as error:
            grupos.invitar_participante(conexion, GRUPO, USUARIO, "ana@example.invalid")
        self.assertEqual(error.exception.status_code, 403)
        conexion.execute.assert_called_once()

    # Verifica que no se pueda volver a invitar a un participante ya invitado.
    def test_hu28_rechaza_al_participante_ya_invitado(self):
        conexion = Mock()
        conexion.execute.side_effect = [
            fila({"rol": "OWNER", "estado": "ACTIVE"}), escalar(ACREEDOR), escalar(None),
        ]
        with self.assertRaises(MovimientoRechazado) as error:
            grupos.invitar_participante(conexion, GRUPO, USUARIO, "ana@example.invalid")
        self.assertEqual(error.exception.detail["code"], "PARTICIPANTE_REPETIDO")

    # Construye datos base para un gasto grupal y permite sobreescribir campos.
    def datos_gasto(self, **cambios):
        base = {"cuenta_id": CUENTA, "categoria_id": CATEGORIA, "solicitud_id": SOLICITUD,
                "descripcion": "Almuerzo", "importe": "100.00", "modo": "EQUAL",
                "cuotas": [{"participante_id": UUID(int=i)} for i in (3, 1, 2)]}
        return {**base, **cambios}

    # Verifica que el reparto igualitario distribuya los centavos sin alterar el total.
    def test_hu29_reparte_cien_exactos_sin_perder_un_centimo(self):
        cuotas = calcular_cuotas(RegistrarGastoGrupo(**self.datos_gasto()))
        self.assertEqual([importe for _, importe in cuotas], list(map(Decimal, ["33.34", "33.33", "33.33"])))
        self.assertEqual(sum(importe for _, importe in cuotas), Decimal("100.00"))

    # Verifica que el modelo rechace cuotas repetidas del mismo participante.
    def test_hu29_rechaza_participantes_duplicados(self):
        with self.assertRaises(ValidationError):
            RegistrarGastoGrupo(**self.datos_gasto(cuotas=[{"participante_id": DEUDOR}] * 2))

    # Verifica que las cuotas manuales sumen exactamente el importe del gasto.
    def test_hu29_rechaza_el_reparto_manual_incompleto(self):
        with self.assertRaises(ValidationError):
            RegistrarGastoGrupo(**self.datos_gasto(
                modo="MANUAL", cuotas=[{"participante_id": DEUDOR, "importe": "99.99"}],
            ))

    def test_hu29_registra_gasto_personal_y_cuotas_una_sola_vez(self):
        datos = RegistrarGastoGrupo(**self.datos_gasto())
        conexion = Mock()
        movimiento, gasto = UUID(int=90), UUID(int=91)
        conexion.execute.side_effect = [escalar(gasto), None, escalar(gasto)]
        with patch.multiple(
            grupos_gastos, acceso_grupo=Mock(return_value={"miembro_id": DEUDOR}),
            comprobar_miembros=Mock(), cuenta_del_movimiento=Mock(),
            guardar_movimiento=Mock(return_value=movimiento), auditar_grupo=Mock(),
            movimiento_previo=Mock(side_effect=[None, movimiento]),
        ):
            primera = grupos_gastos.registrar_gasto_grupal(conexion, GRUPO, USUARIO, datos)
            reintento = grupos_gastos.registrar_gasto_grupal(conexion, GRUPO, USUARIO, datos)
            grupos_gastos.guardar_movimiento.assert_called_once()
            args = grupos_gastos.guardar_movimiento.call_args.args
            self.assertEqual(args[2:6], (CUENTA, CATEGORIA, "EXPENSE", Decimal("100.00")))
            self.assertEqual(args[8:10], ("GROUP_EXPENSE", f"grupo:gasto:{SOLICITUD}"))
        self.assertEqual(primera, {"id": gasto})
        self.assertEqual(reintento, primera)
        insercion_gasto, insercion_cuotas, consulta_reintento = conexion.execute.call_args_list
        self.assertEqual(insercion_gasto.args[1]["movimiento"], movimiento)
        self.assertEqual(insercion_gasto.args[1]["pagador"], DEUDOR)
        self.assertEqual(sum(cuota["importe"] for cuota in insercion_cuotas.args[1]), Decimal("100.00"))
        self.assertEqual(consulta_reintento.args[1], {"grupo": GRUPO, "previo": movimiento})

    # Verifica que las deudas se agreguen por deudor, acreedor y moneda.
    def test_hu30_calcula_lo_que_debe_y_lo_que_le_deben_por_moneda(self):
        with sqlite3.connect(":memory:") as base:
            self.addCleanup(base.close)
            base.row_factory = sqlite3.Row
            base.executescript("""
                CREATE TABLE group_expenses (id, paid_by_member_id, personal_transaction_id, created_at, group_id, cancelled_at);
                CREATE TABLE group_expense_splits (id, member_id, amount, group_expense_id);
                CREATE TABLE group_members (id, group_id);
                CREATE TABLE transactions (id, occurred_on, account_id, user_id, status);
                CREATE TABLE accounts (id, user_id, currency);
                CREATE TABLE settlement_allocations (expense_split_id, amount);
                INSERT INTO group_members VALUES ('ana','viaje'), ('bruno','viaje'), ('carla','viaje');
                INSERT INTO accounts VALUES ('caja','titular','PEN'), ('banco','titular','USD');
                INSERT INTO transactions VALUES ('t1','2026-12-01','caja','titular','CONFIRMED'),
                    ('t2','2026-12-02','banco','titular','CONFIRMED'), ('t3','2026-12-03','caja','titular','CONFIRMED');
                INSERT INTO group_expenses VALUES ('g1','ana','t1','2026-12-01','viaje',NULL),
                    ('g2','bruno','t2','2026-12-02','viaje',NULL), ('g3','bruno','t3','2026-12-03','viaje',NULL);
                INSERT INTO group_expense_splits VALUES ('s1','bruno',35,'g1'), ('s2','ana',8,'g2'),
                    ('s3','carla',20,'g3'), ('s4','ana',6,'g1');
                INSERT INTO settlement_allocations VALUES ('s1',10);
            """)
            conexion = Mock()
            conexion.execute.side_effect = lambda sql, datos: lista_sql([
                dict(registro) for registro in base.execute(str(sql).replace("qori.", ""), datos)
            ])
            resultado = grupos_deudas.listar_deudas(conexion, "viaje", "ana")
        self.assertEqual(resultado, [
            {"deudor_id": "bruno", "acreedor_id": "ana", "moneda": "PEN", "importe": 25},
            {"deudor_id": "ana", "acreedor_id": "bruno", "moneda": "USD", "importe": 8},
        ])

    def test_hu39_consulta_cuotas_y_liquidaciones_con_el_esquema_anterior(self):
        with sqlite3.connect(":memory:") as base:
            self.addCleanup(base.close)
            base.row_factory = sqlite3.Row
            base.executescript("""
                CREATE TABLE group_expenses (id, group_id, paid_by_member_id, personal_transaction_id, created_at, cancelled_at);
                CREATE TABLE group_expense_splits (id, group_expense_id, member_id, amount);
                CREATE TABLE group_members (id, group_id, user_id);
                CREATE TABLE profiles (user_id, display_name);
                CREATE TABLE transactions (id, account_id, user_id, status, occurred_on, description);
                CREATE TABLE accounts (id, user_id, currency);
                CREATE TABLE settlement_allocations (expense_split_id, amount);
                CREATE TABLE group_settlements (id, group_id, from_member_id, to_member_id, currency, settled_on, amount);
                INSERT INTO profiles VALUES ('a','Ana'), ('b','Bruno');
                INSERT INTO group_members VALUES ('ana','viaje','a'), ('bruno','viaje','b');
                INSERT INTO accounts VALUES ('caja','a','PEN');
                INSERT INTO transactions VALUES ('t1','caja','a','CONFIRMED','2026-12-01','Almuerzo');
                INSERT INTO group_expenses VALUES ('g1','viaje','ana','t1','2026-12-01',NULL);
                INSERT INTO group_expense_splits VALUES ('s1','g1','bruno',35);
                INSERT INTO settlement_allocations VALUES ('s1',10);
                INSERT INTO group_settlements VALUES ('p1','viaje','bruno','ana','PEN','2026-12-02',10);
            """)
            conexion = Mock()
            conexion.execute.side_effect = lambda sql, datos: lista_sql([
                dict(registro) for registro in base.execute(str(sql).replace("qori.", ""), datos)
            ])
            with patch.object(reportes, "acceso_grupo", return_value={"nombre": "Viaje"}):
                cuota, pago = reportes.grupo(conexion, USUARIO, "viaje", "2026-12-01", "2026-12-31", "PEN")
        self.assertEqual((cuota["tipo"], cuota["pagador"], cuota["nombre"], cuota["importe"], cuota["restante"]),
                         ("SHARE", "Ana", "Almuerzo", 35, 25))
        self.assertEqual((pago["tipo"], pago["pagador"], pago["participante"], pago["importe"]),
                         ("SETTLEMENT", "Bruno", "Ana", 10))

    # Construye los datos de una liquidación con moneda e importe fijos.
    def datos_liquidacion(self):
        return RegistrarLiquidacion(acreedor_id=ACREEDOR, cuenta_id=CUENTA, categoria_id=CATEGORIA,
                                    moneda="USD", importe="12.50", solicitud_id=SOLICITUD)

    # Verifica que un pago parcial se aplique primero a las cuotas más antiguas.
    def test_hu31_distribuye_un_abono_parcial_empezando_por_la_cuota_mas_antigua(self):
        conexion = Mock()
        antigua, reciente = UUID(int=9), UUID(int=10)
        conexion.execute.side_effect = [
            lista_sql([{"id": antigua, "pendiente": Decimal("10")}, {"id": reciente, "pendiente": Decimal("6")}]),
            escalar(PAGO), None,
        ]
        with patch.multiple(grupos_deudas, acceso_grupo=Mock(return_value={"miembro_id": DEUDOR}),
                            movimiento_previo=Mock(return_value=None), comprobar_miembros=Mock(),
                            cuenta_del_movimiento=Mock(), guardar_movimiento=Mock(return_value=UUID(int=11)),
                            auditar_grupo=Mock()):
            respuesta = grupos_deudas.registrar_liquidacion(conexion, GRUPO, USUARIO, self.datos_liquidacion())
        self.assertEqual(respuesta, {"id": PAGO})
        aplicaciones = conexion.execute.call_args.args[1]
        self.assertEqual([(p["cuota"], p["importe"]) for p in aplicaciones],
                         [(antigua, Decimal("10.00")), (reciente, Decimal("2.50"))])

    # Verifica que repetir un pago o una recepción no inserte otro movimiento.
    def test_hu31_repetir_el_pago_o_la_recepcion_no_inserta_otra_vez(self):
        conexion = Mock()
        registrado = UUID(int=11)
        conexion.execute.side_effect = [escalar(PAGO), fila({"receiver_transaction_id": registrado})]
        guardar = Mock()
        with patch.multiple(grupos_deudas, acceso_grupo=Mock(return_value={"miembro_id": DEUDOR}),
                            movimiento_previo=Mock(return_value=registrado), guardar_movimiento=guardar):
            pago = grupos_deudas.registrar_liquidacion(conexion, GRUPO, USUARIO, self.datos_liquidacion())
            recepcion = grupos_deudas.recibir_liquidacion(
                conexion, GRUPO, PAGO, USUARIO, RecibirLiquidacion(cuenta_id=CUENTA, categoria_id=CATEGORIA)
            )
        self.assertEqual(pago, recepcion)
        self.assertEqual(pago, {"id": PAGO})
        self.assertEqual(conexion.execute.call_count, 2)
        guardar.assert_not_called()