from json import dumps
from uuid import uuid4

from sqlalchemy import text

from services.errores import MovimientoRechazado


# Lanza un rechazo del dominio de grupos con su código de respuesta.
def rechazar_grupo(estado, codigo):
    raise MovimientoRechazado(estado, {"code": codigo})


# "HU 27 aquí empieza"
# Lista los grupos en los que el usuario participa o tiene una invitación.
def listar_grupos(conexion, usuario):
    return conexion.execute(text("""
        SELECT g.id, g.name AS nombre, m.role AS rol, m.status AS membresia, g.status AS estado
        FROM qori.financial_groups g
        JOIN qori.group_members m ON m.group_id = g.id
        WHERE m.user_id = :usuario AND m.status IN ('ACTIVE', 'INVITED')
        ORDER BY g.name, g.id
    """), {"usuario": usuario}).mappings().all()


# Crea el grupo, agrega a su propietario y registra la acción en auditoría.
def crear_grupo(conexion, usuario, datos):
    params = {"grupo": datos.solicitud_id, "usuario": usuario, "nombre": datos.nombre}
    nuevo = conexion.execute(text("""
        INSERT INTO qori.financial_groups (id, owner_id, name)
        VALUES (:grupo, :usuario, :nombre)
        ON CONFLICT (id) DO NOTHING
        RETURNING id
    """), params).scalar_one_or_none()
    if nuevo is None:
        existe = conexion.execute(text("""
            SELECT id FROM qori.financial_groups
            WHERE id = :grupo AND owner_id = :usuario AND name = :nombre
        """), params).scalar_one_or_none()
        if existe is None:
            rechazar_grupo(409, "REFERENCIA_GRUPO_USADA")
    else:
        conexion.execute(text("""
            INSERT INTO qori.group_members (group_id, user_id, role, status, invited_by_user_id, joined_at)
            VALUES (:grupo, :usuario, 'OWNER', 'ACTIVE', :usuario, CURRENT_TIMESTAMP)
        """), params)
        auditar_grupo(conexion, usuario, "GROUP_CREATED", "GROUP", datos.solicitud_id,
                      {"nombre": datos.nombre}, datos.solicitud_id)
    return {"id": datos.solicitud_id}


# Valida la membresía del usuario y, si corresponde, bloquea el grupo para escritura.
def acceso_grupo(conexion, grupo, usuario, escritura=False):
    sql = """
        SELECT g.id, g.name AS nombre, g.status AS estado, m.role AS rol, m.id AS miembro_id
        FROM qori.financial_groups g
        JOIN qori.group_members m ON m.group_id = g.id
        WHERE g.id = :grupo AND m.user_id = :usuario AND m.status = 'ACTIVE'
    """
    if escritura:
        sql += " FOR UPDATE OF g"
    acceso = conexion.execute(text(sql), {"grupo": grupo, "usuario": usuario}).mappings().one_or_none()
    if acceso is None:
        rechazar_grupo(404, "GRUPO_NO_DISPONIBLE")
    if escritura and acceso["estado"] != "ACTIVE":
        rechazar_grupo(409, "GRUPO_ARCHIVADO")
    return acceso


# "HU 28 aquí empieza"
# Lista participantes activos y, para el propietario, también los invitados.
def listar_participantes(conexion, grupo, propietario):
    return conexion.execute(text("""
        SELECT m.id, p.display_name AS nombre, m.role AS rol, m.status AS estado
        FROM qori.group_members m
        JOIN qori.profiles p ON p.user_id = m.user_id
        WHERE m.group_id = :grupo AND (m.status = 'ACTIVE' OR (:propietario AND m.status = 'INVITED'))
        ORDER BY (m.role = 'OWNER') DESC, p.display_name, m.id
    """), {"grupo": grupo, "propietario": propietario}).mappings().all()


# Invita a un usuario registrado al grupo y audita la invitación.
def invitar_participante(conexion, grupo, usuario, correo):
    acceso = acceso_grupo(conexion, grupo, usuario, escritura=True)
    if acceso["rol"] != "OWNER":
        rechazar_grupo(403, "SOLO_PROPIETARIO")
    destino = conexion.execute(text("""
        SELECT p.user_id FROM qori.profiles p JOIN auth.users u ON u.id = p.user_id
        WHERE lower(u.email) = :correo AND u.email_confirmed_at IS NOT NULL AND p.status = 'ACTIVE'
        LIMIT 1
    """), {"correo": correo.lower()}).scalar_one_or_none()
    if destino is None:
        rechazar_grupo(404, "PARTICIPANTE_NO_DISPONIBLE")
    miembro = conexion.execute(text("""
        INSERT INTO qori.group_members AS m (group_id, user_id, role, status, invited_by_user_id)
        VALUES (:grupo, :destino, 'MEMBER', 'INVITED', :usuario)
        ON CONFLICT (group_id, user_id) DO UPDATE
        SET status = 'INVITED', invited_by_user_id = :usuario, invited_at = CURRENT_TIMESTAMP,
            joined_at = NULL, responded_at = NULL, left_at = NULL
        WHERE m.status IN ('DECLINED', 'LEFT')
        RETURNING id
    """), {"grupo": grupo, "destino": destino, "usuario": usuario}).scalar_one_or_none()
    if miembro is None:
        rechazar_grupo(409, "PARTICIPANTE_REPETIDO")
    auditar_grupo(conexion, usuario, "GROUP_MEMBER_INVITED", "GROUP_MEMBER", miembro, {"grupo": grupo})
    return {"id": miembro}


# Acepta o declina la invitación pendiente del usuario al grupo.
def responder_invitacion(conexion, grupo, usuario, aceptar):
    activo = conexion.execute(text("""
        SELECT id FROM qori.financial_groups WHERE id = :grupo AND status = 'ACTIVE' FOR UPDATE
    """), {"grupo": grupo}).scalar_one_or_none()
    if activo is None:
        rechazar_grupo(404, "INVITACION_NO_DISPONIBLE")
    miembro = conexion.execute(text("""
        UPDATE qori.group_members
        SET status = :estado, responded_at = CURRENT_TIMESTAMP,
            joined_at = CASE WHEN :aceptar THEN CURRENT_TIMESTAMP ELSE NULL END
        WHERE group_id = :grupo AND user_id = :usuario AND status = 'INVITED'
        RETURNING id
    """), {"grupo": grupo, "usuario": usuario, "aceptar": aceptar,
           "estado": "ACTIVE" if aceptar else "DECLINED"}).scalar_one_or_none()
    if miembro is None:
        rechazar_grupo(404, "INVITACION_NO_DISPONIBLE")
    estado = "ACTIVE" if aceptar else "DECLINED"
    auditar_grupo(conexion, usuario, "GROUP_INVITATION_ANSWERED", "GROUP_MEMBER", miembro,
                  {"grupo": grupo, "estado": estado})
    return {"id": miembro}


# Verifica que todos los identificadores correspondan a miembros activos del grupo.
def comprobar_miembros(conexion, grupo, participantes):
    cantidad = conexion.execute(text("""
        SELECT COUNT(*) FROM qori.group_members
        WHERE group_id = :grupo AND status = 'ACTIVE' AND id = ANY(:participantes)
    """), {"grupo": grupo, "participantes": participantes}).scalar_one()
    if cantidad != len(participantes):
        rechazar_grupo(422, "PARTICIPANTES_INVALIDOS")


# Registra en auditoría la acción realizada sobre una entidad del grupo.
def auditar_grupo(conexion, usuario, accion, entidad, registro, datos, solicitud_id=None):
    conexion.execute(text("""
        INSERT INTO qori.audit_logs (actor_user_id, action, entity_type, entity_id, request_id, after_values)
        VALUES (:usuario, :accion, :entidad, :registro, :solicitud, CAST(:datos AS jsonb))
    """), {
        "usuario": usuario, "accion": accion, "entidad": entidad, "registro": registro,
        "solicitud": solicitud_id or uuid4(), "datos": dumps(datos, default=str),
    })

