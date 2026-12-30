# Prueba en emulador

29/12/2026, con el APK final y `scripts/emulator.sh`. Emulador sin aceleración gráfica: va más lento que un celular real.

## Android 13

| Caso | Resultado |
|---|---|
| Bienvenida y permiso de notificaciones | Pasa. Android muestra su diálogo |
| Terminar sin responder (M-01, M-16) | Pasa. Wi-Fi, Bluetooth, volumen, brillo y No molestar cambian. Chrome queda detenido de verdad, Mensajes y el Reloj no se tocan, y la pantalla se bloquea |
| «Dejar como estaba» (M-12, una sola sesión) | Pasa. Los siete valores comparados vuelven igual, también con No molestar ya activo en «prioridad» |
| «+15 min» desde el aviso (M-03) | Pasa. Mueve el final y la alarma, y quita la pregunta |
| Pantalla apagada (parte de M-02) | Pasa. Se enciende y pregunta. Falta con un bloqueo de PIN |
| Cancelar durante la pregunta (M-04) | Pasa. Nada cambia |
| Actualizar la app con un temporizador en marcha | Pasa. Sigue, y conserva la accesibilidad |
| Reiniciar con un temporizador en marcha, antes del final | Pasa. Alarma y aviso vuelven solos |
| No molestar activo al preguntar | Pasa. La pregunta se abre a pantalla completa |
| Tocar la cubierta mientras cierra apps | Pasa. Se detiene y el informe dice qué quedó sin hacer |

## Android 8.0

| Caso | Resultado |
|---|---|
| Permisos desde la app | Pasa. Notificaciones ya sale permitido; No molestar y batería se dan y vuelven a la app. Accesibilidad se activó por `adb` |
| Terminar sin responder | Pasa. YouTube y Chrome detenidos; Mensajes y el Reloj siguen |
| Lo que no existe | Pasa. Bloquear la pantalla no se ofrece, y el informe explica que necesita Android 9. Sin Bluetooth, también lo dice |
| «Dejar como estaba» | Pasa |
| Corte de energía a mitad del apagado | Pasa. Al encender explica que se interrumpió, y se puede devolver todo |
| Pantalla apagada y «Seguir 15 min más» | Pasa |

La imagen sin barra de navegación cierra la interfaz del sistema cuando cualquier app se abre sobre el bloqueo (la cámara también). Es de Android 8.0, no de Dozeoff: con `hw.mainKeys=no` no pasa.

## Android 17 (páginas de 16 KB)

El APK final se instaló y abrió. El resto se hizo con el de depuración, porque la imagen no deja leer el estado del final.

| Caso | Resultado |
|---|---|
| Permiso de notificaciones | Pasa. Android muestra su diálogo |
| Terminar sin responder | Pasa, volumen incluido. YouTube y Chrome detenidos, Mensajes y el Reloj siguen |
| «Dejar como estaba» | Pasa |
| Pantalla apagada y «Seguir 15 min más» | Pasa |

**Límite visto:** a los 3 segundos de detener Chrome, Bienestar digital volvió a arrancar un servicio suyo en segundo plano. La app no se abre ni suena, y el informe es cierto en el momento de escribirlo.

## Fallos encontrados y corregidos

- **Cerrar apps en un celular lento.** Los 8 s por app contaban desde que se pedía la pantalla. Si tardaba en abrirse, no quedaba tiempo para pulsar. Ahora hay 15 s para que aparezca y 8 s desde entonces. Tiene prueba.
- **El informe decía que no había apps que cerrar** cuando en realidad faltaba la accesibilidad. Ahora dice que falta el permiso. Tiene prueba.
- **«Dar permiso» no hacía nada** si Android no mostraba su diálogo (pasa al abrir la app sin usar su icono). Ahora abre los ajustes de notificaciones a los 3 s.
- **El aviso flotante tapaba la cuenta** con la pregunta ya a pantalla completa.
- La hora del aviso salía en el idioma del celular, y «p. m..» con doble punto.
- Al tocar la cubierta, la persona quedaba en el inicio sin saber cómo volver atrás. Ahora se abre el informe, con «Dejar como estaba».

## Al usar el emulador

- `ui` (uiautomator) desconecta la accesibilidad mientras lee: la app dirá que falta el permiso aunque no sea verdad. Para eso, `shot`. Con la cuenta en marcha puede no leer nada: tocar por coordenadas.
- Sin administrador (imágenes con Google Play), `debuggable` hace que el script use el APK de depuración.
- Una parada forzada también quita la accesibilidad, con unos segundos de retraso.
- Recién arrancado va saturado unos minutos. Conviene esperar a que baje la carga antes de medir.
