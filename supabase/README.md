# Project Pillbox · Supabase

## Avisos, alarmas y fotos del directorio

1. Ejecuta [la migración de alarmas sonoras](migrations/20261224000100_medication_sound_alarms.sql) en **SQL Editor**. Debe aparecer la columna `sound_alarm` con valor por defecto `false`.
2. Actualiza **Edge Functions → admin-list-users → Code** con [index.ts](functions/admin-list-users/index.ts) y despliega la función. Para las fotos usa el bucket privado `avatars` y el campo `avatar_path` del apartado Mi perfil. La función entrega enlaces de dos minutos después de comprobar el rol del solicitante.
3. Abre la app actualizada en el teléfono y concede los permisos de notificaciones y de alarmas exactas. Elige una toma cercana en **Botiquín**, activa los avisos y prueba con Pillbox en segundo plano. Vuelve a abrir la app tras instalar la actualización para que vuelva a programar los avisos de la cuenta.

## Mi perfil

Para activar el apartado personal de los dos roles, entra en **SQL Editor → New query** y ejecuta el [script Mi perfil](migrations/20261223000200_my_profile.sql) completo. Requiere la tabla `profiles`, las políticas de los pasos 4 y 4B y el bucket privado `avatars` con las políticas del paso 6.4. El script se puede ejecutar de nuevo. Si falta alguno de los requisitos, la transacción se cancela. Los cuatro indicadores finales deben mostrar `true`.

| Indicador | Comprobación |
| --- | --- |
| `campos_listos` | Las seis columnas nuevas existen en `public.profiles`. |
| `rls_activa` | Las políticas de acceso por cuenta siguen activadas. |
| `avatars_privado` | Las fotos se descargan con la sesión de su propietario. |
| `version_activa` | Cada cambio actualiza la versión del perfil. |

La app utiliza el ID de la sesión para leer o guardar `first_name`, `last_name`, `birth_date`, `gender`, `avatar_path` y comprobar `profile_version`. Conserva la zona horaria anterior. Si el perfil todavía no existe, usa la zona del dispositivo al crearlo. El nombre anterior aparece en el campo Nombre para que cada persona decida cómo separar sus apellidos.

La foto se recorta a un cuadrado de hasta 512 píxeles por lado, se codifica como JPEG y se guarda en `avatars/<UID>/profile-<UUID>.jpg`. La tabla guarda la ruta relativa. La app intenta quitar la foto anterior tras confirmar la nueva versión. Si se corta la conexión durante la transferencia, puede quedar un archivo sin referencia en la carpeta privada.

Para verificarlo, guarda los datos de una cuenta de prueba, cierra sesión y vuelve a entrar. Comprueba que la foto se conserva y que otra cuenta inicia con sus propios datos. Repite la prueba al cambiar o quitar la foto. No hace falta desplegar una Edge Function para este apartado.

## Sesiones administrativas y bloqueos

Ejecuta [20261230000100_admin_session_notices.sql](migrations/20261230000100_admin_session_notices.sql) en SQL Editor antes de instalar la app actualizada. El panel usa las RPC nuevas para cerrar sesiones y bloquear o desbloquear pacientes, sin desplegar Edge Functions adicionales. El acceso se revalida al iniciar sesión y cada cinco segundos mientras la app está activa y tiene conexión. Los tickets privados por sesión solo permiten consultar el motivo de invalidación hasta 30 días; no permiten iniciar sesión ni consultar datos de la cuenta. No es una notificación push: el aviso se muestra al detectar el cambio o al abrir nuevamente la app con conexión.

Prueba con dos dispositivos: cierra la sesión del paciente desde el administrador, acepta el aviso en el paciente y entra con sus credenciales. Bloquea la cuenta, verifica que no entra, desbloquéala y vuelve a iniciar sesión. Se conserva la protección de otras cuentas administrativas. Los bloqueos independientes realizados directamente en Authentication no se modifican desde este panel.

## Restablecer contraseña desde el panel

En **Edge Functions → admin-reset-password → Code**, reemplaza o crea `index.ts` con [la función](functions/admin-reset-password/index.ts) y despliega con JWT activado. No requiere una migración adicional; usa los roles y la comprobación de sesión existentes. Actualiza también la app.

El administrador puede elegir un paciente habilitado, escribir una nueva contraseña y confirmarla. La función valida el ID y vuelve a comprobar el rol del solicitante y del destino antes de llamar a Auth Admin. No modifica correo, rol ni datos del paciente y no depende de SMTP. Las cuentas administrativas y bloqueadas permanecen protegidas. La operación no incluye un cierre de sesiones adicional; usa la opción de cerrar sesiones si corresponde.

## Altas de pacientes y administradores

Esta actualización requiere las tablas y las políticas de los pasos 4 y 4B. Conserva las cuentas, los roles existentes y la gestión de pacientes. Solo cambia la creación de cuentas nuevas.

## Activación en el Dashboard

1. En **SQL Editor → New query**, ejecuta el [script completo](migrations/20261223000100_admin_create_account.sql). Comprueba que `servicio_autorizado`, `cliente_bloqueado` y `anon_bloqueado` indiquen `true`. Puedes ejecutar el script otra vez.
2. En **Edge Functions → admin-create-user → Code**, reemplaza `index.ts` por [este código](functions/admin-create-user/index.ts) y pulsa **Deploy updates**. Conserva la verificación de sesión que ya usa el proyecto. El código usa `withSupabase({ auth: "user" })`.
3. Abre la versión actualizada de la app con un administrador. En **Crear usuario**, elige el tipo de cuenta y escribe el correo, la contraseña inicial y su confirmación. Para un administrador revisa el correo y confirma los permisos.

Actualiza la app y la función en la misma ventana de despliegue. La versión anterior enviaba solo un correo y la nueva requiere los tres campos. Las cuentas existentes conservan su rol y contraseña.

## Comportamiento

- El registro público recibe `user` (Paciente). Los metadatos del registro público no deciden el rol.
- El alta administrativa llama a [Supabase Auth Admin](https://supabase.com/docs/reference/javascript/auth-admin-createuser) con `email_confirm: true`. Permite iniciar sesión inmediatamente, incluso si más adelante se reactiva la confirmación del registro público. Verifica antes que la dirección pertenezca a la persona indicada. No se envía la contraseña por correo ni se exige su cambio al primer acceso.
- El servidor usa el ID y la sesión del administrador autenticado. Solo la función de servidor puede reservar un UUID nuevo con `pillbox_prepare_account`. La reserva caduca a los cinco minutos. El trigger comprueba otra vez el acceso, consume la reserva y guarda el rol de Pillbox y la auditoría junto con la cuenta. Si el correo ya existe, se rechaza el alta.
- La contraseña se entrega a Auth. El código no la guarda en las tablas del proyecto, en las reservas ni en la auditoría. Si el panel pide revisar un alta, comprueba **Authentication → Users** y **Table Editor → user_roles** antes de repetir la operación.

## Comprobaciones

Desde la raíz del proyecto con Node.js 24, ejecuta `node --test supabase/tests/admin-create-user.test.mjs`. Las pruebas simulan Supabase y no crean cuentas reales.

En un entorno de prueba, crea una cuenta de cada tipo y comprueba que, al iniciar sesión por separado, una abre la agenda y la otra el panel. Con el registro público comprueba que la cuenta recibe `user`. Repetir el alta con el mismo correo debe dejar intactos su rol y contraseña.

## Asistente Gemini (demostración)

El asistente tiene dos modos. **Mi agenda** mantiene las consultas locales; **Gemini · Prueba** utiliza texto, dictado de Android y fotos de ejemplo (galería o cámara). La lectura de respuestas requiere una voz española sin conexión instalada en Android. El chat permanece en memoria de la sesión, no se guarda en Storage ni en tablas. Los archivos de cámara son temporales y se recodifican como JPEG sin metadatos EXIF. La API recibe únicamente la conversación de demostración y la última foto adjunta, nunca el estado de la agenda.

### Activar manualmente

1. Crea una clave en https://aistudio.google.com/api-keys con un proyecto sin facturación si quieres usar exclusivamente la cuota gratuita.
2. Crea una cuenta de paciente de prueba para un adulto con datos ficticios. Copia su UUID en Authentication > Users.
3. Ejecuta la migración [cuota de demostración](migrations/20261224000300_assistant_demo_quota.sql) en SQL Editor. Solo registra contador, fecha y última solicitud; limita a 20 intentos diarios UTC y uno cada cinco segundos para esa cuenta.
4. En Edge Functions > Secrets crea:
   - GEMINI_API_KEY: la clave privada de Google AI Studio.
   - GEMINI_TEST_USER_ID: UUID de esa cuenta de prueba.
   - GEMINI_MODEL: opcional; valor predeterminado gemini-3.1-flash-lite.
5. Crea una Edge Function llamada patient-assistant, pega [index.ts](functions/patient-assistant/index.ts) y despliega con verificación JWT habilitada. No pongas la clave en el APK, local.properties ni el repositorio.
6. Compila e instala un APK nuevo. Entra con el paciente de prueba, abre Asistente, selecciona Gemini · Prueba, envía un texto ficticio, una imagen de etiqueta pública y un mensaje dictado. Prueba también Escuchar respuesta, el modo Mi agenda, y una cuenta no autorizada.

Sin clave, usuario permitido o migración, la función no llama a Google. No se ha desplegado nada en el servidor desde este cambio.

### Privacidad, límites y alcance

Según https://ai.google.dev/gemini-api/terms, el servicio gratuito no admite información sensible, confidencial o personal, y la API no debe utilizarse para consejo médico o práctica clínica. Google puede utilizar las consultas y respuestas gratuitas para mejorar sus servicios. Por eso el modo Gemini no debe recibir datos personales o clínicos; úsalo solo para demostración con imágenes públicas o de prueba sin información identificable. El límite de uso se aplica por cuenta. La instrucción del modelo limita las fotografías a descripción y transcripción visible; no garantiza identificación de medicamentos ni exactitud clínica. No usar con pacientes reales ni para apoyar decisiones de salud. Antes de ampliar el uso, evalúa un proveedor aprobado para ese caso de uso y las obligaciones de privacidad.

El modelo predeterminado tiene modalidad gratuita según https://ai.google.dev/gemini-api/docs/pricing; comprueba disponibilidad y cuota de tu proyecto en AI Studio. La app no usa herramientas de búsqueda, ni envía archivos al servicio Files de Gemini. El límite local no reemplaza los límites del proveedor. La app no hace reintentos automáticos. Los cambios de cuenta descartan la conversación.

Prueba del servidor con respuestas simuladas: node --test supabase/tests/patient-assistant.test.mjs. Prueba Android: ./gradlew.bat :app:testDebugUnitTest :app:assembleDebug. Las solicitudes reales requieren tu configuración en Supabase.

