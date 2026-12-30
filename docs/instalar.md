# Instalar Dozeoff en un celular

Sirve para Android 8 o posterior. El archivo es `app/build/outputs/apk/release/app-release.apk`.

## Por cable (recomendado)
Así Play Protect no suele bloquear la instalación.

1. En el celular: Ajustes → Acerca del teléfono → toca 7 veces el número de compilación (en Xiaomi, la versión de MIUI o HyperOS).
2. En Opciones de desarrollador, activa **Depuración por USB**. En Xiaomi activa también **Instalar vía USB**, que pide una cuenta Mi.
3. Conecta el cable y acepta el mensaje del celular.
4. En PowerShell, desde la carpeta del proyecto:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\release\app-release.apk
```

## Pasando el archivo
Envíalo al celular y ábrelo. Android pide permitir instalar desde esa app, y Play Protect puede avisar que es para una versión antigua de Android. Es a propósito: solo así puede apagar el Wi-Fi y el Bluetooth.

En Android 13 o posterior, si **Accesibilidad** sale en gris: Ajustes → Apps → Dozeoff → menú de tres puntos → **Permitir ajustes restringidos** (o «configuración restringida»). El menú aparece después de intentar activarla una vez.

## La primera vez
1. Abre Dozeoff → Ajustes → **Permisos** y concede los que falten. La pantalla dice para qué es cada uno.
2. Sigue los pasos de tu marca que salen abajo, sobre todo **Inicio automático** en Xiaomi.
3. Toca **Probar aviso** con otra app abierta. Si no aparece encima, activa las notificaciones flotantes.

## Primera prueba, de día (5 minutos)
1. Edita «Dormir»: pregunta 1 minuto antes, sin tocar lo demás.
2. Pon 3 minutos, toca Empezar y abre YouTube con un video.
3. A los 2 minutos debe salir la pregunta. No respondas.
4. Al terminar: el sonido para, se cierra YouTube, se apagan Wi-Fi y Bluetooth, y se bloquea la pantalla.
5. Abre Dozeoff: el informe dice qué se hizo y qué no. Toca **Dejar como estaba** y revisa que todo vuelva.

Repite respondiendo «+15 min» y luego una noche completa. Los casos detallados están en `pruebas/plan-de-pruebas.md`.

## Actualizar
Instala el nuevo APK encima: se conservan los perfiles. Solo funciona si está firmado con la misma clave. **Guarda una copia de la clave** fuera del proyecto: sin ella habría que desinstalar para actualizar. Para firmar en otra PC, copia ahí la clave y crea `keystore.properties` con `storeFile`, `storePassword`, `keyAlias` y `keyPassword`. Sin ese archivo, el APK se firma con la clave de depuración de esa PC.
