package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.qori.app.data.model.CreateAccountRequest
import com.qori.app.data.model.CreateAccountResponse
import com.qori.app.repository.CreateAccountRepository
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.time.LocalDate

class CreateAccountViewModel(
    private val repository: CreateAccountRepository = CreateAccountRepository()
) : ViewModel() {
    private var solicitudActual: Call<CreateAccountResponse>? = null

    var saving by mutableStateOf(false)
        private set

    var error by mutableStateOf("")
        private set

    var saved by mutableStateOf(false)
        private set

    // Crea cuenta y actualiza el estado visible con el resultado o el error.
    fun crearCuenta(
        token: String,
        nombre: String,
        tipo: String,
        moneda: String,
        saldo: String,
        fecha: LocalDate?
    ) {
        if (saving) return

        val nombreLimpio = nombre.trim()
        val saldoNormalizado = saldo.trim().replace(',', '.')

        error = when {
            nombreLimpio.isEmpty() ->
                "Ingresa el nombre."

            nombreLimpio.length > 120 ->
                "El nombre admite hasta 120 caracteres."

            tipo.isEmpty() ->
                "Selecciona el tipo de cuenta."

            moneda.isEmpty() ->
                "Selecciona la moneda."

            !saldoNormalizado.matches(
                Regex("[0-9]{1,17}([.][0-9]{1,2})?")
            ) ->
                "Ingresa un saldo desde cero con hasta dos decimales."

            else -> ""
        }

        if (error.isNotEmpty()) return

        val cuenta = CreateAccountRequest(
            nombreLimpio,
            tipo,
            moneda,
            saldoNormalizado,
            fecha?.toString()
        )

        saving = true
        saved = false

        val solicitud = repository.crearCuenta(token, cuenta)
        solicitudActual = solicitud

        solicitud.enqueue(object : Callback<CreateAccountResponse> {

            // On response y actualiza el estado visible con el resultado o el error.
            override fun onResponse(
                call: Call<CreateAccountResponse>,
                response: Response<CreateAccountResponse>
            ) {
                if (call.isCanceled) return

                saving = false

                if (response.isSuccessful && response.body() != null) {
                    saved = true
                } else {
                    error = when (response.code()) {
                        401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
                        403 -> "Necesitas un perfil para crear una cuenta."
                        422 -> "Revisa los datos de la cuenta."
                        else -> "No se pudo guardar la cuenta."
                    }
                }
            }

            // On failure y actualiza el estado visible con el resultado o el error.
            override fun onFailure(
                call: Call<CreateAccountResponse>,
                t: Throwable
            ) {
                if (call.isCanceled) return

                saving = false
                error = "Error de conexión al guardar la cuenta."
            }
        })
    }

    // Consume guardado y actualiza el estado visible con el resultado o el error.
    fun consumirGuardado() {
        saved = false
    }

    // On cleared y actualiza el estado visible con el resultado o el error.
    override fun onCleared() {
        solicitudActual?.cancel()
        super.onCleared()
    }
}
