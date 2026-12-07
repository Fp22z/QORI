package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CrearPresupuestoRequest
import com.qori.app.data.model.PresupuestoResponse
import com.qori.app.repository.PresupuestosRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal class PresupuestosViewModel(
    private val repositorio: PresupuestosRepository,
    alcance: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(alcance) {
    var presupuestos by mutableStateOf<List<PresupuestoResponse>?>(null)
        private set
    var categorias by mutableStateOf<List<CategoryResponse>?>(null)
        private set
    var cuentas by mutableStateOf<List<AccountResponse>?>(null)
        private set
    var errorCuentas by mutableStateOf<String?>(null)
        private set
    var errorLista by mutableStateOf<String?>(null)
        private set
    var errorFormulario by mutableStateOf<String?>(null)
        private set
    var guardando by mutableStateOf(false)
        private set
    var guardado by mutableStateOf(false)
        private set

    private var consulta: Job? = null
    private var consultaCategorias: Job? = null
    private var consultaCuentas: Job? = null

    fun cargar(token: String) {
        consulta?.cancel()
        presupuestos = null
        errorLista = null
        consulta = viewModelScope.launch {
            try {
                val lista = repositorio.consultar(token)
                lista.forEach(::validarPresupuesto)
                ensureActive()
                presupuestos = lista
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorLista = mensaje(e, "No se pudieron consultar los presupuestos.")
            }
        }
    }

    fun cargarCategorias(token: String) {
        consultaCategorias?.cancel()
        categorias = null
        errorFormulario = null
        consultaCategorias = viewModelScope.launch {
            try {
                val opciones = repositorio.categoriasGasto(token)
                ensureActive()
                categorias = opciones
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorFormulario = mensaje(e, "No se pudieron consultar las categorías.")
            }
        }
    }

    fun cargarCuentas(token: String) {
        consultaCuentas?.cancel()
        cuentas = null
        errorCuentas = null
        consultaCuentas = viewModelScope.launch {
            try {
                val opciones = repositorio.cuentasActivas(token)
                ensureActive()
                cuentas = opciones
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorCuentas = mensaje(e, "No se pudieron consultar las cuentas activas.")
            }
        }
    }

    fun guardar(
        token: String,
        categoriaId: String?,
        mesTexto: String,
        moneda: String,
        importe: String,
        cuentaId: String? = null
    ) {
        if (guardando || guardado) return

        val periodo = mesTexto.trim()
        val mes = if (periodo.matches(Regex("[0-9]{4}-[0-9]{2}"))) {
            runCatching { YearMonth.parse(periodo) }.getOrNull()
        } else null
        val cuenta = cuentas?.firstOrNull { it.id == cuentaId }
        val limite = importePresupuesto(importe)
        errorFormulario = when {
            categoriaId == null || categorias?.any { it.id == categoriaId } != true ->
                "Selecciona una categoría de gasto activa."
            mes == null || mes.year !in 1..9999 -> "Ingresa un mes válido en formato AAAA-MM."
            moneda !in listOf("PEN", "USD") -> "Selecciona PEN o USD."
            cuentaId != null && cuenta == null -> "Selecciona una cuenta activa."
            cuenta != null && cuenta.currency != moneda -> "La moneda debe coincidir con la de la cuenta."
            limite == null -> "Ingresa un límite positivo con hasta dos decimales."
            else -> null
        }
        if (errorFormulario != null || categoriaId == null || mes == null || limite == null) return

        val solicitud = CrearPresupuestoRequest(categoriaId, mes.atDay(1).toString(), moneda, limite.toPlainString(), cuentaId)
        guardando = true
        viewModelScope.launch {
            try {
                val creado = repositorio.crear(token, solicitud)
                validarPresupuesto(creado)
                require(creado.categoriaId == categoriaId && creado.inicioMes == solicitud.inicioMes &&
                    creado.moneda == moneda && creado.cuentaId == cuentaId &&
                    creado.limite.compareTo(limite) == 0)
                ensureActive()
                guardado = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorFormulario = mensaje(e, "No se pudo confirmar el guardado. Consulta el listado o reintenta.")
            } finally {
                if (isActive) guardando = false
            }
        }
    }

    fun consumirGuardado() {
        guardado = false
    }

    private fun validarPresupuesto(presupuesto: PresupuestoResponse) {
        UUID.fromString(presupuesto.id)
        presupuesto.cuentaId?.let(UUID::fromString)
        require(LocalDate.parse(presupuesto.inicioMes).dayOfMonth == 1)
        require(presupuesto.moneda == "PEN" || presupuesto.moneda == "USD")
        require(presupuesto.limite.signum() > 0)
        require(presupuesto.estado == "ACTIVE" || presupuesto.estado == "INACTIVE")
    }

    private fun mensaje(fallo: Exception, defecto: String): String = when (fallo) {
        is HttpException -> when (fallo.code()) {
            401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
            403 -> "Necesitas un perfil para guardar presupuestos."
            409 -> "Ya existe un presupuesto para ese ámbito, categoría, mes y moneda."
            422 -> "Revisa la categoría, la cuenta, la moneda, el mes y el importe."
            else -> defecto
        }
        is IOException -> "No se pudo conectar con el servidor. Intenta nuevamente."
        else -> defecto
    }
}

private val localePresupuesto = Locale.forLanguageTag("es-PE")
private val formatoMesPresupuesto = DateTimeFormatter.ofPattern("MMMM 'de' uuuu", localePresupuesto)
private val formatoImportePresupuesto = Regex("[0-9]{1,17}([.][0-9]{1,2})?")

internal fun nombreMesPresupuesto(mes: YearMonth): String = mes.format(formatoMesPresupuesto)

internal fun desplazarMesPresupuesto(mes: YearMonth, pasos: Long): YearMonth {
    val destino = mes.plusMonths(pasos)
    return if (destino.year in 1..9999) destino else mes
}

private fun importePresupuesto(importe: String) =
    importe.trim().replace(',', '.').takeIf(formatoImportePresupuesto::matches)
        ?.toBigDecimal()?.takeIf { it.signum() > 0 }

internal fun resumenPresupuesto(
    importe: String,
    moneda: String?,
    categoria: String?,
    mes: YearMonth,
    porCuenta: Boolean,
    cuenta: String?
): String {
    val limite = importePresupuesto(importe)
    if (categoria == null || moneda == null || limite == null || (porCuenta && cuenta == null)) {
        return "Completa el formulario para ver el límite y dónde se aplicará."
    }
    val simbolo = if (moneda == "PEN") "S/" else "US\$"
    val destino = if (porCuenta) cuenta else "todas las cuentas de esa moneda"
    return "Límite de $simbolo ${limite.setScale(2, RoundingMode.UNNECESSARY).toPlainString()} " +
        "para $categoria en ${nombreMesPresupuesto(mes)}, aplicado a $destino."
}
