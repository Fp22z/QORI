package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CrearPresupuestoRequest
import com.qori.app.data.model.EditarPresupuestoRequest
import com.qori.app.data.model.EjecucionPresupuestoResponse
import com.qori.app.data.remote.mensajeErrorRed
import com.qori.app.data.remote.MENSAJE_SIN_CONEXION
import com.qori.app.data.model.PresupuestoResponse
import com.qori.app.repository.PresupuestosRepository
import com.qori.app.repository.mensajeLimitePresupuestario
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.math.BigDecimal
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
    val presupuestosActivos get() = presupuestos?.filter { it.estado == "ACTIVE" }
    val presupuestosArchivados get() = presupuestos?.filter { it.estado == "INACTIVE" }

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

    var desactivado by mutableStateOf(false)
        private set
    var errorDesactivacion by mutableStateOf<String?>(null)
        private set

    var restaurado by mutableStateOf(false)
        private set
    var errorRestauracion by mutableStateOf<String?>(null)
        private set

    var ejecucion by mutableStateOf<EjecucionPresupuestoResponse?>(null)
        private set
    var errorEjecucion by mutableStateOf<String?>(null)
        private set
    private var consultaEjecucion: Job? = null

    private var consulta: Job? = null
    private var consultaCategorias: Job? = null
    private var consultaCuentas: Job? = null

    // Inicia la carga de presupuestos solo si aún no hay datos ni una consulta activa.
    fun cargarSiHaceFalta(token: String) {
        if (presupuestos == null && consulta?.isActive != true) cargar(token)
    }

    // Carga los datos del dominio y publica el resultado o el error de consulta en el estado de pantalla.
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

    // "HU 23 aquí empieza"
    // Consulta el resumen de ejecución del presupuesto y publica sus datos o el error correspondiente.
    fun cargarEjecucion(token: String, presupuesto: PresupuestoResponse) {
        cerrarEjecucion()
        consultaEjecucion = viewModelScope.launch {
            try {
                val resumen = repositorio.consultarEjecucion(token, presupuesto.id)
                require(resumen.moneda == presupuesto.moneda)
                require(resumen.limite.signum() >= 0 && resumen.ejecutado.signum() >= 0)
                require(resumen.restante.compareTo(resumen.limite - resumen.ejecutado) == 0)
                require(resumen.porcentaje.signum() >= 0)
                ensureActive()
                ejecucion = resumen
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val aviso = "No se pudo consultar la ejecución del presupuesto."
                errorEjecucion = when (e) {
                    is HttpException -> if (e.code() == 404) "El presupuesto ya no está disponible."
                    else mensajeErrorRed(e.code(), aviso)
                    is IOException -> MENSAJE_SIN_CONEXION
                    else -> aviso
                }
            }
        }
    }

    // Cierra ejecucion y actualiza el estado visible con el resultado o el error.
    fun cerrarEjecucion() {
        consultaEjecucion?.cancel()
        consultaEjecucion = null
        ejecucion = null
        errorEjecucion = null
    }

    // Carga categorías y actualiza el estado visible con el resultado o el error.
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

    // Carga cuentas y actualiza el estado visible con el resultado o el error.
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

    // Guarda y actualiza el estado visible con el resultado o el error.
    fun guardar(
        token: String,
        categoriaId: String?,
        mesTexto: String,
        moneda: String,
        importe: String,
        cuentaId: String? = null,
        general: Boolean = false
    ) {
        if (guardando || guardado) return

        val periodo = mesTexto.trim()
        val mes = if (periodo.matches(Regex("[0-9]{4}-[0-9]{2}"))) {
            runCatching { YearMonth.parse(periodo) }.getOrNull()
        } else null
        val cuenta = cuentas?.firstOrNull { it.id == cuentaId }
        val limite = importePresupuesto(importe)
        errorFormulario = when {
            !general && categorias?.any { it.id == categoriaId } != true ->
                "Selecciona una categoría de gasto activa."
            mes == null || mes.year !in 1..9999 -> "Ingresa un mes válido en formato AAAA-MM."
            moneda !in listOf("PEN", "USD") -> "Selecciona PEN o USD."
            cuentaId != null && cuenta == null -> "Selecciona una cuenta activa."
            cuenta != null && cuenta.currency != moneda -> "La moneda debe coincidir con la de la cuenta."
            limite == null -> "Ingresa un límite positivo con hasta dos decimales."
            else -> null
        }
        if (errorFormulario != null || mes == null || limite == null) return

        val solicitud = CrearPresupuestoRequest(
            categoriaId, mes.atDay(1).toString(), moneda, limite.toPlainString(), cuentaId, true.takeIf { general }
        )
        guardando = true
        viewModelScope.launch {
            try {
                errorFormulario = revisarLimite(token, categoriaId, solicitud.inicioMes, moneda, cuentaId != null, limite)
                if (errorFormulario != null) return@launch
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

    // Edita y actualiza el estado visible con el resultado o el error.
    fun editar(token: String, presupuesto: PresupuestoResponse, importe: String) {
        if (guardando || guardado || presupuesto.estado != "ACTIVE") return
        val limite = importePresupuesto(importe)
        errorFormulario = null
        if (limite == null) {
            errorFormulario = "Ingresa un límite positivo con hasta dos decimales."
            return
        }

        guardando = true
        val solicitud = EditarPresupuestoRequest(limite.toPlainString(), presupuesto.limite.toPlainString())
        viewModelScope.launch {
            try {
                errorFormulario = revisarLimite(
                    token, presupuesto.categoriaId, presupuesto.inicioMes, presupuesto.moneda,
                    presupuesto.cuentaId != null, limite, presupuesto.id
                )
                if (errorFormulario != null) return@launch
                repositorio.editar(token, presupuesto.id, solicitud)
                ensureActive()
                guardado = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val http = e as? HttpException
                errorFormulario = when (http?.code()) {
                    404, 409 -> "El presupuesto cambió o ya no está activo. Vuelve al listado para consultarlo."
                    422 -> mensajeLimitePresupuestario(http) ?: "Revisa el importe máximo."
                    else -> mensaje(e, "No se pudo actualizar el presupuesto. Intenta nuevamente.")
                }
            } finally {
                if (isActive) guardando = false
            }
        }
    }

    // Desactiva y actualiza el estado visible con el resultado o el error.
    fun desactivar(token: String, presupuesto: PresupuestoResponse) {
        if (guardando || desactivado || presupuesto.estado != "ACTIVE") return
        guardando = true
        errorDesactivacion = null
        viewModelScope.launch {
            try {
                repositorio.desactivar(token, presupuesto.id)
                ensureActive()
                desactivado = true
                cargar(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorDesactivacion = if ((e as? HttpException)?.code() == 404) {
                    "El presupuesto ya no está disponible."
                } else mensaje(e, "No se pudo desactivar el presupuesto. Intenta nuevamente.")
            } finally {
                if (isActive) guardando = false
            }
        }
    }

    // Restaura y actualiza el estado visible con el resultado o el error.
    fun restaurar(token: String, presupuesto: PresupuestoResponse) {
        if (guardando || restaurado || presupuesto.estado != "INACTIVE") return
        guardando = true
        errorRestauracion = null
        viewModelScope.launch {
            try {
                repositorio.restaurar(token, presupuesto.id)
                ensureActive()
                restaurado = true
                cargar(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val http = e as? HttpException
                errorRestauracion = when (http?.code()) {
                    404 -> "El presupuesto ya no está disponible."
                    409 -> "Ya existe otro presupuesto activo para ese ámbito, categoría, mes y moneda."
                    422 -> mensajeLimitePresupuestario(http) ?: "Revisa los límites antes de restaurar el presupuesto."
                    else -> mensaje(e, "No se pudo restaurar el presupuesto. Intenta nuevamente.")
                }
            } finally {
                if (isActive) guardando = false
            }
        }
    }

    // Limpia error restauracion y actualiza el estado visible con el resultado o el error.
    fun limpiarErrorRestauracion() {
        errorRestauracion = null
    }

    // Consume restaurado y actualiza el estado visible con el resultado o el error.
    fun consumirRestaurado() {
        restaurado = false
    }

    // Limpia error formulario y actualiza el estado visible con el resultado o el error.
    fun limpiarErrorFormulario() {
        errorFormulario = null
    }

    // Limpia error desactivación y actualiza el estado visible con el resultado o el error.
    fun limpiarErrorDesactivacion() {
        errorDesactivacion = null
    }

    // Consume desactivado y actualiza el estado visible con el resultado o el error.
    fun consumirDesactivado() {
        desactivado = false
    }

    // Consume guardado y actualiza el estado visible con el resultado o el error.
    fun consumirGuardado() {
        guardado = false
    }

    // Revisa limite y actualiza el estado visible con el resultado o el error.
    private suspend fun revisarLimite(
        token: String,
        categoriaId: String?,
        inicioMes: String,
        moneda: String,
        porCuenta: Boolean,
        importe: BigDecimal,
        presupuestoId: String? = null
    ): String? {
        if (categoriaId == null) return null

        // Conflicto y actualiza el estado visible con el resultado o el error.
        fun conflicto(lista: List<PresupuestoResponse>): String? {
            val activos = lista.filter {
                it.estado == "ACTIVE" && it.id != presupuestoId && it.categoriaId == categoriaId &&
                    it.inicioMes == inicioMes && it.moneda == moneda
            }
            val especificos = activos.filter { it.cuentaId != null }
            val general = if (porCuenta) {
                activos.firstOrNull { it.cuentaId == null }?.limite ?: return null
            } else importe
            val sumaActual = especificos.sumOf { it.limite }
            val suma = if (porCuenta) sumaActual + importe else sumaActual
            if (suma <= general) return null

            val simbolo = if (moneda == "PEN") "S/" else "US\$"
            val total = "$simbolo ${suma.setScale(2, RoundingMode.UNNECESSARY).toPlainString()}"
            val maximo = "$simbolo ${general.setScale(2, RoundingMode.UNNECESSARY).toPlainString()}"
            val categoria = activos.firstOrNull { it.categoria != null }?.categoria ?: "la categoría"
            val mensaje = "En $categoria, los límites por cuenta sumarían $total y el límite general sería de $maximo."
            return if (porCuenta) {
                "$mensaje Reduce el límite de esta cuenta o aumenta el presupuesto general."
            } else {
                "$mensaje Ajusta primero los presupuestos por cuenta o indica un límite general mayor."
            }
        }

        val lista = presupuestos
        if (lista != null && conflicto(lista) == null) return null
        // Otro dispositivo podría haber resuelto un conflicto del listado.
        val actualizados = repositorio.consultar(token)
        actualizados.forEach(::validarPresupuesto)
        currentCoroutineContext().ensureActive()
        return conflicto(actualizados)
    }

    // Valida presupuesto y actualiza el estado visible con el resultado o el error.
    private fun validarPresupuesto(presupuesto: PresupuestoResponse) {
        UUID.fromString(presupuesto.id)
        presupuesto.cuentaId?.let(UUID::fromString)
        require(LocalDate.parse(presupuesto.inicioMes).dayOfMonth == 1)
        require(presupuesto.moneda == "PEN" || presupuesto.moneda == "USD")
        require(presupuesto.limite.signum() > 0)
        require(presupuesto.estado == "ACTIVE" || presupuesto.estado == "INACTIVE")
    }

    // Construye el mensaje para y actualiza el estado visible con el resultado o el error.
    private fun mensaje(fallo: Exception, defecto: String): String = when (fallo) {
        is HttpException -> when (fallo.code()) {
            401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
            403 -> "Necesitas un perfil para guardar presupuestos."
            409 -> "Ya existe un presupuesto activo para ese ámbito, categoría, mes y moneda."
            422 -> mensajeLimitePresupuestario(fallo) ?: "Revisa la categoría, la cuenta, la moneda, el mes y el importe."
            else -> defecto
        }
        is IOException -> "No se pudo conectar con el servidor. Intenta nuevamente."
        else -> defecto
    }
}

private val localePresupuesto = Locale.forLanguageTag("es-PE")
private val formatoMesPresupuesto = DateTimeFormatter.ofPattern("MMMM 'de' uuuu", localePresupuesto)
private val formatoImportePresupuesto = Regex("[0-9]{1,17}([.][0-9]{1,2})?")

// Obtiene el nombre de mes presupuesto y actualiza el estado visible con el resultado o el error.
internal fun nombreMesPresupuesto(mes: YearMonth, idioma: Locale = localePresupuesto): String =
    mes.format(if (idioma.language == "en") DateTimeFormatter.ofPattern("MMMM uuuu", idioma) else formatoMesPresupuesto)

// Desplaza mes presupuesto y actualiza el estado visible con el resultado o el error.
internal fun desplazarMesPresupuesto(mes: YearMonth, pasos: Long): YearMonth {
    val destino = mes.plusMonths(pasos)
    return if (destino.year in 1..9999) destino else mes
}

// Importe presupuesto y actualiza el estado visible con el resultado o el error.
private fun importePresupuesto(importe: String) =
    importe.trim().replace(',', '.').takeIf(formatoImportePresupuesto::matches)
        ?.toBigDecimal()?.takeIf { it.signum() > 0 }

// Resumen presupuesto y actualiza el estado visible con el resultado o el error.
internal fun resumenPresupuesto(
    importe: String,
    moneda: String?,
    categoria: String?,
    mes: YearMonth,
    porCuenta: Boolean,
    cuenta: String?,
    idioma: Locale = localePresupuesto
): String {
    val limite = importePresupuesto(importe)
    if (categoria == null || moneda == null || limite == null || (porCuenta && cuenta == null)) {
        return if (idioma.language == "en") "Fill out the form to see the limit and where it applies."
        else "Completa el formulario para ver el límite y dónde se aplicará."
    }
    val simbolo = if (moneda == "PEN") "S/" else "US\$"
    if (idioma.language == "en") {
        val destino = if (porCuenta) cuenta else "all accounts in that currency"
        return "Limit of $simbolo ${limite.setScale(2, RoundingMode.UNNECESSARY).toPlainString()} " +
            "for $categoria in ${nombreMesPresupuesto(mes, idioma)}, applied to $destino."
    }
    val destino = if (porCuenta) cuenta else "todas las cuentas de esa moneda"
    return "Límite de $simbolo ${limite.setScale(2, RoundingMode.UNNECESSARY).toPlainString()} " +
        "para $categoria en ${nombreMesPresupuesto(mes)}, aplicado a $destino."
}
