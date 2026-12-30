# Interfaz (`ui`)

29 de diciembre de 2026. Compila y pasan las pruebas de la JVM. **Nada se ha visto todavía en un celular.**

## Hecho
- `DozeoffRoot(dozeoff, onTestWarning)` y `WarningScreen(dozeoff, onClose)`: lo único que usa `app`.
- Tema con los tokens de Daynotch (Sillar, Basalto, Obsidiana), letra Archivo (OFL) e iconos Lucide (ISC), con sus licencias en Acerca de.
- Pantallas: inicio, en marcha, terminando, informe, no se apagó nada, perfiles y editor, permisos, ajustes, acerca de y bienvenida. La pregunta siempre es oscura.
- Textos y resúmenes en funciones puras (`text/`), con pruebas.
- **Notificaciones**: si faltan y el perfil pregunta antes, no se puede empezar. En lugar de «Empezar» sale «Permitir notificaciones» y el motivo. Los demás permisos solo avisan.
- **No se apagó nada**: un texto por cada causa, y con `CANNOT_ASK` el botón para permitir las notificaciones.
- **Terminando**: «Seguir 15 min más» y «Detener».
- Vistas previas en los tres temas: `ui/src/debug/kotlin/app/dozeoff/ui/Previews.kt`, con `FakeDozeoff`.
- **Mensajería (D14)**: «Dejar abiertas las de mensajes» en el editor, con las opciones de cerrar la que esté en pantalla o las que usaste.
- **Siesta**: si la hora de devolver queda a 12 horas o más del final, lo avisa y dice el día («mañana a las 7:00»).
- **Lo que el celular no tiene** (`Dozeoff.unsupported`): sale como no disponible, con el motivo, y el resumen no lo promete.
- **Icono**: luna sobre una línea coral. Es el mismo dibujo en el iniciador, el icono de un color, el arranque, la bienvenida (`brand_moon`) y la notificación (`dozeoff_ic_notice`, en `system`).

## Compatibilidad
- `minSdk 26` en `ui` y `app`. Por debajo de Android 8.1, la pregunta sale sobre el bloqueo con banderas de ventana.
- Los textos están solo en español. `speakSpanish` pone en español los plurales, las cifras y la dirección de la pantalla, aunque el celular esté en otro idioma; conserva la región y el tamaño de letra.
- Dos columnas en horizontal y en tabletas echadas; en el resto, una columna de 600 dp como máximo.
- Los botones de abajo ocupan como máximo el 55 % del alto. Desde ahí se desplazan, para pantallas muy bajas con letra grande.
- `app/src/test`: abre las dos pantallas reales con Android 8, 8.1, 9, 13 y 16, en árabe y con letra grande.

## Capturas
`scripts/gradle.sh :ui:testDebugUnitTest -Pcaptures` dibuja las pantallas en `ui/build/captures`:

| Carpeta | Qué es |
|---|---|
| `dark`, `light`, `black` | Celular normal, Android 15 |
| `small`, `lying` | 320 × 568 dp con letra al 200 %, y en horizontal |
| `tiny` | 320 × 480 dp con letra al 200 %, Android 8 |
| `oldest` | 360 × 592 dp, Android 8 |
| `split` | Pantalla dividida, 393 × 380 dp |
| `unfolded`, `tablet`, `tablet-lying` | Plegable y tableta de 10 pulgadas |
| `arabic` | Celular en árabe |

Hojas y menús salen sin sombra: es de la captura.

## Falta en el contrato (`core`)
- Una marca de informe leído. `Finished` con algo por devolver sigue ahí tras `dismiss()`, y la interfaz guarda lo leído en sus propias preferencias (`dozeoff_ui`).
- `dismiss()` con devolución solo a mano olvida lo que se podía devolver. La interfaz evita llamarlo en ese caso.

## Mirar en un celular
- La rueda: tacto, velocidad y vibración. Arrastrar para ordenar perfiles.
- TalkBack: la cuenta regresiva no debe hablar sola.
- La pregunta sobre la pantalla bloqueada y el brillo de noche.
- Hojas con el teclado abierto, sobre todo en Android 8 a 10; barras del sistema y gesto de volver.
- Iconos de las apps, letra en Android 8 y 9, y sombras del tema claro.
