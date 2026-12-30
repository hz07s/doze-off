# Investigación de Android para Dozeoff

Fecha: 29/12/2026.

Marcas:
- **[código]**: leído en el código fuente (AOSP o decompilado de MIUI). Es lo más firme.
- **[doc]**: documentación oficial.
- **[usuarios]**: reportes o apps de terceros, con fecha.
- **[inferido]**: conclusión mía, sin prueba. Hay que comprobarla en el celular.

Nada de esto se probó en un Redmi 12 real.

## Qué hacer

| Tema | Decisión | Confianza |
|---|---|---|
| 1. Cerrar apps | Buscar el botón por **texto leído de los recursos de la app que lo muestra** (`force_stop` en Ajustes, `menu_item_force_stop` en Seguridad de Xiaomi) y subir al padre pulsable. Los identificadores van de respaldo | Alta en Android puro, media en HyperOS |
| 1. Abrir la ficha en Xiaomi | Hace falta el permiso «Abrir nuevas ventanas mientras se ejecuta en segundo plano» (op 10021). La exención de Android para accesibilidad **no** vale en MIUI. Tapar la pantalla con una ventana propia de accesibilidad durante el cierre quizá lo evite | Alta lo primero, sin probar lo segundo |
| 2. Recientes y «Borrar todo» | No usarlo: no detiene a la fuerza, no deja elegir y puede matar a Dozeoff | Media |
| 3. Ajustes restringidos | Guiar en tres pasos (intentar, permitir en los tres puntos, volver) con los textos de los dos españoles. Con `adb install` no debería salir. En Protección avanzada de Android 17 no hay accesibilidad posible | Alta en Android puro, media en HyperOS |
| 4. Apagar Wi-Fi y Bluetooth | Funciona con `targetSdk 28` en todas las versiones, sin diálogo en Android puro. En Xiaomi, **pedir antes** los permisos «Activar y desactivar Wi-Fi/Bluetooth» (ops 10001 y 10002): si están en «preguntar», sale un diálogo y de noche nadie lo toca | Alta |
| 4. Volver a encender | En Android 14+ el fabricante puede exigir un diálogo **al encender** el Wi-Fi. `true` no significa encendido: comprobar el estado | Alta |
| 5. No molestar | Con `targetSdk 28` cambia el modo **global**, también en Android 15 a 17. `ALARMS` deja sonar el despertador; `NONE` lo calla | Alta |
| 5. Modo previo | Si ya había un modo activo igual o más estricto, no tocarlo: al devolverlo quedaría puesto a mano y no se apagaría solo | Alta |
| 6. Notificaciones | El primer canal se crea cuando la persona ya sabe para qué: ahí pregunta Android, y un «no» es definitivo. La pantalla completa está siempre permitida con 28 | Alta |
| 6. Avisos flotantes en Xiaomi | Guiar para activarlos y ofrecer una prueba del aviso: la app no puede saber si están | Media |
| 7. Alarmas y servicio | `setExactAndAllowWhileIdle` y servicio en primer plano, sin permisos extra ni límite de horas. En Xiaomi, «Inicio automático» para sobrevivir a un reinicio | Alta en Android puro, media en HyperOS |
| 8. Instalación | Por `adb`: desde el navegador, Play Protect puede bloquearla por usar accesibilidad | Media |
| 8. Verificación de Google | Mundial desde enero de 2027. Cuenta gratuita de 50 dispositivos; antes, cerrar D10 y guardar la clave de firma | Alta la norma, sin fecha para Perú |
| 9. Parar el sonido | Foco de audio `GAIN` + tecla `PAUSE`, comprobar con `isMusicActive()` y repetir. En Android 17 el foco exige el servicio en primer plano (D4) | Alta |

## 1. Forzar la detención con accesibilidad

### 1.1 Botón y diálogo en Android puro

Pantalla: `ACTION_APPLICATION_DETAILS_SETTINGS` con `package:<nombre>` → `com.android.settings/.applications.InstalledAppDetailsTop`.

| Versión | Botón «Forzar detención» | Confirmar |
|---|---|---|
| 9 | `com.android.settings:id/button2_negative` [código: `setButton2Positive(false)`] ([plantilla](https://android.googlesource.com/platform/packages/apps/Settings/+/refs/heads/pie-release/res/layout/two_action_buttons.xml)). `right_button` en otras compilaciones, según PhoneProfilesPlusExtender | `android:id/button1` |
| 10 a 17, pantalla clásica | `com.android.settings:id/button3` ([plantilla 17](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/packages/SettingsLib/ActionButtonsPreference/res/layout/settingslib_action_buttons.xml), [`setButton3Enabled`](https://android.googlesource.com/platform/packages/apps/Settings/+/refs/heads/android17-release/src/com/android/settings/applications/appinfo/AppButtonsPreferenceController.java)) | `android:id/button1` |
| 13 a 17, pantalla nueva en Compose (Pixel) | **Sin identificador**; solo texto | **Sin identificador**; botón con el texto `okay` |

- [código] La versión Compose es [`AppForceStopButton.kt`](https://android.googlesource.com/platform/packages/apps/Settings/+/refs/heads/android17-release/src/com/android/settings/spa/app/appinfo/AppForceStopButton.kt): texto `R.string.force_stop`, diálogo con `R.string.okay` y `R.string.cancel`. No hay `testTag` en sus botones ([`ActionButtons.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/button/ActionButtons.kt)).
- [usuarios] PhoneProfilesPlusExtender (código del 25/09/2025) confirma que en Pixel desde Android 13 no hay identificador y por eso no le funciona: solo busca por identificador ([código](https://github.com/henrichg/PhoneProfilesPlusExtender/blob/master/phoneProfilesPlusExtender/src/main/java/sk/henrichg/phoneprofilesplusextender/PPPEAccessibilityService.java)). **No repetir ese error.**
- `force_stop_button`, el que usa SuperFreezZ, es de Android 8 o anterior; no sirve aquí. Por el mismo código, Samsung con Android 15+ usa `button4`; Oppo, Realme y OnePlus, `middle_button`.

Textos de AOSP [código]:

| Recurso (`com.android.settings`) | `es` | `es-rUS` 13 | `es-rUS` 17 | `en` |
|---|---|---|---|---|
| `force_stop` | Forzar detención | Forzar **la** detención | Forzar detención | Force stop |
| `dlg_ok`, `okay` | Aceptar | Aceptar | Aceptar | OK |
| `force_stop_dlg_title` | ¿Forzar detención? | ¿Deseas forzar la detención? | igual | Force stop? |

### 1.2 Botón y diálogo en MIUI / HyperOS

- La pantalla es `com.miui.appmanager.ApplicationsDetailsActivity`, del paquete **`com.miui.securitycenter`**; Ajustes redirige allí. El servicio de accesibilidad debe aceptar eventos y ventanas de los dos paquetes.
- [usuarios] El botón está en una barra de acciones inferior: el texto es `com.miui.securitycenter:id/action_menu_item_child_text` y **no se pulsa él, sino su padre**. Lo hacen igual [PhoneProfilesPlusExtender](https://github.com/henrichg/PhoneProfilesPlusExtender/blob/master/phoneProfilesPlusExtender/src/main/java/sk/henrichg/phoneprofilesplusextender/PPPEAccessibilityService.java) (Android 11+) y [appcachecleaner](https://github.com/bmx666/android-appcachecleaner/blob/main/app/src/main/java/com/github/bmx666/appcachecleaner/clearcache/scenario/XiaomiMIUIClearScenario.kt).
- **Ese identificador lo comparten todos los botones de la barra** (Desinstalar, Borrar datos). Hay que comprobar el texto antes de pulsar. PhoneProfilesPlusExtender pulsa el primero habilitado: si «Forzar detención» está gris, podría pulsar «Desinstalar». [inferido, pero grave]
- Confirmar: `android:id/button1`. Después, `GLOBAL_ACTION_BACK` a los 500 ms, porque la ficha no se cierra sola.

Textos de las ROM globales de MediaTek, que es el procesador del Redmi 12 ([HyperOS 1](https://github.com/ingbrzy/Xiaomi.eu-HyperOS-1.0-XML-Global/tree/master/mtk-sdk33/Spanish/main/SecurityCenter.apk), [2](https://github.com/ingbrzy/Xiaomi.eu-HyperOS-2.0-XML-Global/tree/master/mtk-sdk35/Spanish/main/SecurityCenter.apk), [3](https://github.com/ingbrzy/Xiaomi.eu-HyperOS-3.0-XML-Global/tree/master/mtk-sdk36/Spanish/main/SecurityCenter.apk), [4](https://github.com/ingbrzy/Xiaomi.eu-HyperOS-4.0-XML-Global/tree/master/mtk-sdk37/Spanish/main/SecurityCenter.apk)) [código]. Iguales en las cuatro:

| Recurso (`com.miui.securitycenter`) | Español (España) | Español (EE. UU. / Latinoamérica) |
|---|---|---|
| `menu_item_force_stop` | Forzar detención | Forzar detención |
| `app_manager_force_stop_dlg_title` | ¿Forzar detención? | ¿Forzar cierre? |
| `app_manager_dlg_ok` | **OK** | Aceptar |
| `app_manager_dlg_cancel` | Cancelar | Cancelar |

Ojo: con español de España el botón dice «OK», no «Aceptar». Una lista fija de textos fallaría.

### 1.3 Receta recomendada

1. Leer los textos en marcha, no escribirlos a mano:
   `packageManager.getResourcesForApplication(pkg).getIdentifier("menu_item_force_stop", "string", pkg)`. Probar `force_stop` y `menu_item_force_stop`. Usan los recursos en el idioma del sistema. Así lo hace [stop-apps](https://github.com/gogibeta/stop-apps-public/blob/main/app/src/main/java/com/stopapps/app/accessibility/ForceStopEngine.kt) (2026). Si no hay recurso, usar la lista de las tablas de arriba.
2. Buscar un nodo cuyo **texto completo** sea ese, sin distinguir mayúsculas, y subir por `parent` hasta uno con `isClickable`. No usar «contiene»: el título del diálogo también contiene «Forzar detención».
3. Botón con `isEnabled == false` (mirar también el padre): **ya está detenida**; es `ALREADY`, no un fallo. [código] En AOSP se apaga si la app tiene `FLAG_STOPPED`, si es administradora del dispositivo o si una política lo impide. Mejor filtrar antes las que tengan `ApplicationInfo.FLAG_STOPPED`, y no abrir la ficha.
   - En Compose el botón **empieza apagado** y se enciende poco después (`collectAsStateWithLifecycle(false)`). En la pantalla clásica también puede tardar por una consulta asíncrona. Esperar unos 700 ms con el botón gris antes de dar la app por detenida.
4. Confirmar: primero `android:id/button1`; si no hay, un botón con el texto de `app_manager_dlg_ok`, `dlg_ok` u `okay`. Exigir que en la misma ventana esté el título de forzar detención, para no aceptar otro diálogo.
5. Comprobar: volver a leer `FLAG_STOPPED` hasta 2 s. Es la única prueba real; `performAction` devuelve `true` aunque no pase nada.
6. Eventos y además sondeo de `rootInActiveWindow` cada 200 ms, con un tope de 8 s por app y un reintento (tiempos de stop-apps). El primer evento tras abrir la ficha puede venir de la pantalla anterior: comprobar que el nombre de la app está en pantalla antes de pulsar.
7. Abrir cada ficha con `NEW_TASK | CLEAR_TOP | NO_ANIMATION | EXCLUDE_FROM_RECENTS | NO_HISTORY`. Sin `CLEAR_TOP` puede quedar la ficha de la app anterior.
8. No llamar a `setServiceInfo()` durante el cierre: stop-apps vio que en un vivo desconectaba el servicio (30/09/2026). Declarar todo en el XML, con `flagReportViewIds|flagRetrieveInteractiveWindows|flagIncludeNotImportantViews` y `canRetrieveWindowContent`.

No hace falta exploración táctil: `ACTION_CLICK` no depende de coordenadas ni de la orientación. En horizontal el botón puede quedar fuera de la vista; si no aparece, buscar un nodo desplazable y usar `ACTION_SCROLL_FORWARD`. [inferido]

**Nunca** forzar la detención de la propia Dozeoff: [código] al detener a la fuerza una app, Android le quita la accesibilidad y la persona debe volver a darla. HyperOS lo hace por su cuenta al activar el ahorro de batería extremo ([explicación y registro](https://github.com/chickendrop89/hyperos-accessibility-fix)). Hay que comprobar el acceso al **iniciar** cada temporizador, no solo la primera vez.

### 1.4 Abrir la ficha desde segundo plano

- **Android puro, 10 a 17**: permitido. [código] El sistema enlaza los servicios de accesibilidad con `BIND_ALLOW_BACKGROUND_ACTIVITY_STARTS` ([`AccessibilityServiceConnection.bindLocked`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/accessibility/java/com/android/server/accessibility/AccessibilityServiceConnection.java), rama 17). Llamar a `startActivity` desde el propio servicio, sin `PendingIntent`.
- **MIUI / HyperOS**: hay una segunda barrera. [código, de una ROM de 2024] [`ActivityStarterImpl.isAllowedStartActivity`](https://github.com/raghavt20/miui-services/blob/master/sources/com/android/server/wm/ActivityStarterImpl.java) deja pasar solo si:
  1. la app tiene una **ventana visible** (`hasUserVisibleWindow`), o
  2. fue la última en abrir una actividad, o
  3. tiene el op **10021** permitido.

  No hay excepción para accesibilidad; lo mismo anota [otra app](https://github.com/SeerRay-Lab/Xiaomi-GUI) que lo sufrió. Si falla no hay error: solo `MIUILOG- Permission Denied Activity` en el registro. Con el teléfono bloqueado exige también el op **10020** («Mostrar en pantalla de bloqueo»).
- Leer el permiso: `AppOpsManager.checkOpNoThrow(10021, uid, paquete)` con reflexión ([ejemplo de Telegram](https://github.com/Telegram-FOSS-Team/Telegram-FOSS/blob/master/TMessagesProj/src/main/java/org/telegram/messenger/XiaomiUtilities.java)). `0` es permitido; las apps nuevas llegan denegadas. Comprobado hasta en HyperOS 4 con Android 17 por [Zeta](https://github.com/dzshzx/Zeta/blob/master/app/src/main/kotlin/com/dzshzx/zeta/core/BackgroundStart.kt).
- Pedirlo: `Intent("miui.intent.action.APP_PERM_EDITOR")` con el extra `extra_pkgname`; de respaldo, la ficha de la app. **Conviene un acceso nuevo en `Access`** (o ampliar `AUTOSTART`), porque sin él cerrar apps no funciona en el teléfono de referencia.
- Idea útil: durante el cierre, mostrar una ventana `TYPE_ACCESSIBILITY_OVERLAY` («Cerrando apps… Cancelar»). [código] En AOSP cualquier ventana de tipo sistema, salvo los avisos flotantes, cuenta como ventana visible del dueño ([`WindowState`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/wm/WindowState.java)); con ella debería cumplirse la condición 1. [inferido: falta probarlo]. Debe ser `FLAG_NOT_FOCUSABLE`, o `rootInActiveWindow` devolvería la nuestra. [código, 9 y 17] Aunque tape toda la pantalla, no oculta las ventanas de debajo a `getWindows()`: los `TYPE_ACCESSIBILITY_OVERLAY` no cuentan al calcular qué está cubierto ([`AccessibilityWindowManager`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/accessibility/java/com/android/server/accessibility/AccessibilityWindowManager.java)).

## 2. Alternativa: Recientes y «Borrar todo»

| Sistema | Botón | Fuente |
|---|---|---|
| Pixel y AOSP | `clear_all`, texto `recents_clear_all`: «Borrar todo» (13) o «Cerrar todo» (15 y 17). Está al final del carrusel: hay que desplazarse | [código, [plantilla 17](https://android.googlesource.com/platform/packages/apps/Launcher3/+/refs/heads/android17-release/quickstep/res/layout/overview_clear_all_button.xml)]. En Pixel el paquete sería `com.google.android.apps.nexuslauncher` [inferido] |
| MIUI / HyperOS | `com.miui.home:id/clearAnimView`, sin texto, a la vista sin desplazarse | [usuarios] Lo usan varios proyectos de automatización, como [Ant-Manor](https://github.com/TonyJiangWJ/Ant-Manor). No hay medición en un Redmi 12 |

Por qué no usarlo ahora:
- Quita tareas de la lista; no detiene a la fuerza. En Android puro, un servicio en primer plano (música, por ejemplo) sigue vivo.
- [código, ROM de 2024] En MIUI mata procesos, pero respeta las apps con candado y las de su lista blanca, y en las ROM globales `isForceStopEnable` es falso para esta limpieza ([`ProcessManagerService`](https://github.com/raghavt20/miui-services/blob/master/sources/com/android/server/am/ProcessManagerService.java), [`ProcessSceneCleaner`](https://github.com/raghavt20/miui-services/blob/master/sources/com/android/server/am/ProcessSceneCleaner.java)).
- No permite elegir qué apps cerrar, y puede matar a **Dozeoff** a mitad de los pasos. [código] MIUI protege las apps con accesibilidad solo si declaran respuesta hablada, táctil o sonora (`feedbackType & 7`); la nuestra es genérica. No conviene declararla en falso: basta el candado en Recientes.

Decisión: dejarlo fuera. Solo tendría sentido como último recurso si la ficha de las apps no se puede abrir.

## 3. Ajustes restringidos

### 3.1 Cuándo sale

- [código] Android 13 y 14 restringen la app si el instalador la marca como archivo local o descargado (`PACKAGE_SOURCE_LOCAL_FILE`, `PACKAGE_SOURCE_DOWNLOADED_FILE`), en [`InstallPackageHelper`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android13-release/services/core/java/com/android/server/pm/InstallPackageHelper.java). En la rama 17 lo decide `EnhancedConfirmationService` con la misma regla, y además restringe si el instalador no venía con el teléfono ni está en su lista de confianza.
- `adb install` no pone esa marca, así que no debería salir. [inferido del código; falta comprobarlo, sobre todo en HyperOS]
- El permiso para saltarlo **solo aparece después de haber intentado** activar la accesibilidad y ver el aviso. [código] En la rama 17 el menú exige el estado `GUARDED_AND_ACKNOWLEDGED`.

### 3.2 Pasos

1. Ajustes › Accesibilidad › Dozeoff, y tocar el interruptor. Sale el aviso; aceptar.
2. Información de la app › tres puntos › permitir, y confirmar con el PIN o la huella ([ayuda de Google](https://support.google.com/android/answer/12623953)).
3. Volver a Accesibilidad y activarla.

| Texto [código] | Español (España) | Español (Latinoamérica) |
|---|---|---|
| Aviso, Android puro | Ajuste restringido | **Configuración restringida** |
| Menú, Android puro | Permitir ajustes restringidos | **Permitir configuración restringida** |
| Menú, HyperOS 1, 2 y 4 | Permitir ajustes restringidos | Permitir ajustes restringidos |

En HyperOS la opción está en la ficha de Seguridad, en los tres puntos o como una fila más [usuarios, [guía](https://cleanbrowsing.org/support/mobile/disable-restricted-settings-android)]. Xiaomi muestra además su propia advertencia con cuenta atrás al dar la accesibilidad [usuarios].

### 3.3 Protección avanzada y Android 17

- [código] En Android 17, la **Protección avanzada** quita y bloquea los servicios de accesibilidad que no son herramientas de accesibilidad (`FEATURE_ID_RESTRICT_NON_TOOL_A11Y_SERVICES`, en `AccessibilityManagerService`). Con ese modo apagado no hay restricción nueva. Lo confirma [Android Authority](https://www.androidauthority.com/android-17-beta-2-advanced-protection-mode-accessibility-apps-3648860); [Malwarebytes](https://www.malwarebytes.com/blog/mobile/2026/03/google-cracks-down-on-android-apps-abusing-accessibility) habla de la 17.2.
- No declarar `isAccessibilityTool`: sería falso. Si la persona usa ese modo, Dozeoff no puede cerrar apps, ir al inicio ni bloquear; el resto funciona.

## 4. Wi-Fi y Bluetooth

### 4.1 Wi-Fi en Android puro

[código] [`WifiServiceImpl.setWifiEnabled`, rama 17](https://android.googlesource.com/platform/packages/modules/Wifi/+/refs/heads/android17-release/service/java/com/android/server/wifi/WifiServiceImpl.java):
- **Apagar** con `targetSdk < 29`: permitido y sin diálogo, de Android 10 a 17. D2 sigue siendo válida.
- Devuelve `false` en modo avión, en modo satélite, con la restricción `DISALLOW_CHANGE_WIFI_STATE` o en un usuario invitado.
- **Encender**: si el fabricante activó `config_showConfirmationDialogForThirdPartyAppsEnablingWifi`, sale un diálogo y la llamada devuelve **`true` sin haber encendido nada**. En AOSP vale `false` de la 13 a la 17 ([configuración](https://android.googlesource.com/platform/packages/modules/Wifi/+/refs/heads/android17-release/service/ServiceWifiResources/res/values/config.xml)), pero es ajustable por marca. Afecta a devolver el Wi-Fi a las 7:00.

Por eso `write(WIFI, …)` debe confirmar con `wifiState` (unos 5 s al apagar y 10 s al encender), nunca con lo que devuelve.

### 4.2 Bluetooth en Android puro

[código] La restricción `RESTRICT_ENABLE_DISABLE` es `@EnabledSince(TIRAMISU)`: mira el `targetSdk` ([`ChangeIds.kt`](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/android17-release/service/src/ChangeIds.kt), [`PermissionChecker.kt`](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/android17-release/service/src/PermissionChecker.kt)). Con 28, `disable()` y `enable()` funcionan sin diálogo hasta la 17. Permisos: `BLUETOOTH` y `BLUETOOTH_ADMIN`; con `targetSdk` menor que 31, Android concede solo el equivalente a `BLUETOOTH_CONNECT`, pero la persona puede quitarlo («Dispositivos cercanos»): capturar `SecurityException`.

### 4.3 MIUI / HyperOS: permiso propio

- [código] MIUI tiene permisos propios por app: `OP_WIFI_CHANGE = 10001` y `OP_BLUETOOTH_CHANGE = 10002`. La descripción oficial en HyperOS 1 a 4 es «Este permiso permite que las aplicaciones activen y desactiven el Wi-Fi sin su confirmación», con uno igual para Bluetooth (recursos `permission_instruction_change_wifi_state` y `permission_instruction_bluetooth_admin`, mismos archivos del apartado 1.2).
- [usuarios] El estado de fábrica es **preguntar**: [PhoneProfilesPlus](https://github.com/henrichg/PhoneProfilesPlus/blob/master/phoneProfilesPlus/src/main/java/sk/henrichg/phoneprofilesplus/Permissions.java) anota `MIUIOP(10001): ask`. Sale un diálogo «Permitir una vez / Denegar» que se cierra solo a los 10 s ([MIUI 13, 07/2022](https://groups.google.com/g/automate-user/c/id65o_2Tca0)). **De noche eso es un fallo seguro.**
- [usuarios] Con el permiso en «Permitir» ya no pregunta: lo confirmaron cinco personas con MIUI 13 y Android 12 el 27/10/2022 ([TaskerSettings n.º 13](https://github.com/joaomgcd/TaskerSettings/pull/13)). El permiso **solo aparece en la lista con `targetSdk` 23 o más** y `CHANGE_WIFI_STATE` declarado; con 28 cumplimos.
- [usuarios] Para Bluetooth, el mismo diálogo se reportó en un Xiaomi 14 con HyperOS 1 el 18/02/2025 ([hilo](https://groups.google.com/g/automate-user/c/VOz5XsKSs6k)); allí solo consta al encender.

Qué hacer: en Xiaomi, si el perfil apaga Wi-Fi o Bluetooth, leer 10001 y 10002 con la misma reflexión. `0` es permitido; `5` («preguntar») y cualquier otro valor cuentan como que falta. Llevar a `miui.intent.action.APP_PERM_EDITOR`. Ruta a mano: Ajustes › Aplicaciones › Dozeoff › Otros permisos. Nombres en HyperOS 2 [código]: «Cambiar la conectividad Wi-Fi» y «Cambiar la conectividad Bluetooth» en el diálogo, y las opciones «Permitir siempre», «Preguntar siempre» y «Negar». Un buen método es apagar y encender el Wi-Fi una vez durante la configuración, con la persona despierta.

### 4.4 Encendido automático

- **Bluetooth** (desde Android 14 QPR3, en los equipos que lo traen): «Activar automáticamente mañana» lo enciende a las **5:00 del día siguiente**. [código] [`AutoOn.kt`](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/android17-release/service/src/AutoOn.kt): `nextTimeout = hoy 5:00 + 1 día`, y viene activado (`defaultFeatureValue = true`). Si se apaga a las 00:30, vuelve a las 5:00 del día **siguiente** (28 h después). Si se apaga a las 23:30, vuelve a las 5:00 de esa misma noche, a las 5 h y media. No es un fallo de la app: avisarlo en la ayuda. Se puede leer `Settings.Secure "bluetooth_automatic_turn_on"`, pero no cambiarla.
- **Wi-Fi**: «Activar Wi-Fi automáticamente» no molesta en casa. [código] [`WakeupLock`](https://android.googlesource.com/platform/packages/modules/Wifi/+/refs/heads/android17-release/service/java/com/android/server/wifi/WakeupLock.java) bloquea las redes presentes al apagar hasta que dejen de verse en 5 búsquedas. Riesgo menor: una red guardada con señal débil que aparece y desaparece. Solo actúa con ubicación y búsqueda de Wi-Fi activas.

## 5. No molestar

- [código] Las reglas implícitas de Android 15 (`MANAGE_GLOBAL_ZEN_VIA_IMPLICIT_RULES`) son `@EnabledSince(VANILLA_ICE_CREAM)`. Con `targetSdk 28`, `setInterruptionFilter` sigue cambiando el modo **global** en 15, 16 y 17 ([`NotificationManagerService`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/notification/NotificationManagerService.java)).
- [código] Qué suena ([`ZenModeHelper.applyRestrictions`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/notification/ZenModeHelper.java)):

| Filtro | Despertador | Multimedia | Llamadas | Notificaciones |
|---|---|---|---|---|
| `ALARMS` | **Suena** | Suena | No | No |
| `PRIORITY` | Según la configuración de la persona (de fábrica, sí) | Igual | Según configuración | No, salvo excepciones |
| `NONE` | **No suena** | No | No | No |

  `Dnd.SILENCE` calla el despertador. La regla del proyecto dice que la alarma solo se toca si el perfil lo pide: la interfaz debe advertirlo al elegirlo. Con `PRIORITY`, comprobar `notificationPolicy.priorityCategories and PRIORITY_CATEGORY_ALARMS` y avisar si falta.

- **Trampa al devolver**: [código] `setInterruptionFilter(ALL)` desde una app no solo quita lo nuestro: **desactiva todas las reglas automáticas activas**, por ejemplo el modo Descanso (`setManualZenMode` con `ZEN_MODE_OFF`). No llamarlo si el filtro actual ya es `ALL`, y hacerlo solo si seguía como lo dejamos (D7 ya lo pide).
- Si antes había otro filtro activo por una regla de la persona, al «devolverlo» se convierte en manual y ya no se apagaría solo. Mejor: si el filtro previo no era `ALL` y es igual o más estricto que el pedido, no tocar nada y dar `ALREADY`.
- `currentInterruptionFilter` puede ser `UNKNOWN` (0). [código] MIUI tiene un modo interno 4, propio, que no corresponde a ningún filtro público. `setInterruptionFilter(0)` lanza `IllegalArgumentException`: tratar 0 como `null` en `read`.
- **Volumen y No molestar se mezclan**:
  - Activar `ALARMS` o `NONE` pone el timbre en silencio; al quitarlos vuelve solo. El orden actual es correcto: al terminar, volúmenes antes que No molestar; al devolver, No molestar primero.
  - Con timbre en 0, el teléfono pasa a **vibrar**, no a silencio.
  - `setRingerMode(RINGER_MODE_SILENT)` activa además No molestar en modo prioridad, y `NORMAL` o `VIBRATE` lo **apagan** ([`onSetRingerModeExternal`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/notification/ZenModeHelper.java)). No usar `setRingerMode`; solo `setStreamVolume`.
  - Mover timbre, notificaciones o sistema puede lanzar `SecurityException: Not allowed to change Do Not Disturb state` sin el acceso a No molestar, también al **subirlos** desde silencio.
  - En la mayoría de los teléfonos el volumen de sistema va unido al de timbre, y en Android 13 o anterior también el de notificaciones. Cambiar uno cambia el otro: leer `left` después de aplicar todos.

## 6. Notificaciones y pantalla completa

### 6.1 Permiso en Android 13+

[doc] Con `targetSdk` 32 o menor ([guía](https://developer.android.com/develop/ui/compose/notifications/notification-permission)):
- La app no elige el momento con una llamada: el sistema pregunta al **crear el primer canal** con una actividad abierta, o al abrir la siguiente actividad si el canal ya existía.
- «No permitir» es definitivo hasta reinstalar. Después solo queda llevar a los ajustes de notificaciones. Si se cierra el diálogo deslizando, no cuenta como respuesta.
- Por eso el primer canal se crea solo cuando la persona ya sabe para qué es. Comprobar con `areNotificationsEnabled()` y mirar también la importancia del canal.
- Sin permiso, el servicio en primer plano funciona, pero su aviso no se ve: solo aparece en el administrador de tareas. Y **la pregunta tampoco se vería**: con D6, eso es actuar sin haber preguntado.

### 6.2 Pantalla completa

- [código] Con `targetSdk` menor que 29, `checkUseFullScreenIntentPermission` devuelve `true` siempre ([rama 17](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/notification/NotificationManagerService.java)). La limitación de Android 14 no nos toca.
- La actividad solo se abre sola con la pantalla apagada o bloqueada. Con el teléfono en uso sale como aviso flotante.
- [usuarios] En MIUI, abrirla exige además los ops 10021 (segundo plano) y 10020 (pantalla de bloqueo); sin ellos se rechaza también con `fullScreenIntent` ([caso](https://github.com/mdoe123/Not-too-open-eewapp)).

### 6.3 Avisos flotantes en MIUI / HyperOS

- Es un interruptor por app: Ajustes › Notificaciones y barra de estado › Notificaciones flotantes ([Xiaomi](https://www.mi.com/global/support/faq/details/KA-497539/)). Ninguna app puede activarlo sola.
- Que venga apagado para las apps nuevas es lo que se suele contar, pero **no encontré una fuente que lo confirme** [inferido]. Tratarlo como apagado y pedirlo en la guía.
- No hay forma pública de leerlo. Lo más seguro es un botón «Probar aviso» en la configuración, y sonido o vibración en la pregunta.

## 7. Alarmas y servicio en primer plano

### 7.1 Alarmas exactas

[código] [`AlarmManagerService`, rama 17](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/apex/jobscheduler/service/java/com/android/server/alarm/AlarmManagerService.java):
- `REQUIRE_EXACT_ALARM_PERMISSION` se aplica desde `targetSdk` 31. Con 28 no hace falta ningún permiso, de Android 12 a 17.
- `setExactAndAllowWhileIdle` en reposo profundo (Doze): **7 por hora** para apps de `targetSdk` antiguo. Con la batería «sin restricciones» no hay tope. Alcanza de sobra para aviso, fin y devolución; no usarla para un tictac por minuto.
- `setAlarmClock` no tiene tope, pero pone el icono de despertador y cambia la «próxima alarma» del teléfono. No usarla.
- Una alarma con `PendingIntent` no puede abrir actividades desde segundo plano. Usar un receptor y desde ahí el servicio o la notificación.

### 7.2 Servicio en primer plano

Todo depende del `targetSdk` [código, rama 17]:

| Restricción | Desde | ¿Nos afecta? |
|---|---|---|
| Iniciarlo desde segundo plano | 31 | No |
| Tipo obligatorio (`FGS_TYPE_NONE_*`, [`ForegroundServiceTypePolicy`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/core/java/android/app/ForegroundServiceTypePolicy.java)) y su permiso | 34 | No |
| Límite de horas, y no iniciarlo en `BOOT_COMPLETED` | 35 | No |

Sí hay que declarar `FOREGROUND_SERVICE` y llamar a `startForeground` enseguida, porque si no la app se cierra con error. Declarar `specialUse` no estorba.

### 7.3 Inicio automático en MIUI / HyperOS

- [código, ROM de 2024] El op **10008** decide si una app **sin proceso vivo** puede arrancar. Afecta a los avisos generales del sistema, como `BOOT_COMPLETED`, y a que Android reinicie un servicio `START_STICKY` ([`BroadcastQueueModernStubImpl`](https://github.com/raghavt20/miui-services/blob/master/sources/com/android/server/am/BroadcastQueueModernStubImpl.java), [`AutoStartManagerServiceStubImpl`](https://github.com/raghavt20/miui-services/blob/master/sources/com/android/server/am/AutoStartManagerServiceStubImpl.java)). Viene denegado.
- La comprobación solo mira los avisos sin componente. Una alarma dirigida a nuestro receptor por su clase debería llegar aun sin este permiso. [inferido: el código descompilado está incompleto]
- Sin él: tras reiniciar el teléfono no se recupera el temporizador ni la devolución de las 7:00 hasta abrir la app.
- Abrirlo: `miui.intent.action.OP_AUTO_START` con `CATEGORY_DEFAULT`; de respaldo, `com.miui.securitycenter/com.miui.permcenter.autostart.AutoStartManagementActivity`. Lo usan [Anki](https://github.com/ankidroid/Anki-Android) y [Threema](https://github.com/threema-ch/threema-android) [usuarios].
- Nombre en pantalla [código]: «Inicio automático» o «Autoencendido en segundo plano», según la pantalla de la ROM global.
- Batería: `miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY` con el extra `package_name` [usuarios], y elegir «Sin restricciones».

## 8. Instalación

### 8.1 Lo que se ve

| Caso | Resultado |
|---|---|
| Sistema | Android 15 a 17 exigen `targetSdk` 24 o más para instalar: 28 pasa ([tabla de bayton](https://bayton.org/android/android-minimum-targetsdk-matrix/)) |
| Play Protect, app antigua | [doc] Avisa de que la app se hizo para una versión anterior de Android. Se puede continuar desde los detalles ([guía](https://developers.google.com/android/play-protect/warning-dev-guidance)) |
| Play Protect, app con **accesibilidad** | [doc] Si el APK llega por navegador, mensajería o gestor de archivos, en ciertos países **la bloquea**, sin opción de continuar. Vigila SMS, lectura de notificaciones y accesibilidad (misma guía) |

- Google dice que ese bloqueo llega a [185 mercados](https://blog.google/security/keeping-google-play-android-app-ecosystem-safe-2025/), sin publicar la lista. Un artículo de la agencia peruana [Andina](https://andina.pe/agencia/noticia-google-refuerza-seguridad-android-usando-inteligencia-artificial-1064259.aspx) recoge la cifra, pero no afirma que Perú esté. Darlo por probable. [inferido]
- Salida recomendada: `adb install`, que no es una de esas vías. También evita los ajustes restringidos. [inferido]
- En Xiaomi, `adb install` pide activar «Instalar vía USB» en Opciones de desarrollador. [inferido, conocido pero no comprobado aquí]
- No agregar un lector de notificaciones: sumaría otro permiso vigilado (apartado 9).

### 8.2 Verificación de desarrolladores

- [doc] Desde el 30/09/2026 rige en Brasil, Indonesia, Singapur y Tailandia ([Google](https://developer.android.com/developer-verification)). La extensión mundial empieza en **enero de 2027**, durante varios meses ([heise, 23/11/2026](https://www.heise.de/en/news/Starting-January-2027-Google-expands-Android-developer-verification-worldwide-11534186.html)). No encontré fecha para Perú.
- Cuando llegue, una app sin registrar no se podrá **instalar ni actualizar** en teléfonos certificados, salvo por `adb` o por el flujo avanzado: Opciones de desarrollador, reinicio y 24 horas de espera la primera vez.
- [doc] Hay una [cuenta de distribución limitada](https://developer.android.com/developer-verification/guides/limited-distribution): gratis, sin documento de identidad, hasta **50 dispositivos** autorizados uno por uno. Pide verificación en dos pasos y un perfil de pagos de Google con nombre y dirección. La cuenta completa cuesta 25 USD y pide identificación.
- Se registran el **identificador del paquete y la clave de firma**. Por eso conviene cerrar D10 antes, firmar siempre con la misma clave y guardar una copia. Crear la cuenta es decisión del dueño.

## 9. Parar lo que esté sonando

| Método | Permiso | A quién llega | Límite |
|---|---|---|---|
| Foco `AUDIOFOCUS_GAIN` | Ninguno | A **todas** las apps que respetan el foco, a la vez | En Android 17 falla sin actividad visible o servicio en primer plano |
| `dispatchMediaKeyEvent(PAUSE)` | Ninguno | Solo a **una** sesión: la última que sonó | Necesita que la app tenga `MediaSession` activa |
| `MediaSessionManager.getActiveSessions` | Acceso a notificaciones | A cada sesión, con `transportControls.pause()` | Un permiso delicado más. **No vale la pena de entrada** |

**Receta**: si `isMusicActive` es falso, `ALREADY`. Si no:
1. `requestAudioFocus` con `AUDIOFOCUS_GAIN`, `USAGE_MEDIA`, `CONTENT_TYPE_MUSIC`. Tiene que ser `GAIN` y no `TRANSIENT`: con el transitorio las apps **reanudan** al soltarlo.
2. A los 300 ms, `KEYCODE_MEDIA_PAUSE` (bajar y soltar). **No** usar `PLAY_PAUSE`: si el foco ya la pausó, volvería a sonar.
3. Esperar hasta 3 s a que `isMusicActive` sea falso; repetir la tecla una vez.
4. Si sigue, volumen multimedia a 0 y `FAILED`, contado en el informe.
5. Mantener el foco hasta el final de los pasos y soltarlo después.

- [código] No usar `CONTENT_TYPE_SPEECH`: con él, el sistema no aplica la atenuación automática a quien ignora el foco ([`FadeOutManager`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/audio/FadeOutManager.java)).
- [código] La tecla no pide permiso ni primer plano; solo la descarta con una llamada u otra sesión de prioridad global ([`MediaSessionService`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/media/MediaSessionService.java)). Sin nada sonando puede despertar al último reproductor: por eso primero `isMusicActive`.

- [doc] Desde Android 12, al pedir `GAIN` el sistema mismo **atenúa y calla** a la app que pierde el foco, si suena como multimedia o juego, había pedido `GAIN` y no es voz. En Android 9 a 11 depende de que la app obedezca. Durante una llamada la petición falla ([guía](https://developer.android.com/media/optimize/audio-focus)).
- YouTube, Netflix, Spotify, Chrome y TikTok: **no encontré pruebas por app**. Todas suenan como multimedia normal, así que el foco debería bastar; TikTok y otros vídeos en bucle pueden no tener `MediaSession`, y ahí la tecla no serviría. [inferido: probar las cinco en el teléfono]
- [usuarios] [Xitee1/sleep-timer](https://github.com/Xitee1/sleep-timer) (12/2026) usa solo la tecla `PAUSE` y espera hasta 3 s a que `isMusicActive` sea falso antes de devolver el volumen, porque muchos reproductores bajan el sonido poco a poco al pausar. Alguien vio que el sonido [volvía tras apagarse la pantalla](https://github.com/Xitee1/sleep-timer/issues/70); no se repitió tras reiniciar.

**Android 17** ([doc](https://developer.android.com/about/versions/17/changes/bg-audio), [código](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/audio/HardeningEnforcer.java)):
- Afecta a todas las apps, sea cual sea su `targetSdk`. Sin actividad visible ni servicio en primer plano: `setStreamVolume`, `adjust*` y `setRingerMode` **no hacen nada y no avisan**; el foco devuelve `AUDIOFOCUS_REQUEST_FAILED`.
- Con `targetSdk` menor que 37 **basta cualquier servicio en primer plano** que no sea `SHORT_SERVICE`. No se exige que se iniciara con la app visible. Confirma D4 y vale también para devolver los volúmenes a las 7:00: ese momento **también necesita** el servicio en primer plano antes de tocar nada.
- `dispatchMediaKeyEvent` no está en la lista de lo restringido. Pedir foco y comprobar el resultado; la tecla queda de respaldo.
- Tras cada `setStreamVolume`, leer el volumen y compararlo.
- Para probar: `adb shell cmd audio set-enable-hardening throw`, y buscar `AudioHardening` en `adb logcat`.

## Comprobar en el Redmi 12

1. Cerrar una app con el permiso 10021 denegado y la ventana propia encima: ¿se abre la ficha?
2. Apagar Wi-Fi y Bluetooth con 10001 y 10002 en «Preguntar siempre» y en «Permitir siempre».
3. Que la pregunta salga como aviso flotante, y a pantalla completa con el teléfono bloqueado.
4. Parar YouTube, Netflix, Spotify, Chrome y TikTok.
5. Reiniciar con un temporizador en marcha, con y sin «Inicio automático».
6. Instalar por `adb`: ¿sale el aviso de ajustes restringidos?
