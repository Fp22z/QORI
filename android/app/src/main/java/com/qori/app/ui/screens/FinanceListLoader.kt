package com.qori.app.ui.screens

import retrofit2.Response
import java.io.IOException

internal suspend fun <T> loadFinanceList(
    request: suspend () -> Response<List<T>>,
    onError: (String) -> Unit
): List<T>? {
    return try {
        val response = request()
        val result = response.body()

        if (response.isSuccessful && result != null) {
            result
        } else {
            onError(
                if (response.code() == 401)
                    "Tu sesión expiró. Vuelve a iniciar sesión."
                else
                    "No se pudieron cargar los datos."
            )
            null
        }
    } catch (_: IOException) {
        onError("No hay conexión con el servidor.")
        null
    }
}
