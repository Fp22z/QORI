import sqlite3
import unittest
from contextlib import contextmanager
from datetime import date
from hashlib import sha256
from types import SimpleNamespace
from unittest.mock import patch
from uuid import UUID

from fastapi import FastAPI, HTTPException
from fastapi.testclient import TestClient
from sqlalchemy.exc import SQLAlchemyError

from test_editar_cuentas import cuentas
from test_movimientos import movimientos


class DesactivarCuentasTest(unittest.TestCase):
    # Prepara cuentas y movimientos SQLite para probar su desactivación.
    def setUp(self):
        self.usuario = UUID(int=1)
        self.otro = UUID(int=2)
        self.cuenta = UUID(int=11)
        self.ajena = UUID(int=12)
        self.otra_cuenta = UUID(int=13)
        self.sql = sqlite3.connect(":memory:", check_same_thread=False)
        self.sql.row_factory = sqlite3.Row
        self.addCleanup(self.sql.close)
        self.sql.executescript("""
            CREATE TABLE accounts(id, user_id, status, archived_at, opening_balance, opening_on);
            CREATE TABLE transactions(id, user_id, account_id, type, amount, status, idempotency_key, request_hash);
            CREATE TABLE internal_transfers(user_id, from_account_id, to_account_id, amount, status);
            CREATE TABLE goal_reservations(account_id, amount, status);
        """)
        self.sql.executemany("INSERT INTO accounts VALUES (?, ?, 'ACTIVE', NULL, 0, '2024-01-01')", [
            (str(self.cuenta), str(self.usuario)),
            (str(self.ajena), str(self.otro)),
            (str(self.otra_cuenta), str(self.usuario)),
        ])
        self.sql.commit()
        self.consultas = []
        self.fallo = False

        motor = SimpleNamespace(begin=self.transaccion)
        for router in (cuentas, movimientos):
            parche = patch.object(router, "engine", motor)
            parche.start()
            self.addCleanup(parche.stop)

        app = FastAPI()
        app.include_router(cuentas.router)
        app.include_router(movimientos.router)
        for router in (cuentas, movimientos):
            app.dependency_overrides[router.require_user_id] = lambda: self.usuario
        self.app = app
        self.cliente = TestClient(app)
        self.addCleanup(self.cliente.close)

    # Ejecuta una transacción simulada sobre la base de prueba.
    @contextmanager
    def transaccion(self):
        with self.sql:
            yield self

    # Ejecuta SQL adaptado a SQLite y simula fallos de base de datos.
    def execute(self, sentencia, params=None):
        sql = str(sentencia)
        self.consultas.append(sql)
        if self.fallo:
            raise SQLAlchemyError("Fallo aislado")
        if "SET TRANSACTION" in sql or "pg_advisory_xact_lock" in sql:
            return Resultado(None)
        comando = sql.replace("qori.", "").replace("FOR UPDATE", "")
        valores = {k: str(v) if isinstance(v, UUID) else v for k, v in params.items()}
        return Resultado(self.sql.execute(comando, valores).fetchone())

    # Envía una solicitud para archivar la cuenta recibida.
    def archivar(self, cuenta=None):
        return self.cliente.patch(f"/cuentas/{cuenta or self.cuenta}/desactivar")

    # Lee el estado y saldo inicial guardados para la cuenta.
    def estado(self, cuenta=None):
        return tuple(self.sql.execute(
            "SELECT status, archived_at, opening_balance FROM accounts WHERE id = ?",
            (str(cuenta or self.cuenta),)
        ).fetchone())

    # Inserta un movimiento de prueba con el estado e idempotencia solicitados.
    def movimiento(self, tipo, importe, estado="CONFIRMED", clave=None, huella=None):
        self.sql.execute("INSERT INTO transactions VALUES (?, ?, ?, ?, ?, ?, ?, ?)", (
            str(UUID(int=42 if tipo == "INCOME" else 43)),
            str(self.usuario), str(self.cuenta), tipo, importe, estado, clave, huella,
        ))
        self.sql.commit()

    # Verifica que archivar conserve el historial y que repetir no vuelva a escribir.
    def test_archiva_sin_borrar_historial_ni_tocar_importes_y_repetir_no_escribe(self):
        self.sql.execute("UPDATE accounts SET opening_balance = 80 WHERE id = ?", (str(self.cuenta),))
        self.movimiento("INCOME", 25)
        self.movimiento("EXPENSE", 105)
        antes = [tuple(fila) for fila in self.sql.execute("SELECT * FROM transactions")]
        respuesta = self.archivar()
        self.assertEqual(respuesta.status_code, 204)
        self.assertEqual(respuesta.content, b"")
        despues = self.estado()
        self.assertEqual(despues[0], "ARCHIVED")
        self.assertIsNotNone(despues[1])
        self.assertEqual(despues[2], 80)
        self.assertEqual(antes, [tuple(fila) for fila in self.sql.execute("SELECT * FROM transactions")])
        self.assertIn("FOR UPDATE", self.consultas[1])
        self.assertIn("registered_balance", self.consultas[2])

        self.assertEqual(self.archivar().status_code, 204)
        self.assertEqual(self.estado(), despues)
        self.assertEqual(sum("UPDATE qori.accounts" in sql for sql in self.consultas), 1)

    # Verifica que las cuentas ajenas e inexistentes produzcan la misma respuesta.
    def test_protege_cuentas_ajenas_e_inexistentes(self):
        ajena = self.archivar(self.ajena)
        inexistente = self.archivar(UUID(int=99))
        self.assertEqual((ajena.status_code, inexistente.status_code), (404, 404))
        self.assertEqual(ajena.json(), inexistente.json())
        self.assertEqual(self.estado(self.ajena)[0], "ACTIVE")
        self.assertFalse(any("UPDATE qori.accounts" in sql for sql in self.consultas))

    # Verifica que un saldo distinto de cero por movimientos o transferencias impida archivar.
    def test_no_archiva_con_saldo_positivo_o_negativo_y_cuenta_transferencias(self):
        for origen, destino in (
            (self.cuenta, self.otra_cuenta),
            (self.otra_cuenta, self.cuenta),
        ):
            with self.subTest(origen=origen):
                self.sql.execute("DELETE FROM internal_transfers")
                self.sql.execute("INSERT INTO internal_transfers VALUES (?, ?, ?, 10, 'CONFIRMED')", (
                    str(self.usuario), str(origen), str(destino)
                ))
                self.sql.commit()
                respuesta = self.archivar()
                self.assertEqual(respuesta.status_code, 409)
                self.assertEqual(respuesta.json()["detail"]["code"], "CUENTA_CON_SALDO")
                self.assertEqual(self.estado()[0], "ACTIVE")

    # Verifica que reservas y operaciones pendientes bloqueen la desactivación.
    def test_bloquea_reservas_y_confirmaciones_pendientes(self):
        self.sql.execute("INSERT INTO goal_reservations VALUES (?, 10, 'ACTIVE')", (str(self.cuenta),))
        self.sql.commit()
        reserva = self.archivar()
        self.assertEqual(reserva.status_code, 409)
        self.assertEqual(reserva.json()["detail"]["code"], "CUENTA_CON_RESERVAS")
        self.sql.execute("UPDATE goal_reservations SET status = 'REVERSED'")
        self.movimiento("INCOME", 15, "PENDING")
        operacion = self.archivar()
        self.assertEqual(operacion.status_code, 409)
        self.assertEqual(operacion.json()["detail"]["code"], "CUENTA_CON_PENDIENTES")

        self.sql.execute("UPDATE transactions SET status = 'CANCELLED'")
        self.sql.execute("INSERT INTO internal_transfers VALUES (?, ?, ?, 10, 'PENDING')", (
            str(self.usuario), str(self.otra_cuenta), str(self.cuenta)
        ))
        self.sql.commit()
        transferencia = self.archivar()
        self.assertEqual(transferencia.status_code, 409)
        self.assertEqual(transferencia.json()["detail"]["code"], "CUENTA_CON_PENDIENTES")
        self.assertEqual(self.estado()[0], "ACTIVE")

    # Verifica que no se registren ingresos ni gastos en una cuenta archivada.
    def test_ingresos_y_gastos_nuevos_rechazan_una_cuenta_archivada(self):
        self.assertEqual(self.archivar().status_code, 204)
        datos = {
            "account_id": str(self.cuenta), "category_id": str(UUID(int=30)),
            "occurred_on": date(2024, 1, 1).isoformat(), "amount": "5.00",
            "request_id": str(UUID(int=31)),
        }
        for endpoint in ("ingresos", "gastos"):
            respuesta = self.cliente.post(f"/movimientos/{endpoint}", json=datos)
            self.assertEqual(respuesta.status_code, 404, respuesta.text)
        self.assertFalse(any("INSERT INTO qori.transactions" in sql for sql in self.consultas))

    # Verifica que un reintento idempotente conserve el ingreso tras archivar la cuenta.
    def test_reintento_de_ingreso_confirmado_conserva_su_id_despues_del_archivado(self):
        categoria = UUID(int=30)
        clave = UUID(int=31)
        fecha = "2024-01-01"
        huella = sha256(f"{self.cuenta}|{categoria}|{fecha}|5.00".encode()).hexdigest()
        self.movimiento("INCOME", 5, clave=str(clave), huella=huella)
        self.movimiento("EXPENSE", 5)
        self.assertEqual(self.archivar().status_code, 204)

        respuesta = self.cliente.post("/movimientos/ingresos", json={
            "account_id": str(self.cuenta), "category_id": str(categoria),
            "occurred_on": fecha, "amount": "5.00", "request_id": str(clave),
        })
        self.assertEqual(respuesta.status_code, 201)
        self.assertEqual(respuesta.json(), {"id": str(UUID(int=42))})
        self.assertFalse(any("INSERT INTO qori.transactions" in sql for sql in self.consultas))

    # Verifica que errores de sesión y base de datos se traduzcan sin alterar la cuenta.
    def test_sesion_invalida_y_fallo_de_base_de_datos(self):
        self.fallo = True
        self.assertEqual(self.archivar().status_code, 503)

        # Simula la dependencia de autenticación rechazando la solicitud.
        def denegar():
            raise HTTPException(401, "Sesión inválida")

        self.app.dependency_overrides[cuentas.require_user_id] = denegar
        consultas = len(self.consultas)
        self.assertEqual(self.archivar().status_code, 401)
        self.assertEqual(len(self.consultas), consultas)
        self.assertEqual(self.estado()[0], "ACTIVE")


class Resultado:
    # Conserva la fila devuelta por la consulta simulada.
    def __init__(self, row):
        self.row = row

    # Expone el resultado en el formato mappings de SQLAlchemy.
    def mappings(self):
        return self

    # Devuelve la fila o None cuando la consulta no encuentra registros.
    def one_or_none(self):
        return self.row

    # Devuelve la única fila solicitada.
    def one(self):
        return self.row

    # Devuelve el primer valor de la fila o None si no existe.
    def scalar_one_or_none(self):
        return None if self.row is None else self.row[0]
