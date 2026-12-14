from unittest import IsolatedAsyncioTestCase, TestCase
from unittest.mock import AsyncMock, MagicMock, Mock, patch
from uuid import UUID

from fastapi import HTTPException
from pydantic import ValidationError

from soporte_unitario import cargar_router, fila


auth = cargar_router("auth")
recuperacion = cargar_router("recuperacion")
perfil = cargar_router("perfil")


class RegistroTest(IsolatedAsyncioTestCase):
    # Verifica que el registro normalice el nombre y el correo enviados a Supabase.
    async def test_hu01_normaliza_los_datos_del_registro(self):
        cliente = AsyncMock()
        cliente.post.return_value = Mock(status_code=200)
        contexto = MagicMock()
        contexto.__aenter__.return_value = cliente
        datos = auth.RegistroUsuario(nombre="  Ana  ", correo=" ANA@EXAMPLE.INVALID ", contrasena="Ejemplo1!")
        with patch.multiple(auth, SUPABASE_URL="https://example.invalid", SUPABASE_KEY="clave-de-prueba"), \
                patch.object(auth.httpx, "AsyncClient", return_value=contexto):
            respuesta = await auth.registrar_usuario(datos)
        self.assertEqual(respuesta["estado"], "OK")
        self.assertEqual(cliente.post.await_args.kwargs["json"]["email"], "ana@example.invalid")
        self.assertEqual(cliente.post.await_args.kwargs["json"]["data"], {"display_name": "Ana"})

    # Verifica que se rechacen correos inválidos y contraseñas cortas antes de llamar a Supabase.
    async def test_hu01_rechaza_correo_y_contrasena_invalidos_antes_de_enviar(self):
        with patch.object(auth.httpx, "AsyncClient") as cliente:
            for correo, contrasena in [("sin-arroba", "Ejemplo1!"), ("ana@example.invalid", "corta")]:
                with self.subTest(correo=correo), self.assertRaises(HTTPException) as error:
                    await auth.registrar_usuario(
                        auth.RegistroUsuario(nombre="Ana", correo=correo, contrasena=contrasena)
                    )
                self.assertEqual(error.exception.status_code, 400)
            cliente.assert_not_called()


class RecuperacionTest(IsolatedAsyncioTestCase):
    # Verifica que solicitar recuperación devuelva el mismo mensaje exista o no el correo.
    async def test_hu11_la_respuesta_no_revela_si_el_correo_existe(self):
        cliente = AsyncMock()
        cliente.post.side_effect = [Mock(status_code=200), Mock(status_code=404)]
        contexto = MagicMock()
        contexto.__aenter__.return_value = cliente
        with patch.multiple(recuperacion, SUPABASE_URL="https://example.invalid", SUPABASE_KEY="clave-de-prueba"), \
                patch.object(recuperacion.httpx, "AsyncClient", return_value=contexto):
            existe = await recuperacion.solicitar_enlace(recuperacion.SolicitarEnlace(desafio='a' * 43, correo="ana@example.invalid"))
            no_existe = await recuperacion.solicitar_enlace(
                recuperacion.SolicitarEnlace(desafio='a' * 43, correo="nadie@example.invalid")
            )
        self.assertEqual(existe, no_existe)
        self.assertEqual(existe["estado"], "OK")


class PerfilTest(TestCase):
    # Verifica que el perfil autenticado guarde el nombre normalizado y las preferencias recibidas.
    def test_hu12_guarda_nombre_e_idioma_del_usuario_autenticado(self):
        usuario = UUID(int=1)
        datos = perfil.UpdateProfileRequest(display_name="  Ana  ", preferred_language="en", preferred_currency="USD")
        motor = MagicMock()
        conexion = motor.begin.return_value.__enter__.return_value
        conexion.execute.return_value = fila({**datos.model_dump(), "timezone": "America/Lima"})
        with patch.object(perfil, "engine", motor):
            guardado = perfil.update_profile(datos, usuario)
        self.assertEqual(guardado.display_name, "Ana")
        self.assertEqual(guardado.preferred_language, "en")
        self.assertEqual(conexion.execute.call_args.args[1]["user_id"], usuario)

    # Verifica que el modelo rechace un idioma que no está disponible.
    def test_hu12_rechaza_idioma_no_disponible(self):
        with self.assertRaises(ValidationError):
            perfil.UpdateProfileRequest(display_name="Ana", preferred_language="fr", preferred_currency="PEN")