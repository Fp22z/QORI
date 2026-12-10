package com.qori.app.data.model

import java.math.BigDecimal

data class IdGrupo(val id: String)

data class GrupoResumen(val id: String, val nombre: String, val rol: String, val membresia: String, val estado: String)

data class ParticipanteGrupo(val id: String, val nombre: String, val rol: String, val estado: String)

data class CuotaGrupo(val participante_id: String, val nombre: String, val importe: BigDecimal)

data class GastoGrupo(
    val id: String, val descripcion: String, val pagador_nombre: String,
    val importe: BigDecimal, val moneda: String, val fecha: String, val cuotas: List<CuotaGrupo>
)

data class DeudaGrupo(val deudor_id: String, val acreedor_id: String, val moneda: String, val importe: BigDecimal)

data class RecepcionGrupo(val id: String, val deudor_id: String, val moneda: String, val importe: BigDecimal, val fecha: String)

data class DetalleGrupo(
    val id: String, val nombre: String, val rol: String, val estado: String, val miembro_id: String,
    val participantes: List<ParticipanteGrupo>, val gastos: List<GastoGrupo>,
    val deudas: List<DeudaGrupo>, val recepciones: List<RecepcionGrupo>
)

data class CrearGrupoRequest(val nombre: String, val solicitud_id: String)
data class InvitarGrupoRequest(val correo: String)
data class ResponderGrupoRequest(val aceptar: Boolean)
data class CuotaGrupoRequest(val participante_id: String, val importe: String? = null)

data class GastoGrupoRequest(
    val cuenta_id: String, val categoria_id: String, val descripcion: String, val importe: String,
    val modo: String, val cuotas: List<CuotaGrupoRequest>, val solicitud_id: String
)

data class LiquidarGrupoRequest(
    val acreedor_id: String, val cuenta_id: String, val categoria_id: String,
    val moneda: String, val importe: String, val solicitud_id: String
)

data class RecibirGrupoRequest(val cuenta_id: String, val categoria_id: String)
