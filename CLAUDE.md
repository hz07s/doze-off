# Dozeoff

App de Android para quien se duerme con el celular encendido. Se pone un tiempo o una hora y, al llegar, cierra apps, apaga Wi-Fi y Bluetooth, silencia, bloquea la pantalla, etc., según el perfil. Antes pregunta: si nadie responde, sigue adelante.

## Antes de trabajar
- `docs/decisiones.md` manda. Si algo resulta inviable, anota ahí el cambio.
- `docs/estado.md`: avance y pendientes. `docs/avances/`: notas de cada parte.

## Módulos
- `core`: Kotlin puro, sin Android. Perfiles, `Engine` (reglas del temporizador), `Executor` (orden de los pasos) y el contrato `Dozeoff` entre interfaz y sistema.
- `system`: lo que habla con Android. Implementa `Device` y `Dozeoff`: servicio, alarmas, avisos, accesibilidad, guardado.
- `ui`: Compose. Solo conoce el contrato `Dozeoff`; no importa `system`.
- `app`: une todo. Actividades, manifiesto, icono, firma.

## Reglas
- Código, comentarios y commits en inglés; interfaz y `docs/` en español, con «tú». Textos de la interfaz en `strings.xml`. Sin emojis.
- El tiempo actual siempre entra como parámetro en `core`; nunca `System.currentTimeMillis()` ahí.
- La alarma del despertador no se toca salvo que el perfil lo pida.
- Todo fallo se cuenta en el informe; nada falla en silencio.
- Lo que es gusto o costumbre se puede ajustar, con un buen valor de fábrica.
- `targetSdk 28` es a propósito (D2). No subirlo.
- No hacer commit ni push si el usuario no lo pide. Sin atribución a Claude.

## Comandos (Git Bash)
- `scripts/gradle.sh :core:test`: siempre con este script, que evita dos compilaciones a la vez.
- `scripts/gradle.sh :app:assembleDebug` y `:app:assembleRelease`
