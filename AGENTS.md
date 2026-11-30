# AGENTS.md — Proyecto QORI

## 1. Contexto del proyecto

- QORI es una aplicación Android de finanzas personales desarrollada como proyecto universitario.
- Android utiliza Kotlin, Jetpack Compose, Material 3 y Retrofit. Su arquitectura es MVVM + Repository.
- El backend utiliza Python, FastAPI y SQLAlchemy. La base de datos es PostgreSQL mediante Supabase.
- El módulo Android está en `android/app/`. El paquete `com.qori.app` contiene `ui/screens/`, `viewmodel/`, `repository/` y `data/remote/`. Los routers de FastAPI están en `backend/routers/` y el esquema SQL está en `BBDD/`.

## 2. Estilo de programación

- Mantén un nivel universitario intermedio. Escribe código sencillo, ordenado y fácil de explicar.
- Usa variables, funciones, clases, condicionales, colecciones y validaciones convencionales. Sigue los patrones que ya utiliza el proyecto.
- Evita la complejidad innecesaria y las abstracciones avanzadas.
- Pide autorización antes de introducir Hilt, Clean Architecture con UseCases, Flow, StateFlow, MVI u otras tecnologías o patrones nuevos.
- Usa comentarios breves cuando ayuden a entender una decisión o una regla del código.

## 3. Arquitectura

- Mantén la separación `Screen → ViewModel → Repository → ApiService`.
- Las pantallas muestran la interfaz y delegan las acciones al ViewModel.
- Los ViewModels manejan el estado y la lógica de presentación.
- Los Repositories centralizan el acceso a datos. `ApiService` declara los endpoints que consume Retrofit.
- Verifica también en FastAPI las reglas financieras críticas, aunque Android ya valide los datos.

## 4. Seguridad y calidad

- Conserva las funcionalidades existentes y justifica cualquier eliminación de una validación.
- Protege el `request_id` de ingresos y gastos. Reutiliza el mismo identificador cuando reintentes la misma operación con los mismos datos. Mantén la verificación de idempotencia en FastAPI para evitar registros duplicados.
- No muestres ni registres credenciales, tokens, contraseñas o valores de `.env`.
- Solicita autorización antes de modificar datos reales en Supabase.
- Comprueba la compilación después de los cambios que afecten a la aplicación. Si el entorno impide compilar, indica el motivo.

## 5. Git

- La rama de trabajo actual es `main`.
- Pide autorización antes de ejecutar `git add`, `git commit`, `git push`, `git reset` o cualquier operación destructiva.
- El commit se realizará cuando termine la reorganización y se completen las pruebas.
- Respeta las reglas de `.gitignore`.

## 6. Forma de trabajo

- Realiza los cambios por historia de usuario o funcionalidad. Limita la edición a los archivos relacionados con la tarea.
- Explica los cambios con lenguaje sencillo e indica qué archivos creaste o modificaste y qué pruebas ejecutaste.
- Distingue una compilación satisfactoria del funcionamiento verificado. Si no ejecutaste la app o no probaste un flujo, indícalo en el informe.
