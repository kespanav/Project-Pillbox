# Project-Pillbox

Aplicación Android para organizar medicamentos y registrar tomas. La primera pantalla permite iniciar sesión o crear una cuenta por correo y contraseña con Supabase Auth. Tras iniciar sesión, la app consulta el rol en Supabase. El rol `admin` abre el panel de gestión y el rol `user` abre la agenda del paciente.

## Arranque local

1. Abre en Android Studio la carpeta que contiene `settings.gradle.kts`. Si estaba abierta como una carpeta con el README, vuelve a abrirla y acepta la importación de Gradle.
2. En SDK Manager instala Android SDK Platform 37, Build Tools 36.0.0 y Platform Tools. Usa JDK 21 para Gradle. El proyecto genera bytecode JVM 17.
3. Sincroniza Gradle. La primera compilación requiere conexión para descargar dependencias. El wrapper del repositorio fija la distribución y su suma de verificación.
4. Elige la configuración `app` y un emulador o dispositivo con Android 8.0 (API 26) o superior.

En Windows, ejecuta los siguientes comandos desde la raíz.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:assembleDebugAndroidTest
```

Con un emulador de pruebas en ejecución, usa `.\gradlew.bat :app:connectedDebugAndroidTest`. En macOS y Linux usa `sh gradlew` en lugar de `.\gradlew.bat`. El APK de depuración queda en `app/build/outputs/apk/debug/app-debug.apk`.

## Supabase

El cliente es opcional durante el arranque. Para habilitarlo, conserva el `sdk.dir` de Android Studio en `local.properties` y agrega los dos valores de **Connect** siguiendo [local.properties.example](local.properties.example). También se pueden definir como variables de entorno con los mismos nombres. Las variables de entorno tienen prioridad. Vuelve a compilar después del cambio.

- `SUPABASE_URL` contiene la URL HTTPS del proyecto.
- `SUPABASE_PUBLISHABLE_KEY` contiene la clave pública que comienza por `sb_publishable_`.

Con alguno de los dos campos vacío, `AppContainer.supabase` devuelve `null`. Una vez configurado, el contenedor crea un único cliente de forma diferida con Auth, PostgREST, Storage y Functions. En ese caso el formulario sigue disponible y avisa si falta configuración al intentar acceder.

## Acceso y registro

El inicio de sesión y el registro comparten la interfaz de Compose de `feature/auth/presentation`. El formulario de registro pide un nombre, un correo y una contraseña de al menos ocho caracteres con confirmación. Envía el nombre como `full_name` en los metadatos de Supabase Auth. La asignación de perfiles y roles corresponde al servidor. El cliente nunca elige un rol.

Si Supabase requiere confirmación, el usuario abre el enlace del correo y vuelve a iniciar sesión en la app. La entrega de ese mensaje depende de la configuración de correo del proyecto. Si Supabase devuelve una sesión activa, la app muestra la cuenta directamente. Cerrar sesión afecta al dispositivo actual.

Para revisar el diseño sin iniciar sesión, abre `AuthScreen.kt` y usa las vistas previas de Android Studio. Las pruebas en `AuthTest.kt` simulan el repositorio y las de `AuthScreenTest.kt` usan formularios desconectados del servidor.

Los valores de BuildConfig se pueden extraer del APK. Mantén la clave secreta, las credenciales de base de datos, los tokens de administración y las claves de IA únicamente en el servidor. Las operaciones administrativas deben pasar por las Edge Functions con la sesión del usuario. La autorización corresponde al servidor y a las políticas RLS.

## Mi cuenta y Mi perfil

En las cuentas de administrador, abre **Mi cuenta** en la barra inferior. En las cuentas de paciente, toca la foto o las iniciales del encabezado. En ambos casos, selecciona **Mi perfil** para editar tu nombre, apellido, fecha de nacimiento, género y foto. Puedes tomar una foto, elegir una imagen, cambiarla o quitarla. Los cambios se aplican al tocar **Guardar cambios**.

Ejecuta una vez el [SQL de Mi perfil](supabase/migrations/20261223000200_my_profile.sql) en el proyecto de Supabase con las tablas, políticas y bucket privado de los pasos 4, 4B y 6.4. La [guía de Supabase](supabase/README.md#mi-perfil) explica cómo comprobar el resultado. Los campos pertenecen a la sesión actual. La ficha de gestión de terceros permanece separada.

Para ver el diseño con datos de prueba, abre [ProfilePreviews.kt](app/src/debug/kotlin/com/projectpillbox/app/feature/profile/ProfilePreviews.kt) en Android Studio con la variante `debug`.

## Administración

`feature/admin` usa el cliente autenticado de Supabase. Al entrar o volver a primer plano, `pillbox_my_role` debe devolver `admin` para cargar el panel. El backend debe validar la sesión y los permisos en cada operación. Si se pierde la autorización, se descarta la lista. El cliente no consulta historiales médicos para administrar cuentas.

| Pantalla | Contrato del servidor |
| --- | --- |
| Inicio y Usuarios | `admin-list-users` devuelve correo, rol, bloqueo y último acceso en páginas de 50. Las cifras, la búsqueda y los filtros se calculan sobre las páginas cargadas. Habilitado indica que no hay un bloqueo en Pillbox. |
| Crear usuario | `admin-create-user` recibe el correo, la contraseña inicial y el rol de aplicación (`user` o `admin`). El panel pide confirmación adicional al crear otro administrador. |
| Editar perfil | `admin-update-user` acepta el nuevo nombre y la zona horaria IANA. La lista no incluye los valores anteriores. Los campos vacíos se omiten. Un perfil nuevo requiere zona horaria. |
| Bloquear o desbloquear | La RPC `pillbox_admin_session_action` comprueba el estado, protege las cuentas administrativas y controla el acceso del paciente. |
| Restablecer contraseña | `admin-reset-password` verifica el ID y rol del paciente habilitado y actualiza su contraseña con Supabase Auth Admin. No envía enlaces ni requiere SMTP. |
| Cerrar sesiones | La RPC `pillbox_admin_session_action` consulta la cantidad de sesiones. El administrador debe escribir `CERRAR` para cerrarlas. El paciente recibe un aviso y puede iniciar una sesión nueva. |
| Eliminar cuenta | `admin-delete-user` comprueba las dependencias de Storage. La eliminación permanente requiere confirmar el correo exacto y escribir `ELIMINAR`. |
| Mi cuenta | El cierre de la sesión propia se limita al dispositivo. Las cuentas de administrador están protegidas frente a las acciones dirigidas a usuarios. |

Para habilitar las altas con contraseña, sigue [la guía de actualización de Supabase](supabase/README.md). Primero aplica la migración y después despliega la función. El alta desde el panel permite iniciar sesión sin invitación. El registro público asigna siempre el rol de paciente.

Las pruebas `AdminControllerTest` y `AdminScreenTest` usan respuestas locales. No crean, bloquean ni eliminan cuentas del proyecto conectado.

## Área del paciente

La app usa las tablas existentes de Supabase con las políticas de acceso por usuario. Las escrituras requieren conexión. El cliente consulta el rol mediante `pillbox_my_role` y usa la sesión de la cuenta activa para leer y modificar sus propios datos.

| Pantalla | Qué permite hacer |
| --- | --- |
| Hoy | Consultar una fecha, comprobar el avance y abrir una toma para registrarla. |
| Botiquín | Buscar, crear, editar, archivar y restaurar medicamentos. Cada horario admite una dosis prescrita, días de la semana, fechas y avisos. |
| Historial | Revisar las tomas de cada fecha y corregir un registro devolviéndolo a pendiente. |
| Asistente | Consultar la agenda localmente por voz o texto, y probar un chat multimodal de Gemini con material ficticio o público. El dictado depende del servicio de Android. |
| Escáner | Fotografiar un envase o elegir una imagen. ML Kit extrae el texto localmente. El paciente revisa el nombre y las posibles coincidencias. |
| Mi cuenta | Abrir Mi perfil, revisar la zona horaria, gestionar notificaciones, actualizar los datos o cerrar sesión. |

El repositorio usa `profiles`, `medications`, `medication_schedules`, `reminders` y `medication_logs`. Las tomas pendientes se calculan a partir de los horarios. Las confirmaciones y omisiones guardan el nombre, la dosis y la hora prevista. Al archivar un medicamento se suspenden sus avisos y se conservan los registros. Si se interrumpe una operación entre varias tablas, recarga el botiquín antes de repetirla.

En **Botiquín → Medicamento → Horario** puedes programar recordatorios a la hora o 15, 30, 60 o 120 minutos antes, y habilitar una alarma con el tono de Android a la hora de la toma. La app guarda los avisos en el dispositivo y los programa con AlarmManager. Autoriza las notificaciones y las alarmas exactas cuando Android lo solicite. Cerrar sesión cancela los avisos de esa cuenta. Si se usa **Forzar detención**, vuelve a abrir Pillbox. Usa **Mi cuenta → Actualizar mi pastillero** para sincronizar cambios hechos desde otro teléfono.

En Android Studio, selecciona la variante `debug` y abre [PatientPreviews.kt](app/src/debug/kotlin/com/projectpillbox/app/feature/patient/PatientPreviews.kt) en modo **Split** para ver ocho pantallas con datos ficticios.

Para una prueba manual, entra con una cuenta `user` de pruebas, crea un medicamento ficticio con una hora para hoy y comprueba que aparece en la agenda. Registra la toma, revisa el historial, vuelve a ponerla en pendiente y prueba a archivar la ficha. Comprueba la cámara, el dictado y las notificaciones en el teléfono. Las pruebas `PatientTest` y `PatientScreenTest` usan datos simulados. `PatientRepositoryTest` verifica las solicitudes del SDK contra respuestas locales sin contactar a Supabase.

## Organización del código

El módulo `app` agrupa el código por funcionalidad. El paquete base es [com.projectpillbox.app](app/src/main/kotlin/com/projectpillbox/app).

| Ruta dentro del paquete | Responsabilidad |
| --- | --- |
| `MainActivity.kt` | Entrada de Compose y conexión con el estado de la sesión |
| `PillboxApplication.kt`, `core/di` | Ciclo de vida de las dependencias compartidas |
| `core/supabase` | Configuración y construcción del cliente remoto |
| `core/database`, `core/preferences` | Espacio reservado para Room y DataStore |
| `core/notifications`, `core/navigation` | Infraestructura común de avisos y navegación |
| `feature/auth`, `feature/admin` | Acceso, verificación del rol y administración |
| `feature/profile` | Formulario personal compartido, datos del perfil y fotos privadas en Storage |
| `feature/patient` | Estado de la agenda, reglas de horarios, consultas locales y conexión con Android |
| `feature/patient/presentation` | Pantallas del paciente en Compose |
| `feature/patient/data` | Lecturas y escrituras del paciente en Supabase |
| `feature/patient/notifications` | Programación y entrega de avisos con AlarmManager |

Las carpetas con `.gitkeep` reservan espacio para las siguientes etapas. Al implementar una funcionalidad, separa `presentation` (Compose, estado y ViewModel), `domain` (modelos y reglas) y `data` (repositorios y fuentes de datos) según lo necesite. Elimina el marcador al añadir el primer archivo.

Las pruebas de JVM viven en `app/src/test` y las que necesitan Android en `app/src/androidTest`. Las versiones se mantienen en [el catálogo de Gradle](gradle/libs.versions.toml).

## Alcance de esta etapa

La configuración incluye Kotlin, Compose, Material 3, Lifecycle, Navigation, coroutines, serialización, Ktor con OkHttp, Supabase, Room con KSP, DataStore, WorkManager, CameraX y [ML Kit para texto latino](https://developers.google.com/ml-kit/vision/text-recognition/v2/android). El modelo de lectura de etiquetas se incluye en la aplicación. La lectura de texto por sí sola no verifica que una pastilla sea la correcta. La cámara y el dictado se abren mediante aplicaciones del sistema. El modo local del asistente interpreta consultas sobre la agenda. La integración de Gemini está preparada exclusivamente para demostraciones con material no personal y sin consejo médico. Consulta la [guía de activación](supabase/README.md#asistente-gemini-demostración).

