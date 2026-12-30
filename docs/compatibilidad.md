# Compatibilidad

29/12/2026. Android 8.0 (API 26) a 17 (API 37).

**Nada de esto se ha probado en un celular.** En emulador pasan Android 8.0, 13 y 17 ([avances/emulador.md](avances/emulador.md)). Cada dato lleva su origen:
- **Fuente**: leído en el código de Android, en el de la marca o en la documentación (detalle y enlaces en [investigacion/android.md](investigacion/android.md)).
- **Esperado**: conclusión propia o dato de otras apps. Hay que comprobarlo.

En todos los casos, lo que no se puede hacer sale en el informe de la noche. Nada se da por hecho sin volver a leerlo del celular.

## Por versión

| Función | 8.0 y 8.1 | 9 | 10 a 12 | 13 y 14 | 15 y 16 | 17 |
|---|---|---|---|---|---|---|
| Wi-Fi | Sí | Sí | Sí, por `targetSdk 28` | Sí. Al **encender**, la marca puede pedir confirmación | Igual | Igual |
| Bluetooth | Sí | Sí | Sí | Sí, por `targetSdk 28` | Sí. Puede encenderse solo a las 5:00 | Igual |
| No molestar | Sí. Las alarmas siempre pasan en modo prioridad | Sí | Sí | Sí | Sí, cambia el modo global | Igual |
| Volúmenes | Sí | Sí. La alarma no baja de 1 | Igual | Igual | Igual | Solo con el servicio a la vista, y lo está |
| Brillo y tiempo de pantalla | Sí | Sí | Sí | Sí | Sí | Sí |
| Detener el sonido | Depende de que la app obedezca | Igual | Desde la 12, el sistema calla a la que pierde el foco | Igual | Igual | Igual, con el servicio a la vista |
| Cerrar apps | Sí, con accesibilidad y desbloqueado | Igual | Igual | Igual. Hay que permitir antes los ajustes restringidos | Igual | Igual. No con la Protección avanzada |
| Ir al inicio | Sí, con accesibilidad | Igual | Igual | Igual | Igual | Igual. No con la Protección avanzada |
| **Bloquear la pantalla** | **No existe** (`UNSUPPORTED`) | Sí, con accesibilidad | Igual | Igual | Igual | Igual. No con la Protección avanzada |
| Saber dónde sale el sonido | Por lo que está conectado | Igual | Igual | Se pregunta al sistema | Igual | Igual |
| Permiso de notificaciones | No hace falta | No hace falta | No hace falta | Pregunta una sola vez | Igual | Igual |
| Alarma exacta y servicio | Sí | Sí | Sí, sin permisos extra | Igual | Igual | Igual |

Origen: **fuente** para Android 13 a 17. Para 8 a 12, la existencia de cada función viene de la documentación y de `lint`, que no encuentra llamadas sin proteger; el comportamiento es **esperado**.

Motivos:
- Bloquear usa `GLOBAL_ACTION_LOCK_SCREEN`, que llegó con Android 9. La alternativa era ser administradora del dispositivo: un permiso demasiado grande para esto, y complica desinstalar.
- Todo depende de `targetSdk 28` (D2). Subirlo rompe Wi-Fi, Bluetooth y No molestar.

## Por marca

«Botón» es el de «Forzar detención». En todas se busca por el texto que da la app de ajustes de ese celular, en su idioma; nunca por el identificador solo.

| Marca | En fuentes | Solo esperado |
|---|---|---|
| Pixel y Android puro | Botón y diálogo, de la 9 a la 17. En los Pixel desde la 13 no hay identificadores, solo texto | Textos en Android 8 |
| Xiaomi, Redmi, POCO (MIUI, HyperOS 1 a 4) | Nombres del botón y del diálogo en español. Permisos propios: 10001 Wi-Fi, 10002 Bluetooth, 10008 inicio automático, 10020 pantalla de bloqueo, 10021 abrir ventanas | Que la ventana negra evite el permiso 10021. Que «Permitir siempre» quite el diálogo de Wi-Fi |
| Xiaomi con Android puro (Mi A1 a A3, sistemas instalados a mano) | — | Se detecta porque no tiene la app Seguridad: no se piden permisos que no existen |
| Samsung (One UI) | — | Botón `button4` desde Android 15, según otra app. «Apps que nunca se suspenden» |
| Motorola | — | Ajustes casi iguales a los de Android puro; sin guía propia |
| Oppo, Realme, OnePlus (ColorOS) | — | Botón `middle_button`, según otra app. Pantalla y nombre del inicio automático |
| Vivo, iQOO | — | Pantalla y nombre del inicio automático |
| Huawei, Honor | — | Pantalla y nombre de «Inicio de aplicaciones» |
| Tecno, Infinix, itel | — | Inicio automático en Phone Master: la pantalla sale de código de otros desarrolladores |

Si una pantalla de la guía no existe, se prueba la siguiente, luego la información de la app y al final Ajustes. Si tampoco, un mensaje lo dice.

## Otras diferencias

| Caso | Qué pasa |
|---|---|
| Otro idioma | «Forzar detención» se lee en el idioma del celular. De respaldo hay textos en español, inglés y portugués, y algunos en francés, alemán e italiano. La app y su guía están solo en español |
| Pantalla dividida y video flotante | Cuentan todas las apps a la vista |
| Tabletas y plegables | Se exige que el nombre de la app y su botón estén en Ajustes, y que la confirmación sea una ventana aparte. Esperado: dos paneles sin problemas |
| Gestos o botones | Da igual: ir al inicio es una orden del sistema |
| Perfil de trabajo y apps clonadas | Solo se cierran las del perfil principal. **Límite:** si la misma app está en los dos y se usó la copia, se cierra la principal y el informe dice que se cerró |
| Sin Bluetooth o Wi-Fi | `UNSUPPORTED`; la interfaz lo sabe antes por `Dozeoff.unsupported` |
| Sin vibrador | `Feature.VIBRATION`: la pregunta sale, pero sin vibrar |
| Sin telefonía | Las consultas de teléfono y SMS no devuelven nada y se sigue |
| Volumen fijo (televisores, algunas computadoras) | `Feature.VOLUME` y `UNSUPPORTED` |
| Volúmenes unidos | Timbre, notificaciones y sistema suelen ir juntos: gana el último, y se guarda cómo quedó cada uno |
| Escala de brillo | Android usa de 1 a 255. Hay reportes de Xiaomi antiguos con hasta 4095. Se usa la escala larga si el brillo actual pasa de 255, o si la marca la declara en Android 11 o anterior. En la duda, la corta: es mejor quedarse oscuro que encender la pantalla al máximo de noche |
| Audífonos | Cada salida tiene su volumen. El guardado recuerda cuál era; si al devolver el sonido sale por otra, no se escribe nada (`OTHER_OUTPUT`) y queda pendiente para devolverlo a mano con los audífonos puestos |
| Audífonos y Bluetooth apagado en el mismo perfil | **Límite:** el volumen se baja en los audífonos, no en el altavoz. Si algo vuelve a sonar por el altavoz, lo hace al volumen que tenía |
| Páginas de memoria de 16 KB | `system` no tiene código nativo. El APK sí lleva una biblioteca pequeña de Compose (`libandroidx.graphics.path.so`): comprobado en el APK final del 29/12/2026 que está alineada a 16 KB |

## Apps de mensajería (D14)

Con «En pantalla» y «Usadas» no se cierran, salvo que se quite la opción. Son una lista propia (WhatsApp, Telegram y variantes, Signal, Messenger, Discord, Teams, Slack, Viber, LINE, WeChat, KakaoTalk, Google Messages, Chat y Meet, Zoom, entre otras) más las que el celular ofrece para enviar un SMS. Instagram no está, a propósito. Una app rara puede faltar en la lista: se agrega a «No cerrar nunca».

## Comprobar primero en un celular

1. Cerrar una app: en Xiaomi con y sin el permiso 10021; en Samsung y Oppo, que se encuentre el botón.
2. Con un PIN puesto, que la pregunta se vea y se pueda responder con la pantalla bloqueada.
3. Bajar el brillo al 30 % en un Xiaomi y mirar si de verdad es bajo.
4. Terminar con audífonos Bluetooth y devolver sin ellos y con ellos.
5. En un celular en portugués, cerrar una app.
