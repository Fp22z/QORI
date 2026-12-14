package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.ManagedCategory
import com.qori.app.repository.CategoriesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.Response
import java.io.IOException

class CategoriesViewModel(
    private val repository: CategoriesRepository,
    private val tienePendiente: suspend (String) -> Boolean,
    alcance: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(alcance) {
    private var cargaActual: Job? = null

    var type by mutableStateOf("INCOME")
        private set
    var categories by mutableStateOf<List<ManagedCategory>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var ocupado by mutableStateOf(false)
        private set
    var aviso by mutableStateOf<String?>(null)
        private set
    var errorOperacion by mutableStateOf<String?>(null)
        private set
    var cerrarFormulario by mutableStateOf(false)
        private set

    // Cambia tipo y actualiza el estado visible con el resultado o el error.
    fun cambiarTipo(token: String, nuevoTipo: String) {
        if (ocupado || nuevoTipo == type || nuevoTipo !in listOf("INCOME", "EXPENSE")) return
        type = nuevoTipo
        limpiarMensajes()
        cargarCategorias(token)
    }

    // Limpia mensajes y actualiza el estado visible con el resultado o el error.
    fun limpiarMensajes() {
        if (ocupado) return
        aviso = null
        errorOperacion = null
    }

    // Consume guardado y actualiza el estado visible con el resultado o el error.
    fun consumirGuardado() {
        cerrarFormulario = false
    }

    // Carga categorías y actualiza el estado visible con el resultado o el error.
    fun cargarCategorias(token: String) {
        if (ocupado) return
        cargaActual?.cancel()
        val tipoConsultado = type
        categories = null
        error = null

        cargaActual = viewModelScope.launch {
            try {
                val respuesta = repository.obtenerCategorias(token, tipoConsultado)
                ensureActive()
                val datos = respuesta.body()
                if (respuesta.isSuccessful && datos != null) {
                    categories = datos
                } else {
                    error = if (respuesta.code() == 401) "Tu sesión expiró. Vuelve a iniciar sesión."
                        else "No se pudieron cargar las categorías."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                error = if (e is IOException) "No hay conexión con el servidor."
                    else "No se pudo leer la lista de categorías."
            }
        }
    }

    // Guarda y actualiza el estado visible con el resultado o el error.
    fun guardar(token: String, nombre: String, id: String?) {
        if (ocupado || categories == null || (id != null && !puedeModificar(id))) return
        val limpio = nombre.trim()
        errorOperacion = when {
            limpio.isEmpty() -> "Ingresa el nombre de la categoría."
            limpio.codePointCount(0, limpio.length) > 100 -> "El nombre admite hasta 100 caracteres."
            else -> null
        }
        if (errorOperacion != null) return
        val tipoSeleccionado = type
        val mensaje = if (id == null) "Categoría creada." else "Categoría actualizada."
        ejecutarCambio(token, mensaje) {
            if (id == null) repository.crear(token, limpio, tipoSeleccionado)
            else repository.renombrar(token, id, limpio)
        }
    }

    // Desactiva y actualiza el estado visible con el resultado o el error.
    fun desactivar(token: String, id: String) {
        if (ocupado || !puedeModificar(id)) return
        ejecutarCambio(token, "Categoría desactivada.", categoriaParaDesactivar = id) {
            repository.desactivar(token, id)
        }
    }

    fun restaurar(token: String, id: String) {
        if (ocupado || categories?.any { it.id == id && !it.isSystem && it.status == "ARCHIVED" } != true) return
        ejecutarCambio(token, "Categoría restaurada.") { repository.restaurar(token, id) }
    }

    // Indica si puede modificar y actualiza el estado visible con el resultado o el error.
    private fun puedeModificar(id: String): Boolean =
        categories?.any { it.id == id && it.esEditable } == true

    // Ejecuta cambio y actualiza el estado visible con el resultado o el error.
    private fun ejecutarCambio(
        token: String,
        mensaje: String,
        categoriaParaDesactivar: String? = null,
        operacion: suspend () -> Response<*>
    ) {
        limpiarMensajes()
        ocupado = true
        val esArchivo = categoriaParaDesactivar != null
        viewModelScope.launch {
            var recargar = false
            try {
                if (categoriaParaDesactivar != null) {
                    val pendiente = try {
                        tienePendiente(categoriaParaDesactivar)
                    } catch (e: IOException) {
                        ensureActive()
                        errorOperacion = "No se pudieron comprobar las confirmaciones guardadas."
                        return@launch
                    }
                    ensureActive()
                    if (pendiente) {
                        errorOperacion = "Verifica la confirmación pendiente antes de desactivar la categoría."
                        return@launch
                    }
                }

                val respuesta = operacion()
                ensureActive()
                if (respuesta.isSuccessful && (respuesta.body() != null || (esArchivo && respuesta.code() == 204))) {
                    aviso = mensaje
                    cerrarFormulario = !esArchivo
                    recargar = true
                } else {
                    errorOperacion = when (respuesta.code()) {
                        401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
                        403 -> "Necesitas un perfil para crear categorías."
                        404 -> "La categoría propia activa ya no está disponible."
                        409 -> if (esArchivo) "Resuelve los movimientos pendientes antes de desactivar la categoría."
                            else "Ya tienes una categoría activa con ese nombre y tipo."
                        422 -> "Revisa los datos de la categoría."
                        else -> "No se pudo completar la operación. Actualiza la lista e inténtalo nuevamente."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorOperacion = if (e is IOException) "No se pudo confirmar la operación. Actualiza la lista e inténtalo nuevamente."
                    else "No se pudo completar la operación."
            } finally {
                if (isActive) {
                    ocupado = false
                    if (recargar) cargarCategorias(token)
                }
            }
        }
    }
}
