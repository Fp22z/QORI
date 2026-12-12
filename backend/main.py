from fastapi import FastAPI
from database import probar_conexion
from routers import agenda, alertas, auth, categorias, cuentas, grupos, metas, movimientos, perfil, presupuestos, recuperacion, reportes, saldos

app = FastAPI()

# Conectar el módulo de autenticación
app.include_router(auth.router)
app.include_router(cuentas.router)
app.include_router(categorias.router)
app.include_router(movimientos.router)
app.include_router(saldos.router)        # HU10
app.include_router(recuperacion.router)  # HU11
app.include_router(perfil.router)        # HU12
app.include_router(presupuestos.router)
app.include_router(metas.router)
app.include_router(grupos.router)
app.include_router(agenda.router)
app.include_router(reportes.router)
app.include_router(alertas.router)


# Página de bienvenida
# Devuelve el mensaje de bienvenida de la API.
@app.get("/")
def inicio():
    return {"mensaje": "Bienvenido a la API de QORI"}


# Verificar que FastAPI funciona
# Confirma que el servicio de FastAPI está disponible.
@app.get("/salud")
def verificar_salud():
    return {"estado": "OK"}


# Comprobar conexión con PostgreSQL
# Expone el resultado de la comprobación de conexión a la base de datos.
@app.get("/probar-bd")
def verificar_base_datos():
    return probar_conexion()
