# Avance de `system`

29/12/2026. Compila y pasan las pruebas de la JVM. **Nada se ha probado todavía en un celular.**

## Hecho
- `Controller`: una sola cola de eventos. Guarda, ejecuta los efectos, programa la alarma y lleva la bajada de volumen. Lo largo (terminar, devolver) va aparte y contesta por la misma cola.
- `SavedStore`: un JSON que se reemplaza entero. Si está roto, se guarda como `dozeoff.json.broken` y se empieza de fábrica. No entra en las copias de seguridad.
- `AndroidHost`, `TimerService`, `Notices`, `Receivers`, `KeeperJob`: alarma exacta, servicio en primer plano, cuenta regresiva, pregunta, reinicio y cambio de hora. `KeeperJob` revisa cada 30 min, solo si hay una alarma pendiente.
- `AndroidPhone`: Wi-Fi, Bluetooth, sincronización, No molestar, volúmenes, brillo, pantalla, sonido, inicio y bloqueo. Cada cambio se vuelve a leer antes de darlo por hecho.
- `DozeoffAccessibility` + `AppCloser` + `ForceStop` + `Rules`: cerrar apps. Las decisiones no dependen de Android y tienen pruebas.
- `Accesses`, `BrandGuide`: accesos y pasos por marca.

## Comportamientos que conviene saber
- **Llamada o despertador al llegar la hora**: se aplaza 10 min y se vuelve a preguntar, hasta 6 veces. Después sigue, pero lo que cortaría o silenciaría la llamada, ir al inicio y bloquear salen como `FAILED`. Los minutos aplazados cuentan en `extended`. Devolver también espera, si estropearía la llamada.
- **La pregunta**: con No molestar o un canal rebajado se abre además la pantalla de aviso, desde accesibilidad. Si nadie pudo verla, no se hace nada y se avisa.
- **Responder mientras se aplica**: se detiene, se devuelve lo cambiado y el temporizador sigue. Las apps ya cerradas quedan cerradas.
- **Irse a otra app durante el cierre**: se detiene todo lo que falta, también el bloqueo.
- **Cancelar mientras se aplica**: lo que falta queda como `FAILED` y se puede devolver lo hecho.
- **Bajada de volumen**: si la persona mueve el volumen, la bajada se detiene y se respeta el suyo.
- **Cerrar apps**: se tapa la pantalla con una ventana negra; tocarla lo detiene. Tope de 8 s por app y 90 s en total. Si dos fichas seguidas no se abren, no se insiste.
- **Nunca se pulsa por la posición** el botón de la ficha: al lado está «Desinstalar». Debe decir «Forzar detención». La posición solo ayuda en la confirmación.
- **Tampoco se cierran** las apps con accesibilidad activa ni la de SMS. Si se eligió una a mano, el informe lo dice (`PROTECTED`).
- **Mensajería y llamadas** (`Messaging.kt`): no se cierran en los modos automáticos, salvo que se quite la opción.
- **Audífonos**: cada salida tiene su volumen y se guarda cuál era. Nunca se escribe el de una en otra.
- **Lo que el celular no tiene** sale como `UNSUPPORTED`, y `Dozeoff.unsupported` lo dice antes. Bloquear necesita Android 9.
- **Los relojes despertadores nunca se cierran**, ni eligiéndolos: detenerlos borra sus alarmas. Tampoco la app dueña de la próxima alarma.
- **Pantalla apagada o bloqueada**: no se enciende para cerrar apps; el informe dice `LOCKED`.
- **Permiso de notificaciones**: los canales se crean al pedirlo o al iniciar, porque Android 13+ pregunta en ese momento y solo una vez.

## Compatibilidad
Desde Android 8.0 (`minSdk 26`). Por versión y por marca, en [compatibilidad.md](../compatibilidad.md). `:system:lintDebug` no da avisos.

## Contrato (`core`)
Pendiente de decidir:
1. Falta un `Access` para los permisos propios de Xiaomi (abrir ventanas en segundo plano, Wi-Fi, Bluetooth). Por ahora van en `brandGuide()`, y `AUTOSTART` pasa a `GRANTED` cuando están todos.
2. Agregar `testWarning(alert)` a `Dozeoff`: ya existe en `DozeoffSystem`.
3. `Dnd.SILENCE` calla el despertador: la interfaz debe advertirlo.

Se acordó con `core`:
- No tocar un modo No molestar igual o más estricto lo resuelve `Executor`, no `system`.
- Lo que no se pudo devolver queda en `restoreReport`; además `system` avisa con una notificación.

## Límites conocidos
- El volumen de los audífonos solo se devuelve con ellos puestos: si no, sale `OTHER_OUTPUT` y queda pendiente. Si el perfil apaga el Bluetooth, el altavoz se queda con el volumen que tenía.
- La misma app en el perfil personal y en el de trabajo (o clonada): solo se cierra la personal, y el informe dice que se cerró.
- En muchos celulares timbre, sistema y notificaciones van unidos: si el perfil pide valores distintos, gana el último.
- Con la Protección avanzada de Android 17 no hay accesibilidad: no se cierran apps, ni se va al inicio, ni se bloquea.
- El historial de apps abiertas está en memoria: si el proceso muere, `USED` solo ve lo posterior.
- Si No molestar lo tenía puesto una regla de la persona, al devolverlo queda puesto a mano. Quitar No molestar también apaga las reglas activas en ese momento.
- Si se cambia la hora del reloj a mano, el final se mueve con ella: `core` guarda horas, no duraciones.
- Android 15+ puede encender solo el Bluetooth a las 5:00.
- La pantalla de aviso, al abrirse sobre un video, lo pausa. Se mantiene encendida para poder cerrar las apps después.
- Una llamada que solo vibra no se detecta.
- Sin Direct Boot: si el celular se reinicia de madrugada, nada se devuelve hasta el primer desbloqueo.
- Con el almacenamiento lleno, el guardado queda solo en memoria.
- Un timbre en silencio total puede volver como vibración.

## Solo se puede comprobar en un celular
- Botón y diálogo de «Forzar detención» en HyperOS, y si la ventana negra permite leer los ajustes debajo y abrir fichas sin el permiso 10021.
- Que la pregunta se vea con la pantalla bloqueada, y que vibración y sonido no despierten.
- Xiaomi, sin confirmar en la investigación: que los permisos 10001, 10002, 10008, 10020 y 10021 se lean bien; que «Permitir siempre» quite el diálogo al apagar Wi-Fi y Bluetooth; el encendido de la mañana; que las notificaciones flotantes vengan apagadas; que la alarma llegue sin «Inicio automático»; que se abran las pantallas de la guía.
- Ajustes restringidos: que no salgan con `adb install`, y dónde está la opción en HyperOS. Los nombres de los menús de Huawei, Oppo, Vivo y Samsung vienen de Daynotch, sin comprobar aquí.
- Alarmas y servicio una noche entera, con la pantalla apagada, y tras reiniciar.
- Diálogo de notificaciones de Android 13+ al crear el primer canal.
- Que YouTube, Netflix, Spotify y TikTok no se reanuden solos.
- Volúmenes al salir de No molestar.
- La pregunta con No molestar en cada modo, con y sin accesibilidad.
- Que WhatsApp se detecte mientras suena, antes de contestar.

## Siguiente
- Probar en el celular y ajustar textos, identificadores y tiempos.
