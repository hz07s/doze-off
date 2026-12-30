# Revisión de `system`

29/12/2026. Revisión independiente, solo leyendo: no se compiló ni se probó en un celular. Las líneas son las del código a las 10:55; `core` y `ui` se estaban editando.

- **Confirmado**: se sigue del código, y lo que depende de Android se leyó en AOSP (rama 17) o en su documentación.
- **Plausible**: el camino existe en el código, pero falta comprobar en un celular que ocurra.

Rutas cortas: `system/` es `system/src/main/kotlin/app/dozeoff/system/` y `core/` es `core/src/main/kotlin/app/dozeoff/core/`.

## Resumen

| # | Gravedad | Resultado | Problema |
|---|---|---|---|
| A1 | Alta | Corregido | Con No molestar activo la pregunta no se ve ni se siente, y se actúa igual |
| A2 | Alta | De `core` | Tras un reinicio o una alarma perdida, actúa sin volver a preguntar, con la persona delante |
| M1 | Media | Corregido | Una respuesta justo al llegar la hora se pierde |
| M2 | Media | Corregido | Si la persona se va a otra app o entra una llamada, igual va al inicio y bloquea |
| M3 | Media | Corregido | Sin notificaciones, sigue adelante aunque nadie vio la pregunta |
| M4 | Media | Corregido | El volumen de los audífonos Bluetooth se pierde, o se escribe en el altavoz |
| M5 | Media | Corregido | Pulsa «Forzar detención» y «Aceptar» sin comprobar de qué app o pregunta son |
| M6 | Media | Corregido | Un botón en gris se cuenta como «ya estaba cerrada» |
| M7 | Media | Corregido | Cerrar apps apaga la accesibilidad de otras apps |
| M8 | Media | Corregido | En Android 17, deshacer la bajada de volumen puede no hacer nada |
| M9 | Media | Corregido | No se detecta un despertador sonando ni una llamada sin timbre |
| M10 | Media | Corregido | La pantalla se apaga antes de cerrar las apps |
| M11 | Media | Corregido | El texto de accesibilidad dice que los nombres de las apps no se guardan, y sí se guardan |

## Alta

### A1. Con No molestar, la pregunta no se ve

> **Corregido.** La pregunta va como «alarma o temporizador», que Android deja pasar en «solo alarmas» y de fábrica en «prioridad» (`ZenModeFiltering`, rama 17); los canales piden saltarse No molestar. Además se abre `WarningActivity` desde accesibilidad y se comprueba que apareció. Si nada llega, no se actúa. No se agregó vibración aparte: la persona pidió silencio.

`system/Notices.kt:42-61` (canales) y `:73-99` (`ask`); `core/Session.kt:191-203` (`start`).

- **Escenario 1, con el perfil de fábrica.** «Dormir» termina a las 23:45 y deja No molestar en «solo alarmas» hasta las 7:00. La persona sigue despierta y pone otro temporizador a las 00:10. `start` guarda lo pendiente sin devolverlo, así que No molestar sigue puesto cuando toca preguntar.
- **Escenario 2.** La persona usa el modo Descanso o No molestar cada noche y ve una serie.
- **Qué hace Android.** En «solo alarmas» se intercepta todo lo que no sea alarma; en «prioridad», los recordatorios no pasan de fábrica (`ZenModeFiltering.shouldIntercept`). A lo interceptado se le quitan sonido y vibración, y con los valores de fábrica (`visualEffects="157"`) también el aviso flotante y la pantalla completa. Queda solo en la cortina.
- **Consecuencia.** Se cierran las apps y se apaga el Wi-Fi a alguien despierto que nunca vio la pregunta. Es el fallo que D6 llama el peor. `allowed()` dice que todo está bien.
- **Arreglo.**
  1. En `ask`, si `currentInterruptionFilter` no es `ALL`, abrir además `WarningActivity` desde el servicio de accesibilidad, que puede abrir pantallas desde segundo plano. Sin accesibilidad, contar la pregunta como no hecha (ver M3).
  2. Poner `setBypassDnd(true)` en los canales de la pregunta. Vale si hay acceso a No molestar, y solo cubre «prioridad».
  3. Vibrar aparte en ese caso, si el perfil lo pide. Falta comprobar que Android lo permita con ese filtro.

### A2. Vuelve tarde y actúa sin preguntar de nuevo

> **De `core`.** `Engine` vuelve a preguntar con 1 minuto de retraso o más (`STALE`). `system` no pregunta dos veces al abrir.

`core/Session.kt:244-255` (`tickRunning`), `system/Controller.kt:73-75` (`open`), `system/DozeoffSystem.kt:110-113` (`refreshAccess`).

`docs/avances/pruebas.md` ya lo deja como pregunta abierta para el reinicio. Lo confirmo, y hay un segundo camino.

- **Escenario 1.** Pregunta a las 22:50, fin a las 23:00. El celular se apaga a las 22:55 y se enciende a las 23:20. `BOOT_COMPLETED` llega cuando la persona ya desbloqueó, así que está despierta. `warnAt` es null y pasaron 20 minutos: `finish` en el acto.
- **Escenario 2.** Xiaomi borra la alarma o mata la app después de preguntar. A las 23:30 la persona abre Dozeoff: `onResume` envía `Tick` y se apaga todo delante de ella. `open()` hace lo mismo antes de mostrar nada.
- **Consecuencia.** Contradice D6: «si el aviso sale tarde, se esperan 2 minutos más».
- **Arreglo.** En `tickRunning`, si el perfil lleva aviso, no hay `finishingAt` y `late` es de 1 minuto o más, volver a preguntar: `asking = true`, `endAt = now + GRACE` y `Effect.Ask`. El umbral debe ser menor que `GRACE`. Para un reinicio breve, comparar además `Settings.Global.BOOT_COUNT` con el guardado. Un `finishingAt` anterior al reinicio debe tratarse igual, salvo que lo pidiera la persona con «Terminar ahora».

## Media

### M1. La respuesta justo a la hora se pierde

> **Corregido.** `Effect.Abort`: se detiene, se espera al paso a medias, se devuelve todo y se ignora el `Executed` tardío.

`system/Controller.kt:144-151`, `core/Session.kt:134-135` y `:310-311`.

- **Escenario.** La persona ve la cuenta en 1 segundo y toca «+15 min». El toque llega unas décimas después de `Began`. Solo `Cancel` detiene una ejecución que ya empezó; `Extend`, `MoveEnd` y `Start` se ignoran sin decir nada. También pasa con el botón de la notificación si aún no se redibujó.
- **Consecuencia.** Respondió, y durante más de un minuto se le apaga todo.
- **Arreglo.** Si `Extend` o `MoveEnd` llegan con `began`, llamar a `it.phone.stop()` y recordar lo pedido. Al recibir `Executed`, devolver los cambios y seguir con el nuevo final. Como mínimo, tratarlos como `Cancel`. La prueba «while acting, the buttons do nothing» fija hoy lo contrario.

### M2. La persona está despierta y aun así se bloquea la pantalla

> **Corregido.** Quien se va a otra app detiene el resto. Con una llamada o alarma no se va al inicio ni se bloquea.

`system/AppCloser.kt:106-112`, `system/AndroidPhone.kt:238-253`, `core/Executor.kt:127-129`.

- **Escenario 1.** Durante el cierre, la persona abre otra app. `AppCloser` lo nota (`personLeft`) y deja de cerrar, pero `Executor` sigue con «ir al inicio» y «bloquear».
- **Escenario 2.** Entra una llamada mientras se cierran apps. Se deja de cerrar, pero `goHome` y `lockScreen` no miran `inCall()`: se quita de delante la llamada y se apaga la pantalla mientras suena.
- **Arreglo.** Que `closeApps` avise de que la persona se fue y `StoppablePhone` quede detenido. En `goHome` y `lockScreen`, devolver `FAILED` si `inCall()`.

### M3. Si la pregunta no se puede mostrar, sigue adelante

> **Corregido.** `ask` dice si la pregunta se pudo ver, también con el canal rebajado o si Android no abre la pantalla. Si no: `Missed` con `CANNOT_ASK`, y un aviso.

`system/Notices.kt:78-83`.

- **Escenario.** La interfaz no deja empezar sin notificaciones, pero la persona las quita o apaga ese canal con el temporizador en marcha. Sin accesibilidad, Android bloquea abrir la pantalla desde segundo plano **sin lanzar un error**: `runCatching` lo da por bueno. A los 10 minutos se apaga todo.
- También pasa si baja la importancia del canal: `blocked` solo mira `IMPORTANCE_NONE`, y sin importancia alta no hay aviso flotante.
- Está anotado como límite conocido, pero incumple D6, que manda.
- **Arreglo.** Que `ask` diga si se pudo preguntar. Si no, no actuar: terminar como `Missed` con el motivo a la vista. Al menos, contarlo en el informe.

### M4. Volumen de los audífonos Bluetooth

> **Corregido.** `Change` guarda la salida. Al devolver, si el sonido sale por otra, no se escribe nada, el informe dice `OTHER_OUTPUT` y queda pendiente para devolverlo a mano con los audífonos puestos. Al deshacer la bajada de volumen tampoco se escribe: se avisa con una notificación, pero no queda pendiente. Sigue como límite que el altavoz no se baja si el perfil apaga el Bluetooth.

`core/Executor.kt:96-118` y `:133-140`, `system/AndroidPhone.kt:66` y `:106`, `system/Controller.kt:235-255`.

`getStreamVolume` y `setStreamVolume` actúan sobre la **salida del momento** (`AudioService.getDeviceForStream`). El guardado no recuerda cuál era.

- **Escenario 1, «Dormir» con audífonos.** Multimedia pasa de 10 a 0 en los audífonos y después se apaga el Bluetooth. El altavoz nunca se puso en 0: si algo vuelve a sonar, suena fuerte. A las 7:00 se lee el altavoz (8), que no es ni 10 ni 0: se toma como cambio de la persona y no se devuelve. La sesión queda como **todo devuelto**, sin aviso, y los audífonos siguen en 0.
- **Escenario 2.** El altavoz estaba en 0. A las 7:00 coincide con lo que dejó la app y se le escribe 10: el celular que estaba mudo ya no lo está.
- **Escenario 3.** Los audífonos se quedan sin batería durante la bajada. El volumen leído cambia, se da por movido por la persona y nadie devuelve el de los audífonos ni lo dice.
- `docs/avances/system.md` anota que no se puede devolver, pero no que se calla ni que se escribe en otra salida.
- **Arreglo.** Si se paró el sonido y se va a apagar el Bluetooth, devolver antes el volumen a los audífonos, apagar, y recién entonces guardar y bajar el del altavoz. Guardar el tipo de salida junto a `VOLUME_MEDIA`; si al devolver es otra, no escribir y marcar `FAILED`.

### M5. Pulsa sin comprobar de quién es la ficha ni la pregunta

> **Corregido.** Sin el nombre de la app en pantalla no se pulsa nada. La confirmación exige que la misma ventana hable de detener.

`system/AppCloser.kt:82-87`, `system/ForceStop.kt:43-57`.

- **La ficha.** Pasados 2 s sin ver el nombre de la app, pulsa igual. Escenario: la persona tenía abierta en Ajustes la ficha de su app de alarmas y Xiaomi no deja abrir la ficha pedida. Se detiene la app de alarmas, que está protegida, y pierde sus alarmas.
- **La pregunta.** `button1` o un «Aceptar» en cualquier otra ventana de Ajustes o de Seguridad de Xiaomi basta para pulsar. Solo `byPlace` exige que hable de detener. Escenario: un aviso de actualización o de permisos de Seguridad aparece encima, y se acepta. La investigación (1.3, punto 4) ya pedía exigir el título.
- «Desinstalar» y «Borrar datos» sí están bien protegidos.
- **Arreglo.** Sin el nombre en pantalla, no pulsar nunca: `FAILED`. En `confirmation`, exigir `sure` también para `byId` y `byText`, y dentro de la misma ventana que el botón.

### M6. En gris no significa cerrada

> **Corregido.** Siempre `FAILED`. Que HyperOS lo ponga en gris con la app detenida no está comprobado.

`system/AppCloser.kt:89-91`.

- **Escenario.** En AOSP el botón está **siempre** encendido si la app no tiene `FLAG_STOPPED`, salvo administradoras y restricciones (`AppButtonsPreferenceController`, líneas 568-576). `isStopped` se mira justo antes, así que llegar aquí significa que **no** está detenida: hay una restricción, o es la ficha de la app anterior porque la nueva no se abrió.
- **Consecuencia.** El informe dice `ALREADY` de una app que sigue abierta. Incumple «todo fallo se cuenta».
- **Arreglo.** Devolver `FAILED`. Si HyperOS pone el botón en gris sin `FLAG_STOPPED`, dar `ALREADY` solo ahí y con el nombre a la vista. La prueba «a button in grey» fija hoy `ALREADY`.

### M7. Cerrar una app puede quitarle permisos a la persona

> **Corregido.** Protegidas las apps con accesibilidad activa y la de SMS. El aviso en el editor le toca a `ui`.

`system/AndroidPhone.kt:198-210`.

- **Escenario.** «Dormir» cierra todas las usadas. Si entre ellas hay una con servicio de accesibilidad (gestor de contraseñas, audífonos médicos, lector), Android le **quita** la accesibilidad al detenerla (`AccessibilityManagerService.onPackagesForceStoppedLocked`). No vuelve sola, y `restore` no lo sabe.
- WhatsApp o un recordatorio de medicinas dejan de avisar hasta que se abran a mano, también después de las 7:00. No encontré que la interfaz lo diga.
- **Arreglo.** Proteger los paquetes de `getEnabledAccessibilityServiceList` y la app de SMS predeterminada. Avisar en el editor de que una app cerrada no recibe mensajes ni recordatorios hasta abrirla.

### M8. Android 17: el volumen no vuelve al extender o cancelar

> **Corregido.** Deshacer la bajada espera al servicio y lo intenta 3 veces. Queda un límite: si el proceso muere en esos segundos, el valor se pierde, porque `core` ya lo quitó de la sesión.

`system/Controller.kt:156-157`, `:249-255`.

- **Escenario.** El sistema mata la app a mitad de la bajada. La notificación de la pregunta sigue ahí y la persona toca «+15 min». El proceso arranca y deshace la bajada, pero `showProgress` solo **pide** el servicio y este puede no estar aún en primer plano. Android 17 ignora el cambio sin error. Lo mismo al volver más de una hora tarde: `Missed` deshace la bajada antes de que `settle` pida el servicio.
- **Consecuencia.** `settled` espera 1 s sin volver a escribir y sale «No se pudo devolver todo». El valor original ya se borró de la sesión: no hay otro intento.
- Terminar y devolver sí esperan (`awaitForeground`) y están bien.
- **Arreglo.** Deshacer la bajada en un trabajo aparte, como `restore`: pedir el servicio, esperarlo, escribir, y conservar el valor guardado hasta confirmarlo.

### M9. Un despertador sonando o una llamada sin timbre no se detectan

> **Corregido.** Se miran también los sonidos en curso con uso de alarma o de timbre. Una llamada que solo vibra sigue sin verse.

`system/AndroidPhone.kt:49` y `:280`, `system/Controller.kt:164-169`.

- **Confirmado.** `inCall()` solo mira `audio.mode`. Con el timbre en vibración, o silenciado por No molestar, Telecom no pone `MODE_RINGTONE` (`CallAudioModeStateMachine.tryStartRinging`, `Ringer`: el volumen de timbre es 0). Tampoco hay nada que mire si suena una alarma.
- **Escenario.** Suena el despertador de una siesta, o vibra una llamada, durante el cierre. La ventana negra tapa el aviso hasta 90 s; tocarla detiene Dozeoff, no la alarma. Después se bloquea la pantalla.
- **Plausible.** Que apps como WhatsApp tampoco se detecten mientras suenan, antes de contestar.
- **Arreglo.** Sumar `activePlaybackConfigurations` con `USAGE_ALARM` o `USAGE_NOTIFICATION_RINGTONE`: no pide permisos y conserva el uso. Tratarlo como una llamada: aplazar, y quitar la ventana. Una llamada que solo vibra seguirá sin verse.

### M10. La pantalla se puede apagar antes de cerrar las apps

> **Corregido.** La pantalla se mantiene encendida desde `Began` hasta cerrar las apps, sin encenderla si estaba apagada. `core` dejó el tiempo de pantalla para después.

`core/Executor.kt:116-118`, `system/DozeoffAccessibility.kt:123-155`.

- **Escenario.** Se duerme viendo un vídeo, que mantiene la pantalla encendida. El primer paso lo pausa y empieza a contar el tiempo de pantalla, que el perfil pudo bajar a 15 s antes de esto. Luego van Bluetooth y Wi-Fi, con hasta 12 s cada uno; en Xiaomi, el diálogo de permiso tarda unos 10. La ventana que mantiene la pantalla encendida se pone después.
- **Consecuencia.** Pantalla apagada: ninguna app se cierra y sale `LOCKED`.
- **Arreglo.** Poner la ventana, o al menos mantener la pantalla encendida, desde `Began` si está encendida y hay apps que cerrar. Dejar `SCREEN_TIMEOUT` para el final.

### M11. Lo que se dice de los nombres de las apps no es cierto

> **Corregido.** Texto corregido; fuera de un temporizador solo se recuerda la app abierta; la copia dañada se borra a los 7 días; el registro no lleva nombres.

`system/src/main/res/values/strings.xml` (`dozeoff_accessibility_description`), `core/Session.kt:52`, `system/SavedStore.kt:28`.

- El texto dice que los nombres de las apps abiertas se guardan solo en memoria mientras Dozeoff funciona. En modo «usadas», el informe los escribe en `dozeoff.json`, y siguen ahí hasta cerrar el informe, lo que no se puede hacer mientras quede algo por devolver a una hora. Si el archivo se daña, `dozeoff.json.broken` guarda una copia sin fecha de borrado.
- **Arreglo.** Corregir el texto, o guardar solo los nombres de las que fallaron. Borrar `.broken` tras unos días. Anotar apps solo con un temporizador en marcha: hoy se anota siempre (`DozeoffAccessibility.kt:41-48`).

## Baja

**Confirmadas**
- `system/SavedStore.kt:19-23` y `Controller.kt:64`: solo se atrapa `FileNotFoundException`. Otro error de lectura termina `open()`: `saved` queda en null, la app no pasa de la pantalla inicial y los eventos no se atienden. Atrapar `IOException`. **→ Corregido.**
- `system/Controller.kt:156-157`: si un efecto lanza un error (por ejemplo, al publicar la notificación), no se llega a `settle()` y no se programa ninguna alarma. Proteger cada efecto y llamar siempre a `settle()`. **→ Corregido: cada efecto va protegido y siempre se programa la alarma.**
- `core/Session.kt:301-307`: si el celular se apaga a mitad de aplicar y se enciende a las 8:00, «devolver a las 7:00» se calcula desde ahora y pasa a mañana. Calcular desde `session.since`. **→ De `core`.**
- `system/Controller.kt:299-307` y `core/Executor.kt:96-130`: si falla el guardado previo, se sigue sin nada que devolver (contra D7) y el informe no lo dice. Un ajuste ilegible al mirar y legible al aplicar tampoco se devuelve. Tocar solo lo que esté en `changes`. Igual si `write` falla por falta de espacio: solo queda en el registro. **→ Corregido: solo se toca lo guardado, y si no se puede mirar no se empieza. Límite: sin espacio en disco se sigue, con el guardado solo en memoria.**
- `core/Executor.kt:133-140` con `system/Rules.kt:8-15`: devolver a las 7:00 durante una llamada falla si toca un No molestar que no sea «todo» o bajar un volumen, y no se reintenta. Aplazar la devolución como el final. **→ Corregido: se reintenta cada 30 s hasta que acabe la llamada o la alarma. A mano se hace en el acto.**
- `system/AppCloser.kt:116`: tras `uncover()` la ventana no vuelve para las siguientes apps: fichas claras a la vista y pantalla sin mantener encendida. **→ Corregido: `uncover` se quitó. En AOSP la ventana propia no tapa las de debajo.**
- `system/AndroidPhone.kt:209`: solo se protege la dueña de la próxima alarma, y solo si dio `showIntent`, que puede ser null. **→ Límite: sin `showIntent` Android no dice de quién es. Los relojes se protegen además por lo que saben hacer.**
- Timbre en silencio total: se lee 0 y al devolver 0 queda en vibración. Un perfil con timbre mayor que 0 hace sonar un celular que estaba en vibración. **→ Límite: devolver el silencio total exige `setRingerMode`, que también mueve No molestar. Lo de subir el timbre es lo que pide el perfil.**
- Sin Direct Boot: si el celular se reinicia solo de madrugada, nada se devuelve hasta el primer desbloqueo. Es razonable; anotarlo como límite. **→ Límite, anotado.**

**Plausibles**
- La ventana negra no tiene un tope propio. `giveUp` no se mira mientras se recorre la ficha (`DozeoffAccessibility.kt:208-217`), y si Ajustes se cuelga cada consulta puede tardar segundos. Poner un temporizador en el hilo principal que la quite a los 100 s. **→ Corregido: se quita sola a los 100 s.**
- `Controller.kt:240`: algunos audífonos devuelven el volumen redondeado un paso, y la bajada se daría por movida por la persona. Tolerar un paso. **→ Descartado: el volumen se vuelve a leer después de cada escritura, así que el redondeo ya cuenta. Tolerar un paso pelearía con quien lo sube un punto.**
- `DozeoffAccessibility.kt:88-92`: leer ventanas en el hilo principal puede congelar la app si Ajustes no responde. Leerlas fuera. **→ Corregido.**

## Revisado y correcto

- **Cola del `Controller`.** Los trabajos largos esperan a la cola y nunca al revés: no encontré bloqueos mutuos. `Began` y `abandon` se deciden en la misma cola, así que extender mientras se mira el celular gana.
- **Eventos repetidos.** Dos `Tick` seguidos (alarma y reloj interno) no ejecutan dos veces: lo evitan `execution`, `finishingAt` y `restoringAt`.
- **Muerte del proceso.** Lo que había antes se guarda antes de tocar nada; al volver, la ejecución se cierra como interrumpida y se puede devolver.
- **Wakelock.** Sin conteo y siempre con límite; se suelta en `settle()`. Soltarlo dos veces no da error.
- **Servicio.** `startForeground` se llama siempre y lo primero, también sin nada que mostrar. El cruce entre irse y volver a empezar está bien resuelto. Con `targetSdk 28` se puede iniciar desde la alarma y tras reiniciar.
- **Receptores.** `goAsync` con 9 s, por debajo del límite de 10; solo esperan a que el evento quede guardado.
- **Alarmas.** Con 28 no hace falta permiso de alarmas exactas. `KeeperJob` cubre las borradas.
- **`PendingIntent`.** Todos inmutables. Ningún código choca: cambia la acción, y al extender, los minutos.
- **Otras apps.** Solo `MainActivity` está exportada, y no lee datos del `Intent`: nadie de fuera puede iniciar, extender ni cerrar.
- **Android 17.** Para `targetSdk` menor que 37 basta un servicio en primer plano ([documentación](https://developer.android.com/about/versions/17/changes/bg-audio), `HardeningEnforcer`). Terminar y devolver lo esperan. La excepción es M8.
- **Desinstalar y borrar datos.** Nunca se pulsan por posición ni por identificador compartido.
- **Sonido.** Foco permanente y tecla `PAUSE`, nunca `PLAY_PAUSE`: lo que respeta el foco no se reanuda.
- **No molestar.** Se devuelve antes que los volúmenes, y no se quita si la persona lo cambió.
- **Cambio de hora.** `waiting` aguanta un reloj que retrocede; el receptor vuelve a programar.
- **Accesibilidad apagada a la mitad.** Android quita la ventana, `hideCover` aguanta el error y se deja de insistir tras dos fichas.
- **Copias de seguridad.** El estado está en `noBackupFilesDir`.

## Sin comprobar

- Nada se probó en HyperOS ni en un celular; no compilé ni corrí las pruebas.
- Que WhatsApp y otras apps de llamadas se detecten mientras suenan.
- Si la vibración directa pasa con «solo alarmas» (A1, punto 3).
