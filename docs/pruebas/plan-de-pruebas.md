# Plan de pruebas

## 1. Qué se prueba y qué no

Dozeoff apaga cosas del celular mientras la persona duerme. Lo que más importa no es que «cierre apps», sino tres promesas:

1. No actúa sobre alguien despierto sin preguntarle (D6).
2. Al día siguiente el celular está como lo dejó (D7).
3. Si algo no se pudo hacer, lo dice (reglas de `CLAUDE.md`).

**Dentro:** reglas del temporizador, orden de los pasos, devolución de ajustes, guardado, permisos que se piden, servicio y alarmas en Android, e interfaz.

**Fuera:** datos móviles, modo avión, ubicación y ahorro de batería (D9), Google Play (D2), tabletas, y celulares sin Android 9 o superior.

## 2. Riesgos

Probabilidad e impacto de 1 a 5. El orden de prueba sale de multiplicarlos. La probabilidad es una estimación, no una medida: se corrige con lo que se vea en el Redmi 12.

| # | Riesgo | Prob. | Impacto | Total | Cómo se cubre |
|---|---|---|---|---|---|
| R1 | HyperOS cierra la app y el temporizador no llega al final | 4 | 5 | 20 | Reglas ante muerte del proceso en JVM; de verdad, solo en el Redmi 12 (M-07 a M-10) |
| R2 | Apaga cosas a alguien despierto | 3 | 5 | 15 | `WarningTest`, `AbortTest`, prueba aleatoria, M-02 a M-05, M-24 y M-25 |
| R3 | Amanece sin Wi-Fi o sin volumen, o se pierde el valor original | 3 | 5 | 15 | `RestoreTest`, `InterruptionTest`, prueba aleatoria, M-11 a M-15 |
| R4 | El servicio de accesibilidad no encuentra «Forzar detención» en HyperOS (otro texto u otro lugar) | 4 | 3 | 12 | Solo se puede ver en el celular: M-16 a M-18 |
| R5 | No suena el despertador | 2 | 5 | 10 | `ExecutorTest`, M-06 |
| R6 | Un permiso se pierde y nadie se entera | 3 | 3 | 9 | Informe de fallos en JVM, M-19 y M-20 |
| R7 | El volumen da un salto y despierta a la persona | 2 | 4 | 8 | `FadeTest`, M-13 y M-14 |
| R8 | La app se despierta sin parar y gasta batería | 2 | 4 | 8 | Comprobación de bucle en `Night` (la usan todas las pruebas), M-21 |
| R9 | Una versión nueva no entiende los perfiles guardados | 2 | 4 | 8 | `SerializationTest`, M-22 |
| R10 | Cambio de hora, medianoche o zona horaria | 1 | 4 | 4 | `TimesTest`, M-23 |

## 3. Niveles

| Nivel | Qué responde | Herramienta | Por qué ahí |
|---|---|---|---|
| JVM (`core`) | ¿Las reglas son correctas? | JUnit4 y un celular falso (`FakePhone`) | Una noche entera se prueba en milisegundos y se puede «matar» la app en cualquier punto |
| JVM, aleatoria | ¿Hay alguna combinación que nadie pensó? | `RandomNightsTest`, sin librerías | Los fallos de estados salen de secuencias largas |
| Emulador | ¿Se habla bien con Android? Avisos, alarmas, volumen, reinicio | Pruebas instrumentadas y UI Automator | Es repetible y permite varias versiones de Android |
| Celular real | ¿Funciona en HyperOS, de noche y con la pantalla bloqueada? | Casos manuales de la sección 6 | El emulador no tiene el ahorro de batería de Xiaomi ni sus pantallas de ajustes |

El reloj siempre entra como parámetro en `core`. Por eso se prueba una noche de 9 horas, o el día que tiene 25, sin esperar.

### Cómo funciona la prueba aleatoria
Cada semilla es una vida corta: una persona que inicia, amplía (también cuando ya se está apagando todo), cancela y mueve ajustes; un celular al que le fallan órdenes; y una marca que mata la app. En cada paso se comprueba que:

- no se ordena actuar sin haber preguntado, con al menos 30 segundos para responder (salvo «Terminar ahora» o un perfil sin aviso);
- no se actúa con una hora o más de retraso, ni con una pregunta hecha hace tiempo;
- cada temporizador actúa una vez como máximo;
- la app no pide despertarse en el mismo instante una y otra vez;
- el estado guardado y vuelto a leer es el mismo.

Al final, con todo funcionando de nuevo, ningún temporizador sigue vivo y **cada ajuste tiene el último valor que eligió la persona**.

Si falla, imprime la semilla y el diario de esa noche. Para repetirla sola, en Git Bash: `NIGHT_SEED=139 scripts/gradle.sh :core:test --rerun`. Con `NIGHT_COUNT` se cambia cuántas noches se prueban (5000 de fábrica).

La prueba también cuenta en cuántas noches se llegó a cada situación difícil y falla si alguna casi no aparece. Sin eso, podría pasar siempre por no probar nada.

**Límite aceptado:** si el proceso muere a mitad de la ejecución y el celular no deja bajar un volumen al valor pedido (la alarma suele quedarse en 1), `core` por sí solo cree que ese valor lo puso la persona. En la app, `system` corrige antes el valor esperado (`reachable`), y la prueba hace lo mismo. Tampoco se puede distinguir a la persona si elige justo un valor que puso la app; la prueba no genera ese caso.

### Quién prueba las pruebas
Con las reglas copiadas aparte, se rompe una a propósito y se mira si alguna prueba falla. Si ninguna falla, falta un caso. Los resultados están en `docs/avances/pruebas.md`.

## 4. Criterios

- **Entrada:** compila y las pruebas de `core` pasan.
- **Salida para la 1.0:** cero fallos abiertos en R1, R2, R3 y R5; los casos manuales de prioridad alta ejecutados en el Redmi 12 durante tres noches; y todo fallo conocido, escrito en `docs/estado.md`.
- **Un fallo se corrige así:** primero una prueba que falla, después el arreglo. La prueba se queda.

## 5. Matriz de trazabilidad

«Auto» es el archivo de pruebas en `core/src/test/kotlin/app/dozeoff/core/`. Entre paréntesis, el caso más representativo.

| Req. | Requisito | Origen | Auto | Manual |
|---|---|---|---|---|
| RF-01 | Terminar pasado un tiempo o a una hora | Pedido | `TimesTest` (`an hour that passed is tomorrow`) | M-01, M-23 |
| RF-02 | Preguntar antes; sin respuesta, seguir | Pedido, D6 | `WarningTest` (`asks ten minutes before and acts at the end if nobody answers`) | M-01, M-02 |
| RF-03 | Ampliar el plazo desde el aviso, y volver a preguntar | Pedido | `WarningTest` (`an extension shorter than the notice also asks again`) | M-03 |
| RF-04 | Aviso tarde: 2 minutos más. Una hora tarde: nada | D6 | `WarningTest` (`if the phone wakes up after the end, it asks before acting`), `InterruptionTest` (`an hour late nothing is touched`) | M-08, M-09 |
| RF-17 | Si se enciende o despierta 1 minuto o más después del final, vuelve a preguntar | D6, revisión A2 | `WarningTest` (`turned on again after the end, it asks once more although it had already asked`) | M-08 |
| RF-18 | Si la pregunta no se pudo mostrar, no se toca nada | D6, revisión M3 | `WarningTest` (`a question that could not be shown means not acting`) | M-24 |
| RF-19 | Ampliar cuando ya se está apagando: se deshace y sigue el temporizador | D6, revisión M1 | `AbortTest` | M-25 |
| RF-20 | Respetar un No molestar igual o más estricto | Investigación, D7 | `ExecutorTest` (`a filter as strict or stricter is respected`) | M-26 |
| RF-05 | Cancelar o terminar ahora | Pedido | `WarningTest` (`cancelling touches nothing`, `finish now does not ask`) | M-04, M-05 |
| RF-06 | Sobrevivir a que maten el proceso | D5 | `InterruptionTest`, `SerializationTest`, `RandomNightsTest` | M-07, M-08, M-10 |
| RF-07 | Devolver todo a una hora, pasado un tiempo o a mano | D7 | `RestoreTest` (`everything comes back at its time`) | M-11, M-12 |
| RF-08 | No devolver lo que la persona cambió | D7 | `RestoreTest` (`what the person changed later is respected`) | M-15 |
| RF-09 | Dos temporizadores la misma noche no pierden los valores de antes | D7 | `RestoreTest` (`after two timers the phone is as before the first`) | M-12 |
| RF-10 | Orden de los pasos | D8 | `ExecutorTest` (`sound, settings, Bluetooth, Wi-Fi, apps, home and lock, in that order`) | M-01, M-14 |
| RF-11 | Un paso que falla no detiene a los demás y se cuenta | Reglas | `ExecutorTest` (`each step that fails is told and does not stop the others`) | M-17, M-19 |
| RF-12 | Bajar el volumen poco a poco | Pedido | `FadeTest` | M-13, M-14 |
| RF-13 | No tocar la alarma si no se pide | Reglas | `ExecutorTest` (`the alarm clock is not touched unless asked`) | M-06 |
| RF-14 | Pedir solo los permisos que usa el perfil | Diseño | `AccessTest` | M-20 |
| RF-15 | Varios perfiles configurables | Pedido | `WarningTest` (`editing the profile does not change the timer that is running`) | M-22 |
| RF-16 | Cerrar apps y respetar las protegidas | Pedido, D3 | `ExecutorTest` (`the protected apps are not closed`), solo con un celular falso | M-16, M-17, M-18 |
| RNF-01 | No gastar batería despertándose sin parar | R8 | Comprobación en `Night` y `RandomNightsTest` | M-21 |
| RNF-02 | Leer archivos de otra versión | R9 | `SerializationTest` | M-22 |

## 6. Casos manuales en el Redmi 12

Preparación común: apuntar la versión de Android y de HyperOS, instalar la versión `release`, dar todos los permisos que pide la app y seguir su guía de Xiaomi (inicio automático y batería sin restricciones). «Perfil corto» quiere decir: 3 minutos, aviso de 1 minuto, Wi-Fi y Bluetooth apagados, volumen multimedia en 0 y devolver a mano.

Prioridad: **A** alta, **M** media, **B** baja. La columna «Resultado» se llena al ejecutar: pasa o falla, fecha y evidencia.

| ID | Prio. | Precondiciones | Pasos | Resultado esperado | Resultado |
|---|---|---|---|---|---|
| M-01 | A | Perfil corto. Un video sonando | 1. Iniciar. 2. No tocar el celular | Pregunta al minuto 2. Al minuto 3 el video se detiene, y Wi-Fi y Bluetooth quedan apagados. El informe lo cuenta | |
| M-02 | A | Perfil corto. Pantalla apagada y bloqueada | 1. Iniciar. 2. Apagar la pantalla. 3. Esperar el aviso | El aviso se ve o vibra con la pantalla bloqueada y se puede responder desde ahí | |
| M-03 | A | Perfil corto | 1. Iniciar. 2. Con el aviso, tocar «+15». 3. Mirar el temporizador | El aviso desaparece, el final pasa a ser 15 minutos más tarde y nada se apagó. Vuelve a preguntar antes del nuevo final | Pasa en emulador, Android 13, 29/12/2026 |
| M-04 | A | Perfil corto | 1. Iniciar. 2. Cancelar durante el aviso. 3. Esperar 5 minutos | No cambia nada en el celular | Pasa en emulador, Android 13, 29/12/2026 |
| M-05 | M | Perfil corto | 1. Iniciar. 2. Tocar «Terminar ahora» dos veces seguidas | Actúa enseguida y una sola vez. Un único informe | |
| M-06 | A | Perfil «Dormir». Alarma del reloj para 10 minutos después. Apuntar el volumen de alarma | 1. Iniciar con 3 minutos. 2. Esperar la alarma | El volumen de alarma no cambió y la alarma suena normal, también con No molestar | |
| M-07 | A | Temporizador de 10 minutos | 1. Iniciar. 2. Quitar Dozeoff de las apps recientes. 3. Esperar | El temporizador sigue y termina a su hora | |
| M-08 | A | Temporizador de 10 minutos, aviso de 2 | 1. Iniciar. 2. Apagar el celular al minuto 5. 3. Encenderlo al minuto 15 y desbloquear | Pregunta y espera 2 minutos antes de actuar. No apaga nada de golpe | |
| M-09 | M | Temporizador de 5 minutos | 1. Iniciar. 2. Apagar el celular. 3. Encenderlo más de una hora después del final | No apaga nada y avisa de que se perdió | |
| M-10 | A | Perfil «Dormir» de 45 minutos. Celular sin cargar | 1. Iniciar antes de dormir. 2. Dejarlo quieto toda la noche. 3. Por la mañana, leer el informe | Terminó a su hora, con un máximo de 1 minuto de diferencia. Repetir tres noches | |
| M-11 | A | Perfil corto, devolver tras 5 minutos. Apuntar volúmenes, brillo, Wi-Fi y Bluetooth | 1. Iniciar y dejar que termine. 2. Esperar la devolución | Todo vuelve a lo apuntado, también con la pantalla bloqueada | |
| M-12 | A | Perfil corto. Apuntar los valores | 1. Dejar que termine. 2. Sin devolver, iniciar otro igual y dejar que termine. 3. Tocar «Devolver» | Los valores son los de antes del primero | |
| M-13 | M | 5 minutos, desvanecer 3, detener el sonido. Música | 1. Iniciar. 2. Escuchar hasta el final. 3. Subir la música otra vez | Baja sin saltos, se detiene y el volumen queda como antes | |
| M-14 | M | Como M-13, con audífonos Bluetooth y Bluetooth apagado en el perfil | 1. Iniciar. 2. Dejar que termine | La música nunca suena por el altavoz | |
| M-15 | M | Perfil corto con timbre en 0, devolver tras 5 minutos | 1. Dejar que termine. 2. Poner el timbre a la mitad. 3. Esperar la devolución | El timbre se queda a la mitad y lo demás vuelve | |
| M-16 | A | Cerrar «las usadas». Abrir YouTube y WhatsApp tras iniciar. Pantalla desbloqueada | 1. Dejar que termine. 2. Mirar las recientes y Ajustes > Apps | YouTube queda detenida y el informe la nombra. WhatsApp sigue, por ser de mensajes (D14) | |
| M-17 | A | Como M-16, con la pantalla bloqueada | 1. Bloquear. 2. Dejar que termine. 3. Leer el informe | El sonido se detiene. El informe dice que no pudo cerrar apps porque estaba bloqueado | |
| M-18 | M | Como M-16, con WhatsApp en «nunca cerrar» | 1. Dejar que termine | WhatsApp sigue y recibe mensajes. YouTube se cerró | |
| M-19 | M | Quitar el permiso de No molestar después de crear el perfil | 1. Iniciar. 2. Dejar que termine | Lo demás se hace. El informe dice qué permiso falta | |
| M-20 | M | App recién instalada | 1. Elegir un perfil que solo apaga el Wi-Fi. 2. Mirar qué permisos pide | No pide accesibilidad, ni No molestar, ni modificar ajustes | |
| M-21 | M | Batería al 100 %, sin cargador | 1. Temporizador de 8 horas. 2. Por la mañana, Ajustes > Batería | Dozeoff no está entre las que más gastaron. Apuntar el porcentaje | |
| M-22 | M | Versión anterior con dos perfiles propios | 1. Instalar la nueva encima. 2. Abrir | Los perfiles y ajustes siguen iguales | |
| M-23 | B | Son más de las 22:00 | 1. Elegir una hora que ya pasó hoy. 2. Mirar cuánto falta | Indica mañana y las horas que faltan son correctas | |
| M-24 | A | Temporizador de 10 minutos, aviso de 5. Sin accesibilidad | 1. Iniciar. 2. Quitar el permiso de notificaciones en Ajustes. 3. Esperar | No apaga nada. La app explica que no pudo preguntar | |
| M-25 | A | Perfil corto, con cerrar «las usadas» | 1. Iniciar. 2. Cuando empiece a apagar cosas, tocar «+15» | Deja de apagar, Wi-Fi, Bluetooth y volumen vuelven, y el temporizador sigue con 15 minutos más. Las apps ya cerradas siguen cerradas | |
| M-26 | M | Modo Descanso o una regla de No molestar activa. Perfil con No molestar en «prioridad» | 1. Iniciar y dejar que termine. 2. Esperar a que la regla acabe | El modo no cambia, y se apaga solo a su hora | |
