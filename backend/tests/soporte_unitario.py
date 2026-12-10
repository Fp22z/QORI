import importlib.util
import sys
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch


def cargar_router(nombre):
    ruta = Path(__file__).resolve().parents[1] / "routers" / f"{nombre}.py"
    especificacion = importlib.util.spec_from_file_location(f"{nombre}_unitario", ruta)
    modulo = importlib.util.module_from_spec(especificacion)

    def sin_sesion_real():
        raise AssertionError("La prueba debe proporcionar un usuario de prueba.")

    with patch.dict(sys.modules, {
        "database": SimpleNamespace(engine=None),
        "routers.session": SimpleNamespace(require_user_id=sin_sesion_real),
    }):
        especificacion.loader.exec_module(modulo)
    return modulo


def escalar(valor):
    return Mock(**{"scalar_one.return_value": valor, "scalar_one_or_none.return_value": valor})


def fila(valor):
    return Mock(**{"mappings.return_value.one.return_value": valor,
                   "mappings.return_value.one_or_none.return_value": valor})


def filas(valores):
    resultado = Mock()
    resultado.mappings.return_value = valores
    return resultado


def lista_sql(valores):
    return Mock(**{"mappings.return_value.all.return_value": valores})