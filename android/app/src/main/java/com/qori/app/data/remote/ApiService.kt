package com.qori.app.data.remote

import com.qori.app.data.model.AvisoPresupuesto
import com.qori.app.data.model.FilaReporte
import com.qori.app.data.model.ProgramacionRequest
import com.qori.app.data.model.RegistroAgenda
import com.qori.app.data.model.RevisarOcurrenciaRequest
import com.qori.app.data.model.AccountBalance
import com.qori.app.data.model.AccountEditResponse
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.BalancesResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CreateCategoryRequest
import com.qori.app.data.model.ConfirmacionResponse
import com.qori.app.data.model.CorrectMovementRequest
import com.qori.app.data.model.CreateAccountRequest
import com.qori.app.data.model.CreateAccountResponse
import com.qori.app.data.model.CreateExpenseRequest
import com.qori.app.data.model.CreateIncomeRequest
import com.qori.app.data.model.CrearMetaRequest
import com.qori.app.data.model.EditarMetaRequest
import com.qori.app.data.model.CrearGrupoRequest
import com.qori.app.data.model.DetalleGrupo
import com.qori.app.data.model.GastoGrupoRequest
import com.qori.app.data.model.GrupoResumen
import com.qori.app.data.model.IdGrupo
import com.qori.app.data.model.InvitarGrupoRequest
import com.qori.app.data.model.LiquidarGrupoRequest
import com.qori.app.data.model.RecibirGrupoRequest
import com.qori.app.data.model.ResponderGrupoRequest
import com.qori.app.data.model.MetaResponse
import com.qori.app.data.model.ReservaMetaResponse
import com.qori.app.data.model.ReservarMetaRequest
import com.qori.app.data.model.ExpenseResponse
import com.qori.app.data.model.HistorialResponse
import com.qori.app.data.model.IncomeResponse
import com.qori.app.data.model.LoginRequest
import com.qori.app.data.model.LoginResponse
import com.qori.app.data.model.ManagedCategory
import com.qori.app.data.model.MovementCorrectionResponse
import com.qori.app.data.model.RenameCategoryRequest
import com.qori.app.data.model.ProfileResponse
import com.qori.app.data.model.RecoveryRequest
import com.qori.app.data.model.RecoveryResponse
import com.qori.app.data.model.RegistroRequest
import com.qori.app.data.model.RegistroResponse
import com.qori.app.data.model.ResetPasswordRequest
import com.qori.app.data.model.UpdateAccountRequest
import com.qori.app.data.model.UpdateProfileRequest
import com.qori.app.data.model.UsuarioResponse
import com.qori.app.data.model.TransferConfirmation
import com.qori.app.data.model.TransferRequest
import com.qori.app.data.model.IndicadoresResponse
import com.qori.app.data.model.CrearPresupuestoRequest
import com.qori.app.data.model.EditarPresupuestoRequest
import com.qori.app.data.model.EjecucionPresupuestoResponse
import com.qori.app.data.model.PresupuestoResponse
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.Response
import retrofit2.http.Header
import retrofit2.http.Path

interface ApiService {

    // Define la llamada HTTP para alertas y expone la respuesta tipada del servicio.
    @GET("alertas")
    suspend fun listarAlertas(@Header("Authorization") token: String): Response<List<AvisoPresupuesto>>

    // Define la llamada HTTP para alertas/lectura y expone la respuesta tipada del servicio.
    @PATCH("alertas/{id}/lectura")
    suspend fun leerAlerta(@Header("Authorization") token: String, @Path("id") id: String): Response<Unit>

    // Define la llamada HTTP para reportes y expone la respuesta tipada del servicio.
    @GET("reportes/{tipo}")
    suspend fun consultarReporte(
        @Header("Authorization") token: String,
        @Path("tipo") tipo: String,
        @Query("desde") desde: String,
        @Query("hasta") hasta: String,
        @Query("moneda") moneda: String,
        @Query("grupo") grupo: String?
    ): Response<List<FilaReporte>>

    // Define la llamada HTTP para agenda/calendario y expone la respuesta tipada del servicio.
    @GET("agenda/calendario")
    suspend fun consultarAgenda(
        @Header("Authorization") token: String,
        @Query("desde") desde: String,
        @Query("hasta") hasta: String
    ): Response<List<RegistroAgenda>>

    // Define la llamada HTTP para agenda/programaciones y expone la respuesta tipada del servicio.
    @POST("agenda/programaciones")
    suspend fun programarMovimiento(
        @Header("Authorization") token: String,
        @Body formulario: ProgramacionRequest
    ): Response<Unit>

    // Define la llamada HTTP para agenda/ocurrencias y expone la respuesta tipada del servicio.
    @PATCH("agenda/ocurrencias/{id}")
    suspend fun revisarOcurrencia(
        @Header("Authorization") token: String,
        @Path("id") id: String,
        @Body formulario: RevisarOcurrenciaRequest
    ): Response<Unit>

    // Define la llamada HTTP para cuentas y expone la respuesta tipada del servicio.
    @GET("cuentas")
    suspend fun listAccounts(@Header("Authorization") token: String): Response<List<AccountResponse>>

    // Define la llamada HTTP para cuentas y expone la respuesta tipada del servicio.
    @GET("cuentas/{account_id}")
    suspend fun getAccountForEdit(
        @Header("Authorization") token: String,
        @Path("account_id") accountId: String
    ): Response<AccountEditResponse>

    // Define la llamada HTTP para cuentas y expone la respuesta tipada del servicio.
    @PATCH("cuentas/{account_id}")
    suspend fun updateAccount(
        @Header("Authorization") token: String,
        @Path("account_id") accountId: String,
        @Body account: UpdateAccountRequest
    ): Response<AccountEditResponse>

    // Define la llamada HTTP para cuentas/desactivar y expone la respuesta tipada del servicio.
    @PATCH("cuentas/{account_id}/desactivar")
    suspend fun archiveAccount(
        @Header("Authorization") token: String,
        @Path("account_id") accountId: String
    ): Response<Unit>

    // Define la llamada HTTP para categorias y expone la respuesta tipada del servicio.
    @GET("categorias")
    suspend fun listCategories(
        @Header("Authorization") token: String,
        @Query("tipo") type: String
    ): Response<List<CategoryResponse>>

    // Define la llamada HTTP para categorias/administracion y expone la respuesta tipada del servicio.
    @GET("categorias/administracion")
    suspend fun listManagedCategories(
        @Header("Authorization") token: String,
        @Query("tipo") tipo: String
    ): Response<List<ManagedCategory>>

    // Define la llamada HTTP para categorias y expone la respuesta tipada del servicio.
    @POST("categorias")
    suspend fun createCategory(
        @Header("Authorization") token: String,
        @Body category: CreateCategoryRequest
    ): Response<ManagedCategory>

    // Define la llamada HTTP para categorias y expone la respuesta tipada del servicio.
    @PATCH("categorias/{category_id}")
    suspend fun renameCategory(
        @Header("Authorization") token: String,
        @Path("category_id") categoryId: String,
        @Body category: RenameCategoryRequest
    ): Response<ManagedCategory>

    // Define la llamada HTTP para categorias/desactivar y expone la respuesta tipada del servicio.
    @PATCH("categorias/{category_id}/restaurar")
    suspend fun restoreCategory(
        @Header("Authorization") token: String, @Path("category_id") id: String
    ): Response<ManagedCategory>

    @PATCH("categorias/{category_id}/desactivar")
    suspend fun archiveCategory(
        @Header("Authorization") token: String,
        @Path("category_id") categoryId: String
    ): Response<Unit>

    // Define la llamada HTTP para movimientos/ingresos y expone la respuesta tipada del servicio.
    @POST("movimientos/ingresos")
    suspend fun createIncome(
        @Header("Authorization") token: String,
        @Body income: CreateIncomeRequest
    ): Response<IncomeResponse>

    // "HU 9 aquí empieza"
    // Define la llamada HTTP para movimientos/gastos y expone la respuesta tipada del servicio.
    @POST("movimientos/gastos")
    suspend fun createExpense(
        @Header("Authorization") token: String,
        @Body expense: CreateExpenseRequest
    ): Response<ExpenseResponse>

    // Define la llamada HTTP para movimientos y expone la respuesta tipada del servicio.
    @GET("movimientos")
    suspend fun listMovements(
        @Header("Authorization") token: String,
        @Query("tipo") tipo: String?,
        @Query("cuenta_id") cuentaId: String?,
        @Query("desde") desde: String?,
        @Query("hasta") hasta: String?,
        @Query("antes_fecha") antesFecha: String?,
        @Query("antes_id") antesId: String?,
        @Query("incluir_cuentas") incluirCuentas: Boolean,
        @Query("categoria_id") categoriaId: String? = null,
        @Query("incluir_categorias") incluirCategorias: Boolean? = null
    ): Response<HistorialResponse>

    // Define la llamada HTTP para movimientos/transferencias y expone la respuesta tipada del servicio.
    @POST("movimientos/transferencias")
    suspend fun createTransfer(
        @Header("Authorization") token: String,
        @Body transferencia: TransferRequest
    ): Response<IncomeResponse>

    // Define la llamada HTTP para movimientos/transferencias/confirmaciones y expone la respuesta tipada del servicio.
    @GET("movimientos/transferencias/confirmaciones/{request_id}")
    suspend fun getTransferConfirmation(
        @Header("Authorization") token: String,
        @Path("request_id") id: String
    ): Response<TransferConfirmation>

    // Define la llamada HTTP para movimientos/transferencias y expone la respuesta tipada del servicio.
    @GET("movimientos/transferencias")
    suspend fun listTransfers(
        @Header("Authorization") token: String,
        @Query("cuenta_id") cuenta: String?,
        @Query("desde") desde: String?,
        @Query("hasta") hasta: String?,
        @Query("antes_fecha") antesFecha: String?,
        @Query("antes_id") antesId: String?,
        @Query("incluir_cuentas") incluirCuentas: Boolean
    ): Response<HistorialResponse>

    // Define la llamada HTTP para movimientos/confirmaciones y expone la respuesta tipada del servicio.
    @GET("movimientos/confirmaciones/{request_id}")
    suspend fun getConfirmation(
        @Header("Authorization") token: String,
        @Path("request_id") requestId: String
    ): Response<ConfirmacionResponse>

    // HU10 - Consultar saldos
    // Define la llamada HTTP para movimientos/correccion y expone la respuesta tipada del servicio.
    @GET("movimientos/{movement_id}/correccion")
    suspend fun getMovementForCorrection(
        @Header("Authorization") token: String,
        @Path("movement_id") id: String
    ): Response<MovementCorrectionResponse>

    // Define la llamada HTTP para movimientos/correccion y expone la respuesta tipada del servicio.
    @PATCH("movimientos/{movement_id}/correccion")
    suspend fun correctMovement(
        @Header("Authorization") token: String,
        @Path("movement_id") id: String,
        @Body correction: CorrectMovementRequest
    ): Response<IncomeResponse>

    // Define la llamada HTTP para movimientos/anular y expone la respuesta tipada del servicio.
    @PATCH("movimientos/{movement_id}/anular")
    suspend fun cancelMovement(
        @Header("Authorization") token: String,
        @Path("movement_id") id: String
    ): Response<Unit>

    // Define la llamada HTTP para grupos y expone la respuesta tipada del servicio.
    @GET("grupos")
    suspend fun listarGrupos(@Header("Authorization") token: String): Response<List<GrupoResumen>>

    // Define la llamada HTTP para grupos y expone la respuesta tipada del servicio.
    @GET("grupos/{grupo}")
    suspend fun detalleGrupo(@Header("Authorization") token: String, @Path("grupo") grupo: String): Response<DetalleGrupo>

    // Define la llamada HTTP para grupos y expone la respuesta tipada del servicio.
    @POST("grupos")
    suspend fun crearGrupo(@Header("Authorization") token: String, @Body datos: CrearGrupoRequest): Response<IdGrupo>

    // Define la llamada HTTP para grupos/invitaciones y expone la respuesta tipada del servicio.
    @POST("grupos/{grupo}/invitaciones")
    suspend fun invitarGrupo(
        @Header("Authorization") token: String, @Path("grupo") grupo: String, @Body datos: InvitarGrupoRequest
    ): Response<IdGrupo>

    // Define la llamada HTTP para grupos/invitaciones/respuesta y expone la respuesta tipada del servicio.
    @POST("grupos/{grupo}/invitaciones/respuesta")
    suspend fun responderGrupo(
        @Header("Authorization") token: String, @Path("grupo") grupo: String, @Body datos: ResponderGrupoRequest
    ): Response<IdGrupo>

    // Define la llamada HTTP para grupos/gastos y expone la respuesta tipada del servicio.
    @POST("grupos/{grupo}/gastos")
    suspend fun registrarGastoGrupo(
        @Header("Authorization") token: String, @Path("grupo") grupo: String, @Body datos: GastoGrupoRequest
    ): Response<IdGrupo>

    // Define la llamada HTTP para grupos/liquidaciones y expone la respuesta tipada del servicio.
    @POST("grupos/{grupo}/liquidaciones")
    suspend fun liquidarGrupo(
        @Header("Authorization") token: String, @Path("grupo") grupo: String, @Body datos: LiquidarGrupoRequest
    ): Response<IdGrupo>

    // Define la llamada HTTP para grupos/liquidaciones/recepcion y expone la respuesta tipada del servicio.
    @POST("grupos/{grupo}/liquidaciones/{liquidacion}/recepcion")
    suspend fun recibirGrupo(
        @Header("Authorization") token: String, @Path("grupo") grupo: String,
        @Path("liquidacion") liquidacion: String, @Body datos: RecibirGrupoRequest
    ): Response<IdGrupo>

    // Define la llamada HTTP para metas y expone la respuesta tipada del servicio.
    @GET("metas")
    suspend fun listGoals(@Header("Authorization") token: String): Response<List<MetaResponse>>

    // Define la llamada HTTP para metas y expone la respuesta tipada del servicio.
    @POST("metas")
    suspend fun createGoal(
        @Header("Authorization") token: String,
        @Body datos: CrearMetaRequest
    ): Response<MetaResponse>

    // Define la llamada HTTP para metas/reservas y expone la respuesta tipada del servicio.
    @POST("metas/{meta_id}/reservas")
    suspend fun reserveForGoal(
        @Header("Authorization") token: String,
        @Path("meta_id") id: String,
        @Body datos: ReservarMetaRequest
    ): Response<ReservaMetaResponse>

    // Define la llamada HTTP para metas y expone la respuesta tipada del servicio.
    @PATCH("metas/{meta_id}")
    suspend fun updateGoal(
        @Header("Authorization") token: String,
        @Path("meta_id") id: String,
        @Body datos: EditarMetaRequest
    ): Response<MetaResponse>

    // Define la llamada HTTP para presupuestos y expone la respuesta tipada del servicio.
    @GET("presupuestos")
    suspend fun listBudgets(@Header("Authorization") token: String): Response<List<PresupuestoResponse>>

    // Define la llamada HTTP para presupuestos/ejecucion y expone la respuesta tipada del servicio.
    @GET("presupuestos/{budget_id}/ejecucion")
    suspend fun budgetExecution(
        @Header("Authorization") token: String,
        @Path("budget_id") id: String
    ): Response<EjecucionPresupuestoResponse>

    // Define la llamada HTTP para presupuestos y expone la respuesta tipada del servicio.
    @PATCH("presupuestos/{budget_id}")
    suspend fun editBudget(
        @Header("Authorization") token: String,
        @Path("budget_id") id: String,
        @Body presupuesto: EditarPresupuestoRequest
    ): Response<Unit>

    // Define la llamada HTTP para presupuestos/desactivar y expone la respuesta tipada del servicio.
    @PATCH("presupuestos/{budget_id}/desactivar")
    suspend fun deactivateBudget(
        @Header("Authorization") token: String,
        @Path("budget_id") id: String
    ): Response<Unit>

    // Define la llamada HTTP para presupuestos/restaurar y expone la respuesta tipada del servicio.
    @PATCH("presupuestos/{budget_id}/restaurar")
    suspend fun restoreBudget(
        @Header("Authorization") token: String,
        @Path("budget_id") id: String
    ): Response<Unit>

    // Define la llamada HTTP para presupuestos y expone la respuesta tipada del servicio.
    @POST("presupuestos")
    suspend fun createBudget(
        @Header("Authorization") token: String,
        @Body presupuesto: CrearPresupuestoRequest
    ): Response<PresupuestoResponse>

    // Define la llamada HTTP para indicadores y expone la respuesta tipada del servicio.
    @GET("indicadores")
    suspend fun listIndicators(
        @Header("Authorization") token: String,
        @Query("desde") desde: String,
        @Query("hasta") hasta: String
    ): Response<IndicadoresResponse>

    // Define la llamada HTTP para saldos y expone la respuesta tipada del servicio.
    @GET("saldos")
    suspend fun listBalances(@Header("Authorization") token: String): Response<BalancesResponse>

    // Define la llamada HTTP para saldos y expone la respuesta tipada del servicio.
    @GET("saldos/{id}")
    suspend fun getBalance(
        @Header("Authorization") token: String,
        @Path("id") accountId: String
    ): Response<AccountBalance>

    // HU11 - Recuperar contraseña
    // Define la llamada HTTP para recuperacion/solicitar y expone la respuesta tipada del servicio.
    @POST("recuperacion/solicitar")
    suspend fun requestRecoveryCode(@Body datos: RecoveryRequest): Response<RecoveryResponse>

    // Define la llamada HTTP para recuperacion/restablecer y expone la respuesta tipada del servicio.
    @POST("recuperacion/restablecer")
    suspend fun resetPassword(@Body datos: ResetPasswordRequest): Response<RecoveryResponse>

    // HU12 - Perfil
    // Define la llamada HTTP para perfil y expone la respuesta tipada del servicio.
    @GET("perfil")
    suspend fun getProfile(@Header("Authorization") token: String): Response<ProfileResponse>

    // Define la llamada HTTP para perfil y expone la respuesta tipada del servicio.
    @PATCH("perfil")
    suspend fun updateProfile(
        @Header("Authorization") token: String,
        @Body profile: UpdateProfileRequest
    ): Response<ProfileResponse>

    // Define la llamada HTTP para cuentas y expone la respuesta tipada del servicio.
    @POST("cuentas")
    fun createAccount(
        @Header("Authorization") token: String,
        @Body account: CreateAccountRequest
    ): Call<CreateAccountResponse>

    // Define la llamada HTTP para salud y expone la respuesta tipada del servicio.
    @GET("salud")
    fun verificarSalud(): Call<Map<String, String>>

    // Define la llamada HTTP para auth/registro y expone la respuesta tipada del servicio.
    @POST("auth/registro")
    fun registrarUsuario(
        @Body datos: RegistroRequest
    ): Call<RegistroResponse>


    // Define la llamada HTTP para auth/login y expone la respuesta tipada del servicio.
    @POST("auth/login")
    fun iniciarSesion(
        @Body datos: LoginRequest
    ): Call<LoginResponse>


    // Define la llamada HTTP para auth/logout y expone la respuesta tipada del servicio.
    @POST("auth/logout")
    fun cerrarSesion(
        @Header("Authorization") token: String
    ): Call<Map<String, String>>


    // Define la llamada HTTP para auth/me y expone la respuesta tipada del servicio.
    @GET("auth/me")
    fun obtenerUsuario(
        @Header("Authorization") token: String
    ): Call<UsuarioResponse>

}
