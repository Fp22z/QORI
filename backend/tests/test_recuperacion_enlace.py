from types import SimpleNamespace
from unittest import IsolatedAsyncioTestCase
from unittest.mock import AsyncMock, patch

from fastapi import HTTPException
from routers import recuperacion


class RecuperacionEnlaceTest(IsolatedAsyncioTestCase):
    def preparar_cliente(self, post, put=None):
        cliente = AsyncMock()
        cliente.__aenter__.return_value = cliente
        cliente.post.side_effect = post
        if put is not None:
            cliente.put.return_value = put
        config = patch.multiple(recuperacion, SUPABASE_URL="https://supabase.invalid", SUPABASE_KEY="publica-de-prueba")
        config.start()
        self.addCleanup(config.stop)
        red = patch.object(recuperacion.httpx, "AsyncClient", return_value=cliente)
        red.start()
        self.addCleanup(red.stop)
        return cliente

    async def test_solicita_enlace_pkce_y_no_revela_existencia(self):
        cliente = self.preparar_cliente([SimpleNamespace(status_code=200), SimpleNamespace(status_code=404), SimpleNamespace(status_code=429)])
        datos = recuperacion.SolicitarEnlace(correo="persona@qori.invalid", desafio="a" * 43)
        enviado = await recuperacion.solicitar_enlace(datos)
        self.assertEqual(enviado, await recuperacion.solicitar_enlace(datos))
        self.assertEqual(enviado, await recuperacion.solicitar_enlace(datos))
        kwargs = cliente.post.call_args.kwargs
        self.assertEqual(kwargs["params"]["redirect_to"], "com.qori.app://recuperacion")
        self.assertEqual(kwargs["json"]["code_challenge_method"], "s256")

    async def test_canjes_invalidos_no_cambian_la_contrasena(self):
        cliente = self.preparar_cliente([SimpleNamespace(status_code=400)])
        datos = recuperacion.RestablecerContrasena(codigo="caducado", verificador="b" * 43, nueva_contrasena="Ejemplo1!")
        with self.assertRaises(HTTPException) as fallo:
            await recuperacion.restablecer_contrasena(datos)
        self.assertEqual(fallo.exception.status_code, 400)
        cliente.put.assert_not_called()

    async def test_canjes_validos_cambian_solo_la_sesion_recuperada(self):
        cliente = self.preparar_cliente([
            SimpleNamespace(status_code=200, json=lambda: {"access_token": "temporal-de-prueba"}),
            SimpleNamespace(status_code=204),
        ], SimpleNamespace(status_code=200))
        datos = recuperacion.RestablecerContrasena(codigo="codigo", verificador="b" * 43, nueva_contrasena="Ejemplo1!")
        respuesta = await recuperacion.restablecer_contrasena(datos)
        self.assertEqual(set(respuesta), {"estado", "mensaje"})
        self.assertEqual(cliente.post.call_args_list[0].kwargs["params"]["grant_type"], "pkce")
        self.assertEqual(cliente.put.call_args.kwargs["headers"]["Authorization"], "Bearer temporal-de-prueba")
        self.assertEqual(cliente.post.call_args_list[1].kwargs["params"], {"scope": "local"})
