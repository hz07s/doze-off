# Decisiones

| # | Decisión | Motivo |
|---|---|---|
| D1 | Kotlin nativo con Compose, no Capacitor como Daynotch | Es solo de celular y casi todo es hablar con el sistema |
| D2 | `targetSdk 28` (Android 9), `compileSdk 37.1`, `minSdk 26` (Android 8) | Desde el 29, Android no deja que una app apague el Wi-Fi; desde el 33, tampoco el Bluetooth. Se comprueba según el `targetSdk`, no según la versión del celular. **Costo:** no puede ir a Google Play, y Play Protect avisa al instalar |
| D3 | Las apps se cierran con un servicio de accesibilidad que pulsa «Forzar detención» | Desde Android 14, `killBackgroundProcesses` solo sirve para la app propia. Necesita el celular desbloqueado; si está bloqueado, se detiene el sonido y se dice en el informe |
| D4 | Mientras el temporizador corre hay un servicio en primer plano | En Android 17, sin él, cambiar el volumen no hace nada y no da error. Además evita que Xiaomi cierre la app |
| D5 | Las reglas son una máquina de estados pura (`Engine`), guardada en cada cambio | Se prueba sin celular y sobrevive a que el sistema mate el proceso |
| D6 | Nunca se actúa sin que la persona haya podido ver la pregunta, salvo que el perfil no lleve aviso. Sin permiso de notificaciones, ese perfil no empieza; si la pregunta no se pudo mostrar, no se toca nada. Si el celular despierta tarde, se pregunta de nuevo y se esperan 2 minutos; con más de 1 hora de retraso no se hace nada | Apagar cosas a alguien despierto es el peor fallo |
| D7 | Antes de tocar nada se guarda cómo estaba, y se puede devolver solo a una hora o a mano | Despertar sin Wi-Fi ni volumen sería peor que no usar la app. No se devuelve lo que la persona cambió después |
| D8 | Orden: sonido, volúmenes y ajustes, Bluetooth, Wi-Fi, apps, tiempo de pantalla, inicio, bloqueo | Apagar Bluetooth con música la mandaría al altavoz; con la pantalla apagada o bloqueada no se pueden cerrar apps |
| D9 | Datos móviles, modo avión, ubicación y ahorro de batería quedan fuera | Android no los deja cambiar a una app sin root ni permisos por cable |
| D10 | La app se llama **Dozeoff** y su identificador es `app.dozeoff` | Confirmado por el dueño el 29/12/2026. Cambiar el identificador obliga a reinstalar |
| D11 | Alargar mientras se está apagando detiene todo y devuelve lo cambiado. Las apps ya cerradas siguen cerradas | Quien responde está despierto, aunque llegue tarde |
| D12 | Nunca se cierran despertadores, la app de SMS ni las que tienen un servicio de accesibilidad activo | Forzar su detención borra sus alarmas o les quita el permiso |
| D13 | Con una llamada o una alarma sonando, se aplaza 10 minutos, hasta 6 veces | Quien habla no duerme; quien se durmió hablando no debe quedarse así toda la noche |
| D14 | Las apps de mensajería y llamadas no se cierran, salvo que se elijan a mano o se quite la opción del perfil | Una app cerrada no recibe nada hasta abrirla. Elegido por el dueño el 29/12/2026 |
