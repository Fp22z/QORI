package com.qori.app.viewmodel

import android.util.Patterns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParser
import com.qori.app.R
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CrearGrupoRequest
import com.qori.app.data.model.CuotaGrupoRequest
import com.qori.app.data.model.DeudaGrupo
import com.qori.app.data.model.DetalleGrupo
import com.qori.app.data.model.GastoGrupoRequest
import com.qori.app.data.model.GrupoResumen
import com.qori.app.data.model.LiquidarGrupoRequest
import com.qori.app.data.model.RecepcionGrupo
import com.qori.app.data.model.RecibirGrupoRequest
import com.qori.app.repository.GruposRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.math.BigDecimal

internal class GruposViewModel(private val repositorio: GruposRepository) : ViewModel() {
    var grupos by mutableStateOf<List<GrupoResumen>?>(null)
        private set
    var detalle by mutableStateOf<DetalleGrupo?>(null)
        private set
    var grupoId by mutableStateOf<String?>(null)
        private set
    var errorLista by mutableStateOf<Int?>(null)
        private set
    var errorOperacion by mutableStateOf<Int?>(null)
        private set
    var errorOpciones by mutableStateOf<Int?>(null)
        private set
    var cuentas by mutableStateOf<List<AccountResponse>?>(null)
        private set
    var categorias by mutableStateOf<List<CategoryResponse>?>(null)
        private set
    var cargando by mutableStateOf(false)
        private set
    var guardando by mutableStateOf(false)
        private set
    var completado by mutableStateOf(false)
        private set

    private var consulta: Job? = null
    private var opciones: Job? = null

    // Abre y actualiza el estado visible con el resultado o el error.
    fun abrir(token: String, id: String?) {
        if (guardando) return
        grupoId = id
        detalle = null
        cargar(token)
    }

    // Carga los datos del dominio y publica el resultado o el error de consulta en el estado de pantalla.
    fun cargar(token: String) {
        consulta?.cancel()
        errorLista = null
        cargando = true
        val id = grupoId
        consulta = viewModelScope.launch {
            try {
                if (id == null) {
                    val respuesta = repositorio.listar(token)
                    ensureActive()
                    grupos = respuesta
                } else {
                    val respuesta = repositorio.consultar(token, id)
                    ensureActive()
                    detalle = respuesta
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorLista = errorGrupo(e)
            } finally {
                if (currentCoroutineContext().isActive) cargando = false
            }
        }
    }

    // Carga opciones y actualiza el estado visible con el resultado o el error.
    fun cargarOpciones(token: String, esIngreso: Boolean, moneda: String?) {
        opciones?.cancel()
        cuentas = null
        categorias = null
        errorOpciones = null
        opciones = viewModelScope.launch {
            try {
                val lista = repositorio.cuentas(token)
                val categoriasDisponibles = repositorio.categorias(token, if (esIngreso) "INCOME" else "EXPENSE")
                ensureActive()
                cuentas = lista.filter { moneda == null || it.currency == moneda }
                categorias = categoriasDisponibles
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorOpciones = errorGrupo(e)
            }
        }
    }

    // Limpia error y actualiza el estado visible con el resultado o el error.
    fun limpiarError() {
        errorOperacion = null
    }

    // Consume completado y actualiza el estado visible con el resultado o el error.
    fun consumirCompletado() {
        completado = false
    }

    // "HU 27 aquí empieza"
    // Crea y actualiza el estado visible con el resultado o el error.
    fun crear(token: String, nombre: String, solicitud: String) {
        if (nombre.trim().isEmpty() || nombre.trim().codePointCount(0, nombre.trim().length) > 120) {
            errorOperacion = R.string.group_invalid_name
            return
        }
        escribir(token) {
            val grupo = repositorio.crear(token, CrearGrupoRequest(nombre.trim(), solicitud))
            grupoId = grupo.id
            detalle = null
        }
    }

    // "HU 28 aquí empieza"
    // Invita y actualiza el estado visible con el resultado o el error.
    fun invitar(token: String, correo: String) {
        val id = grupoId ?: return
        if (!Patterns.EMAIL_ADDRESS.matcher(correo.trim()).matches()) {
            errorOperacion = R.string.group_invalid_email
            return
        }
        escribir(token) { repositorio.invitar(token, id, correo.trim()) }
    }

    // Responde y actualiza el estado visible con el resultado o el error.
    fun responder(token: String, id: String, aceptar: Boolean) {
        escribir(token) {
            repositorio.responder(token, id, aceptar)
            if (aceptar) grupoId = id
        }
    }

    // "HU 29 aquí empieza"
    // Guarda gasto y actualiza el estado visible con el resultado o el error.
    fun guardarGasto(
        token: String,
        cuenta: String,
        categoria: String,
        descripcion: String,
        texto: String,
        participantes: Map<String, String>,
        manual: Boolean,
        solicitud: String
    ) {
        val grupo = grupoId ?: return
        val importe = normalizarImporteMovimiento(texto)
        if (!validarMovimiento(cuenta, categoria, importe)) return
        if (descripcion.isBlank() || descripcion.trim().codePointCount(0, descripcion.trim().length) > 250) {
            errorOperacion = R.string.group_invalid_description
            return
        }
        if (participantes.isEmpty()) {
            errorOperacion = R.string.group_participants_invalid
            return
        }
        val cuotas = if (manual) {
            val importes = participantes.values.map { normalizarImporteMovimiento(it).toBigDecimalOrNull() }
            if (importes.any { it == null || it.signum() < 0 || it.scale() !in 0..2 } ||
                importes.filterNotNull().fold(BigDecimal.ZERO, BigDecimal::add).compareTo(importe.toBigDecimal()) != 0
            ) {
                errorOperacion = R.string.group_invalid_shares
                return
            }
            participantes.keys.zip(importes.filterNotNull()).map { (id, cuota) ->
                CuotaGrupoRequest(id, cuota.toPlainString())
            }
        } else {
            participantes.keys.map { CuotaGrupoRequest(it) }
        }
        escribir(token) {
            repositorio.gasto(
                token, grupo,
                GastoGrupoRequest(cuenta, categoria, descripcion.trim(), importe, if (manual) "MANUAL" else "EQUAL", cuotas, solicitud)
            )
        }
    }

    // "HU 31 aquí empieza"
    // Liquida y actualiza el estado visible con el resultado o el error.
    fun liquidar(token: String, deuda: DeudaGrupo, cuenta: String, categoria: String, texto: String, solicitud: String) {
        val grupo = grupoId ?: return
        val importe = normalizarImporteMovimiento(texto)
        if (!validarMovimiento(cuenta, categoria, importe)) return
        if (importe.toBigDecimal() > deuda.importe) {
            errorOperacion = R.string.group_payment_exceeds
            return
        }
        escribir(token) {
            repositorio.liquidar(
                token, grupo, LiquidarGrupoRequest(deuda.acreedor_id, cuenta, categoria, deuda.moneda, importe, solicitud)
            )
        }
    }

    // Recibe y actualiza el estado visible con el resultado o el error.
    fun recibir(token: String, recepcion: RecepcionGrupo, cuenta: String, categoria: String) {
        val grupo = grupoId ?: return
        if (!validarMovimiento(cuenta, categoria, recepcion.importe.toPlainString())) return
        escribir(token) { repositorio.recibir(token, grupo, recepcion.id, RecibirGrupoRequest(cuenta, categoria)) }
    }

    // Valida movimiento y actualiza el estado visible con el resultado o el error.
    private fun validarMovimiento(cuenta: String, categoria: String, importe: String): Boolean {
        errorOperacion = when {
            cuenta.isBlank() -> R.string.ui_seleccionar_cuenta
            categoria.isBlank() -> R.string.ui_seleccionar_categoria
            errorImporteMovimiento(importe) != null -> R.string.group_invalid_amount
            else -> null
        }
        return errorOperacion == null
    }

    // Escribe y actualiza el estado visible con el resultado o el error.
    private fun escribir(token: String, operacion: suspend () -> Unit) {
        if (guardando) return
        guardando = true
        errorOperacion = null
        viewModelScope.launch {
            try {
                operacion()
                ensureActive()
                completado = true
                cargar(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorOperacion = errorGrupo(e)
            } finally {
                guardando = false
            }
        }
    }

    // Devuelve el error de grupo y actualiza el estado visible con el resultado o el error.
    private fun errorGrupo(e: Exception): Int {
        if (e is IOException) return R.string.group_connection
        if (e !is HttpException) return R.string.group_unavailable
        if (e.code() == 401) return R.string.group_session_expired
        val codigo = runCatching {
            e.response()?.errorBody()?.use {
                JsonParser.parseString(it.string()).asJsonObject.getAsJsonObject("detail").get("code").asString
            }
        }.getOrNull()
        return when (codigo) {
            "GRUPO_NO_DISPONIBLE", "GRUPO_ARCHIVADO" -> R.string.group_not_found
            "SOLO_PROPIETARIO" -> R.string.group_owner_only
            "PARTICIPANTE_NO_DISPONIBLE" -> R.string.group_member_not_found
            "PARTICIPANTE_REPETIDO" -> R.string.group_duplicate_member
            "INVITACION_NO_DISPONIBLE" -> R.string.group_invitation_not_found
            "PARTICIPANTES_INVALIDOS" -> R.string.group_participants_invalid
            "REFERENCIA_GRUPO_USADA" -> R.string.group_request_conflict
            "CUENTA_NO_DISPONIBLE" -> R.string.group_account_not_found
            "MONEDAS_DISTINTAS" -> R.string.group_currency_mismatch
            "FECHA_GRUPO_INVALIDA" -> R.string.group_date_invalid
            "CATEGORIA_GRUPO_INVALIDA" -> R.string.group_category_invalid
            "SALDO_INSUFICIENTE" -> R.string.group_insufficient
            "LIQUIDACION_EXCEDE_DEUDA" -> R.string.group_payment_exceeds
            "RECEPCION_NO_DISPONIBLE" -> R.string.group_receipt_not_found
            else -> if (e.code() == 422) R.string.group_invalid_data else R.string.group_unavailable
        }
    }
}

