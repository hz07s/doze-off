# Avance: pruebas del núcleo

Plan completo: `docs/pruebas/plan-de-pruebas.md`. Todo esto es de `core`, en la JVM. Nada se ha probado todavía en un emulador ni en un celular.

## Qué hay

| Archivo | Qué comprueba |
|---|---|
| `WarningTest` | Preguntar siempre antes, ampliar, mover el final, cancelar |
| `FadeTest` | El volumen baja sin saltos y siempre vuelve |
| `RestoreTest` | Todo vuelve a como estaba, también con dos temporizadores seguidos |
| `InterruptionTest` | Celular apagado o app muerta en cada momento |
| `AbortTest` | Ampliar cuando ya se está apagando todo |
| `ExecutorTest` | Orden de los pasos, fallos, No molestar |
| `TimesTest` | Medianoche, zonas y cambio de hora |
| `AccessTest`, `SerializationTest` | Permisos y archivo guardado |
| `RandomNightsTest` | 5000 noches al azar en cada ejecución |

`FakePhone` es el celular falso. `Night` hace de `system`: cumple las órdenes de una en una y en orden, y falla si la app pide despertarse sin avanzar.

## Resultado
29/12/2026, con `scripts/gradle.sh :core:test`: **155 pruebas, todas pasan.**

- La aleatoria hace 5000 noches en unos 12 segundos. Aparte se probaron 60 000 seguidas sin fallos.
- Se rompieron 32 reglas a propósito, una por una, en una copia. Las pruebas detectaron las 32. En la primera vuelta se escaparon 3, y de ahí salieron tres casos nuevos.

## Fallos encontrados y corregidos

Primero se escribieron las pruebas a partir de lo que necesita la persona. Al pasarlas por el código original fallaron 29 de 114; una era un error de la propia prueba.

**Se perdía cómo estaba el celular**
1. Un volumen que no baja hasta 0 (la alarma suele quedarse en 1) se tomaba por un cambio de la persona y no volvía. Ahora se anota cómo quedó de verdad.
2. Con «devolver a mano», iniciar otro temporizador borraba los valores de antes del primero.
3. Lo que no se podía devolver se daba por devuelto, sin decirlo. Ahora queda pendiente para reintentarlo a mano.
4. Tras un desvanecido, si el sonido no se podía detener, el volumen no se recuperaba. Tampoco al terminar a mitad de un desvanecido, o si fallaba devolverlo.
5. Una devolución en pleno desvanecido perdía el volumen original.
6. Si la app moría a mitad del segundo temporizador, el valor del primero se tomaba por uno de la persona. **Lo encontró la prueba aleatoria.**
7. Se tocaba un ajuste que no se había podido leer, así que no se podía devolver.
8. Un error al leer un ajuste impedía empezar.

**Se cambiaba algo que era de la persona**

9. Si la persona cambiaba algo entre dos temporizadores, se le devolvía el valor viejo.
10. Lo que no se pudo apagar, y la persona apagó después, se volvía a encender por la mañana.
11. Un No molestar igual o más estricto se rebajaba y se guardaba para devolver. Ahora se respeta. (Aviso de la investigación.)

**Actuaba mal o dos veces**

12. Ampliar en el último instante no ganaba si ya se estaba mirando el celular.
13. Abrir la app justo al terminar ordenaba apagar dos veces.
14. Si la app moría tras «Terminar ahora», esperaba a la hora vieja.
15. Devolver y terminar a la vez deshacía lo recién apagado.
16. Poner una hora a la que le faltan segundos dejaba casi sin tiempo para responder. Ahora son 30 segundos como mínimo.
17. Una ejecución de más de 3 minutos perdía su informe.
18. La app se despertaba en bucle con un volumen imposible de leer o una orden sin respuesta. `system` ya lo frenaba a una vez por segundo.

**Detalles**

19. Tras ampliar poco, o si empezaba tarde, el desvanecido daba un salto.
20. Un 5 % de timbre se redondeaba a silencio, y además necesitaba un permiso que no se pedía.
21. La noche que se atrasa el reloj, una hora de la hora repetida se iba al día siguiente.
22. `extended` sumaba minutos negativos.

**Tras la revisión independiente** (`revision-system.md`; primero las pruebas, 12 fallaban)

23. A2: tras un reinicio o una alarma perdida actuaba sin volver a preguntar. Ahora, con 1 minuto o más de retraso, pregunta otra vez y espera 2 minutos. La hora de margen se cuenta desde el final que conoce la persona, así que no pregunta sin fin.
24. M1: ampliar o mover el final mientras actuaba no hacía nada. Ahora deshace lo de esta sesión y el temporizador sigue.
25. M3: si la pregunta no se puede mostrar, no se toca nada.
26. M10: el tiempo de pantalla se cambia después de cerrar las apps.
27. El desvanecido baja hasta el volumen multimedia del perfil, no a 0 para subir después.
28. Si fallaba deshacer (punto 24) y la persona cancelaba, iniciaba otro o se perdía la noche, se olvidaba cómo estaba el celular. **Lo encontró la prueba aleatoria** (semilla 1111) en la regla recién escrita.

## Cambios en la API de `core` (solo se añade, siempre con valor de fábrica)

- `Event.CannotAsk` y `Event.Aborted(report)`.
- `Effect.Abort(changes)`. **`system` debe contestar con `Aborted`**; si no, al cancelar quedaría una sesión «a medias» por devolver.
- `Session.Missed.cause: MissedCause` (`PHONE_OFF` de fábrica, `CANNOT_ASK`).
- `Session.Running`: `fadeFrom`, `fadeAsked`, `finishingAt`, `forced`, `dueAt`, `aborted`.
- `Session.Executing`: `own`.
- `Session.Finished`: `restoringAt`, `restoreReport` (qué pasó al devolver; la interfaz puede mostrarlo) y `cutShort` (no es una noche terminada: se canceló y quedaba algo por deshacer).
- `StepResult`: `left`, `failed`. `Change`: `found`. Alias `Changed`.
- `Engine`: `MIN_ANSWER` y `RETRY` (30 segundos), `STALE` (1 minuto).
- `Engine.fadedVolume(running, now, to = 0)`: `system` debe pasar en `to` el valor de `Executor.targets(actions)[VOLUME_MEDIA] ?: 0`. Sin eso, sigue bajando a 0.

**Cambia lo que hacen, no cómo se llaman:**
- `Began` solo vale si antes se ordenó `Execute`, y `Restored` solo si se ordenó `Restore`. Después de `Began` hay que ejecutar solo si la sesión quedó en `Executing`.
- Tras un `Restored` con fallos, `restoredAt` sigue en null, `restoreAt` queda en null y `canRestore` sigue siendo cierto.
- `Running.pending` puede existir con `restoreAt` en null (devolver a mano).
- `Extend` y `MoveEnd` también valen en `Executing`: vuelven a `Running` con `Abort`. El `Executed` que llegue después se ignora.
- Un No molestar igual o más estricto da `ALREADY` y no entra en los cambios.
- `Executor.portion` da al menos 1 si el porcentaje no es 0.
- Un ajuste que no se puede leer da `FAILED` y no se toca. Si es por un permiso, `system` no debe responder null: se perdería el motivo.

## Preguntas abiertas

1. **«Devolver a las 7:00» en una siesta.** Si termina a las 7:35, todo queda apagado hasta el día siguiente. Propuesta: avisarlo en la interfaz.
2. **Cerrar el informe con «devolver a mano»** olvida los valores de antes. La interfaz debería decirlo o no ofrecerlo.
3. **Dos temporizadores, el primero a mano y el segundo con hora:** a esa hora vuelve todo, también lo del primero.
4. **Un volumen del perfil más alto que el actual lo sube** mientras la persona duerme. Propuesta: que solo pueda bajar, salvo la alarma.

Cerradas: volver a preguntar tras un reinicio (punto 23) y desvanecer hasta el volumen del perfil (punto 27).

## Límites conocidos

- Lo que se ordenó con `Abort` no se reintenta solo mientras el temporizador sigue. Se devuelve al cancelar o al terminar.
- Un reinicio con menos de 1 minuto de retraso no vuelve a preguntar.
- Si la app muere entre guardar una ampliación o cancelación y devolver el volumen, este se queda bajo. Es cuestión de milisegundos.
- Si se cambia el reloj del celular a mano, los tiempos se mueven con él.
- Con No molestar activo antes de empezar, Android da 0 en algunos volúmenes y no se puede saber el real.
