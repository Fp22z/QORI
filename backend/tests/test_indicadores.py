import importlib.util
import sys
from decimal import Decimal
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch
from uuid import UUID

from fastapi import HTTPException
from sqlalchemy.exc import SQLAlchemyError

from test_corregir_movimientos import MovimientosConDatos, movimientos, uid


# Importa el router de saldos con dependencias externas sustituidas.
def cargar_saldos():
    ruta = Path(__file__).resolve().parents[1] / "routers" / "saldos.py"
    spec = importlib.util.spec_from_file_location("saldos_bajo_prueba", ruta)
    modulo = importlib.util.module_from_spec(spec)

    # Evita que la prueba intente consultar Supabase.
    def sin_sesion_real():
        raise AssertionError("Estas pruebas no usan Supabase")

    with patch.dict(sys.modules, {
        "database": SimpleNamespace(engine=None),
        "routers.session": SimpleNamespace(require_user_id=sin_sesion_real),
    }):
        spec.loader.exec_module(modulo)
    return modulo


saldos = cargar_saldos()


class IndicadoresTest(MovimientosConDatos):
    # Añade el router de indicadores y prepara su conexión de prueba.
    def setUp(self):
        super().setUp()
        parche = patch.object(saldos, "engine", SimpleNamespace(connect=self.conectar))
        parche.start()
        self.addCleanup(parche.stop)
        self.app.include_router(saldos.router)
        self.app.dependency_overrides[saldos.require_user_id] = lambda: UUID(uid(100))

    # Consulta los indicadores y los convierte en valores numéricos agrupados por moneda.
    def consultar(self, desde="2024-01-01", hasta="2024-01-31"):
        respuesta = self.cliente.get("/indicadores", params={"desde": desde, "hasta": hasta})
        self.assertEqual(respuesta.status_code, 200, respuesta.text)
        self.assertEqual((respuesta.json()["desde"], respuesta.json()["hasta"]), (desde, hasta))
        return {fila["moneda"]: (
            Decimal(fila["ingresos"]), Decimal(fila["gastos"]), Decimal(fila["balance"]), fila["movimientos"],
        ) for fila in respuesta.json()["indicadores"]}

    # Inserta una cuenta sintética con titular, moneda y estado indicados.
    def cuenta(self, id, titular, moneda, estado="ACTIVE"):
        self.sql.execute(
            "INSERT INTO accounts VALUES (?, ?, 'Histórica', ?, '2020-01-01', ?, 0)",
            (uid(id), uid(titular), moneda, estado),
        )
        self.sql.commit()

    # Inserta un movimiento sintético con fecha, tipo, importe y estado definidos.
    def movimiento(self, id, cuenta, usuario, tipo, importe, fecha, estado="CONFIRMED"):
        self.sql.execute("""
            INSERT INTO transactions (id,user_id,account_id,category_id,type,amount,occurred_on,status,
                source,updated_at,idempotency_key,request_hash)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'MANUAL', '2024-01-02T12:00:00+00:00', ?, 'huella')
        """, (uid(id), uid(usuario), uid(cuenta), uid(2 if tipo == "INCOME" else 3),
              tipo, importe, fecha, estado, uid(id)))
        self.sql.commit()

    # Verifica que los extremos del periodo se incluyan y se excluyan otros estados y fechas.
    def test_incluye_extremos_y_excluye_fuera_de_rango_pendientes_y_anulados(self):
        self.movimiento(31, 1, 100, "INCOME", 8, "2024-01-31")
        self.movimiento(32, 1, 100, "EXPENSE", 3, "2024-01-31")
        self.movimiento(33, 1, 100, "INCOME", 90, "2023-12-31")
        self.movimiento(34, 1, 100, "EXPENSE", 90, "2024-02-01")
        self.movimiento(35, 1, 100, "INCOME", 100, "2024-01-15", "PENDING")
        self.movimiento(36, 1, 100, "EXPENSE", 100, "2024-01-15", "CANCELLED")
        self.assertEqual(self.consultar(), {"PEN": (58, 23, 35, 4)})
        self.assertEqual(self.consultar("2024-01-31", "2024-01-31"), {"PEN": (8, 3, 5, 2)})

    # Verifica la separación por moneda, el uso de cuentas archivadas y la exclusión de transferencias.
    def test_separa_monedas_incluye_cuenta_archivada_y_excluye_transferencias(self):
        self.cuenta(7, 100, "USD", "ARCHIVED")
        self.cuenta(8, 100, "PEN")
        self.movimiento(31, 7, 100, "INCOME", 25, "2024-01-07")
        self.movimiento(32, 7, 100, "EXPENSE", 25, "2024-02-01")
        self.sql.execute("""INSERT INTO internal_transfers
            (user_id,from_account_id,to_account_id,amount,status) VALUES (?,?,?,12,'CONFIRMED')""",
            (uid(100), uid(1), uid(8)))
        self.sql.commit()
        self.assertEqual(self.consultar(), {"PEN": (50, 20, 30, 2), "USD": (25, 0, 25, 1)})

    # Verifica el aislamiento por usuario y que las monedas sin actividad den cero.
    def test_aislamiento_y_periodo_vacio_por_moneda(self):
        self.cuenta(7, 100, "USD")
        self.cuenta(9, 200, "PEN")
        self.movimiento(31, 9, 200, "INCOME", 300, "2024-01-01")
        self.assertEqual(self.consultar(), {"PEN": (50, 20, 30, 2), "USD": (0, 0, 0, 0)})
        self.assertEqual(self.consultar("2025-01-01", "2025-01-31"),
                         {"PEN": (0, 0, 0, 0), "USD": (0, 0, 0, 0)})
        self.app.dependency_overrides[saldos.require_user_id] = lambda: UUID(uid(300))
        self.assertEqual(self.consultar(), {})

    # Verifica que los indicadores reflejen correcciones y anulaciones recientes.
    def test_refleja_importe_y_fecha_corregidos_y_la_anulacion(self):
        self.assertEqual(self.cliente.patch(self.ruta(11), json=self.datos(
            amount="45", occurred_on="2024-02-01",
        )).status_code, 200)
        self.assertEqual(self.consultar(), {"PEN": (0, 20, -20, 1)})
        self.assertEqual(self.consultar("2024-02-01", "2024-02-01"), {"PEN": (45, 0, 45, 1)})
        self.assertEqual(self.cliente.patch(f"/movimientos/{uid(12)}/anular").status_code, 204)
        self.assertEqual(self.consultar(), {"PEN": (0, 0, 0, 0)})

    # Verifica que el rango inválido y la falta de sesión se rechacen.
    def test_rango_invalido_y_sesion_sin_acceso(self):
        for params in ({"desde": "2024-02-30", "hasta": "2024-03-01"},
                       {"desde": "2024-02-01", "hasta": "2024-01-01"}, {"desde": "2024-01-01"}):
            with self.subTest(params=params):
                self.assertEqual(self.cliente.get("/indicadores", params=params).status_code, 422)

        # Simula el rechazo de la dependencia de autenticación.
        def denegar():
            raise HTTPException(401, "Sesión inválida")

        self.app.dependency_overrides[saldos.require_user_id] = denegar
        self.assertEqual(self.cliente.get("/indicadores?desde=2024-01-01&hasta=2024-01-02").status_code, 401)

    # Verifica que un fallo al consultar la base de datos se responda con 503.
    def test_error_de_base_de_datos_devuelve_503(self):
        with patch.object(self, "execute", side_effect=SQLAlchemyError("Error aislado")):
            self.assertEqual(self.cliente.get("/indicadores?desde=2024-01-01&hasta=2024-01-02").status_code, 503)
