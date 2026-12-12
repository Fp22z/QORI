package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParseException
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CreateIncomeRequest
import com.qori.app.repository.ConfirmacionPendiente
import com.qori.app.repository.ConfirmacionesPendientes
import com.qori.app.repository.EstadoEnvio
import com.qori.app.repository.IncomeRepository
import com.qori.app.repository.esRechazoDefinitivo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class IncomeViewModel(
    private val confirmaciones: ConfirmacionesPendientes,
    private val anterior: ConfirmacionAnteriorViewModel,
    private val repository: IncomeRepository = IncomeRepository()
) : ViewModel() {

    private var cargaActual: Job? = null

    var accounts by mutableStateOf<List<AccountResponse>?>(null)
        private set

    var categories by mutableStateOf<List<CategoryResponse>?>(null)
        private set

    var loadError by mutableStateOf("")
        private set

    var error by mutableStateOf("")
        private set

    var saving by mutableStateOf(false)
        private set

    var verificando by mutableStateOf(false)
        private set

    var saved by mutableStateOf(false)
        private set

    var pendiente by mutableStateOf<ConfirmacionPendiente?>(null)
        private set

    // Carga datos y actualiza el estado visible con el resultado o el error.
    fun cargarDatos(token: String) {
        if (saving || verificando) return
        cargaActual?.cancel()

        cargaActual = viewModelScope.launch {
            accounts = null
            categories = null
            loadError = ""

            try {
                pendiente = confirmaciones.leer()
            } catch (_: IOException) {
                loadError = "No se pudo recuperar la confirmación pendiente."
                return@launch
            }

            try {
                val cuentasResponse = repository.obtenerCuentas(token)
                val cuentas = cuentasResponse.body()

                if (!cuentasResponse.isSuccessful || cuentas == null) {
                    loadError = mensajeCarga(cuentasResponse.code())
                    return@launch
                }

                try {
                    pendiente = anterior.recuperar(cuentas, confirmaciones)
                } catch (_: IOException) {
                    loadError = "No se pudo recuperar la confirmación pendiente."
                    return@launch
                }

                accounts = cuentas

                val categoriasResponse = repository.obtenerCategorias(token)
                val categorias = categoriasResponse.body()

                if (!categoriasResponse.isSuccessful || categorias == null) {
                    loadError = mensajeCarga(categoriasResponse.code())
                    return@launch
                }

                categories = categorias

            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                loadError = "No hay conexión con el servidor."
            }
        }
    }

    // Construye el mensaje para carga y actualiza el estado visible con el resultado o el error.
    private fun mensajeCarga(code: Int): String {
        return if (code == 401) {
            "Tu sesión expiró. Vuelve a iniciar sesión."
        } else {
            "No se pudieron cargar los datos."
        }
    }


    // Registra ingreso y actualiza el estado visible con el resultado o el error.
    fun registrarIngreso(
        token: String,
        accountId: String,
        categoryId: String,
        date: String,
        amount: String
    ) {
        if (saving || verificando || saved || accounts == null || categories == null || loadError.isNotEmpty()) return

        val confirmacionPendiente = pendiente
        if (confirmacionPendiente != null) {
            enviarIngreso(token, confirmacionPendiente)
            return
        }

        val normalizedAmount = normalizarImporteMovimiento(amount)
        val today = LocalDate.now(ZoneId.of("America/Lima"))

        val account = accounts.orEmpty().find { it.id == accountId }

        val selectedDate = runCatching {
            LocalDate.parse(date)
        }.getOrNull()

        val openingDate = account?.let {
            runCatching {
                LocalDate.parse(it.openingOn)
            }.getOrNull()
        }

        error = when {
            account == null ->
                "Selecciona una cuenta."

            categories.orEmpty().none { it.id == categoryId } ->
                "Selecciona una categoría de ingreso."

            selectedDate == null ->
                "Selecciona una fecha válida."

            selectedDate > today ->
                "La fecha no puede estar en el futuro."

            openingDate == null ->
                "No se pudo verificar la apertura de la cuenta."

            selectedDate < openingDate ->
                "El ingreso no puede ser anterior a la apertura de la cuenta."

            else -> errorImporteMovimiento(normalizedAmount).orEmpty()
        }

        if (error.isNotEmpty()) return

        val confirmacion = ConfirmacionPendiente(
            accountId, categoryId, date, normalizedAmount, UUID.randomUUID().toString()
        )
        enviarIngreso(token, confirmacion)
    }

    // Envíar ingreso y actualiza el estado visible con el resultado o el error.
    private fun enviarIngreso(token: String, propuesta: ConfirmacionPendiente) {
        saving = true
        saved = false
        error = ""

        viewModelScope.launch {
            try {
                val guardada = try {
                    confirmaciones.guardarSiNoExiste(propuesta)
                } catch (_: IOException) {
                    error = "No se pudo guardar la confirmación en este dispositivo. Intenta nuevamente."
                    return@launch
                }
                pendiente = guardada
                if (guardada.requestId != propuesta.requestId) {
                    error = "Ya hay una confirmación pendiente. Reintenta con los mismos datos."
                    return@launch
                }

                // El estado se guarda antes de enviar, incluso si la app se cierra durante el POST.
                val confirmacion = try {
                    confirmaciones.marcarEnvio(guardada.requestId)
                } catch (_: IOException) {
                    error = "No se pudo guardar la confirmación en este dispositivo. Intenta nuevamente."
                    return@launch
                }
                if (confirmacion == null) {
                    pendiente = confirmaciones.leer()
                    error = "La confirmación cambió. Revisa el movimiento antes de confirmar nuevamente."
                    return@launch
                }
                pendiente = confirmacion

                val datos = CreateIncomeRequest(
                    confirmacion.accountId,
                    confirmacion.categoryId,
                    confirmacion.date,
                    confirmacion.amount,
                    confirmacion.requestId
                )
                val respuesta = repository.registrarIngreso(token, datos)
                val code = respuesta.code()
                val idMovimiento = respuesta.body()?.id
                val confirmado = (code == 200 || code == 201) && idMovimiento != null &&
                        runCatching {
                            UUID.fromString(idMovimiento).toString().equals(idMovimiento, ignoreCase = true)
                        }.getOrDefault(false)
                if (confirmado) {
                    confirmaciones.resolver(confirmacion.requestId)
                    pendiente = null
                    saved = true
                } else {
                    val rechazoInicial = confirmacion.estadoEnvio == EstadoEnvio.PRIMER_ENVIO &&
                            esRechazoDefinitivo(respuesta) &&
                            confirmaciones.resolver(confirmacion.requestId, soloPrimerEnvio = true)
                    if (rechazoInicial) pendiente = null

                    error = when {
                        code == 401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
                        code == 409 -> "No se pudo confirmar el estado del ingreso. No crees otra confirmación hasta verificar el movimiento."
                        rechazoInicial && code == 404 -> "La cuenta ya no está disponible."
                        rechazoInicial && code == 422 -> "Revisa la cuenta, la categoría, la fecha y el importe."
                        else -> "No se pudo confirmar el ingreso. Reintenta con los mismos datos."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                error = "Se perdió la conexión. Reintenta la misma confirmación."
            } catch (_: JsonParseException) {
                error = "No se pudo leer la respuesta. Reintenta la misma confirmación."
            } finally {
                saving = false
            }
        }
    }

    // Verifica confirmación y actualiza el estado visible con el resultado o el error.
    fun verificarConfirmacion(token: String) {
        val consultada = pendiente ?: return
        if (saving || verificando || cargaActual?.isActive == true) return

        verificando = true
        error = ""

        viewModelScope.launch {
            try {
                val resultado = verificarPendiente(
                    requestId = consultada.requestId,
                    tipoEsperado = "INCOME",
                    consultar = { repository.verificarConfirmacion(token, it) },
                    sigueVigente = { pendiente?.requestId == it },
                    resolver = { confirmaciones.resolver(it) }
                ) ?: return@launch

                if (resultado.confirmada) {
                    pendiente = null
                    saved = true
                } else {
                    error = resultado.mensaje
                }
            } finally {
                verificando = false
            }
        }
    }

    // Consume guardado y actualiza el estado visible con el resultado o el error.
    fun consumirGuardado() {
        saved = false
    }
}
