package com.qori.app.navigation

enum class Pantalla(val esSeccionPrincipal: Boolean = false) {
    // Rutas públicas
    LOGIN,
    REGISTRO,
    RECUPERACION,

    // Secciones principales con sesión
    INICIO(esSeccionPrincipal = true),
    CUENTAS(esSeccionPrincipal = true),
    MOVIMIENTOS(esSeccionPrincipal = true),
    PLANIFICAR(esSeccionPrincipal = true),
    GRUPOS(esSeccionPrincipal = true),

    // Pantallas secundarias con sesión
    CATEGORIAS,
    METAS,
    AGENDA,
    ALERTAS,
    REPORTES,
    PRESUPUESTOS,
    PRESUPUESTOS_ARCHIVADOS,
    CREAR_PRESUPUESTO,
    EDITAR_PRESUPUESTO,
    CREAR_CUENTA,
    EDITAR_CUENTA,
    EDITAR_MOVIMIENTO,
    TRANSFERENCIA,
    INGRESOS,
    GASTOS,
    SALDOS,
    PERFIL
}
