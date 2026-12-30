# Dozeoff

Android app for people who fall asleep with the phone on. You set a time; when it arrives, Dozeoff asks if you are still there. If nobody answers, it stops the sound, closes apps, turns off Wi-Fi and Bluetooth, silences the phone and locks the screen.

The app and its documentation are in Spanish.

| Timer | Question before acting | Report | Profile editor |
|---|---|---|---|
| ![Home screen with the timer](docs/img/home.png) | ![Question with a countdown and buttons to extend](docs/img/question.png) | ![Report of what was done and what was not](docs/img/report.png) | ![Profile editor](docs/img/editor.png) |

*Drawn by the project's own screen captures, with sample data.*

## What it does
- **After some time or at an hour**, with as many profiles as you want.
- **Asks first.** You choose how long before, how it alerts you and the buttons to extend. No answer means you are asleep.
- **Each profile decides** what happens: sound, volumes, brightness, Do Not Disturb, Wi-Fi, Bluetooth, sync, which apps to close, going home and locking the screen.
- **Lowers the volume little by little** so that silence does not wake you up.
- **Puts everything back** at an hour or by hand, except what you changed yourself in the meantime.
- **Tells what it could not do**, and why. Your alarm clock is left alone unless you ask otherwise.

It has no internet permission: nothing leaves the phone.

## Status
Version 0.1.0. Checked on emulators with Android 8.0, 13 and 17. **Not tested on a real phone yet**; the manual cases still to run are in the [test plan](docs/pruebas/plan-de-pruebas.md).

## How it is built
Kotlin and Jetpack Compose, in four modules:

```mermaid
graph TD
    app[app: activities, manifest, signing] --> ui[ui: Compose screens]
    app --> system[system: service, alarms, notifications, accessibility]
    ui --> core[core: pure Kotlin rules, no Android]
    system --> core
```

Some decisions worth explaining ([all of them](docs/decisiones.md)):
- **The timer rules are a pure state machine**, saved on every change. A whole night runs in milliseconds in a test, and the timer survives Android killing the process.
- **`targetSdk 28` on purpose.** From 29 on, Android does not let an app turn off the Wi-Fi. The cost: it cannot be on Google Play, and Play Protect warns when installing.
- **Apps are closed through an accessibility service** that presses "Force stop", because Android 14 took the other way out.
- **The original state is saved before touching anything**, because waking up without Wi-Fi or volume would be worse than not using the app.

## Tests
305 automated tests, all on the JVM with no phone needed:

| Module | Tests | What they cover |
|---|---|---|
| `core` | 164 | Timer rules, order of the steps, restoring, process death, midnight and time changes |
| `system` | 73 | Closing apps, notifications, saved data and permissions |
| `ui` | 58 | Texts, summaries and screens |
| `app` | 10 | The real screens on Android 8 to 16, in Arabic and with large text |

- **Random nights:** each run simulates 5,000 nights of someone extending, cancelling and changing settings while the phone fails and the app gets killed. Any failure prints the seed to repeat it.
- **Testing the tests:** 32 rules of `core` were broken on purpose, one at a time. The first round missed 3, which became new cases; now all 32 are caught.
- **Risks and traceability:** the [test plan](docs/pruebas/plan-de-pruebas.md) ranks the risks and links each requirement to its automated and manual cases.
- **Emulator:** results and the bugs found there are in [docs/avances/emulador.md](docs/avances/emulador.md).

## Build and install
You need JDK 17 or later and the Android SDK, with its path in `local.properties` or `ANDROID_HOME`.

```bash
./gradlew :core:test                                     # rules, the quickest
./gradlew test                                           # everything
./gradlew :app:assembleDebug                             # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

It needs Android 8 or later. The [installation guide](docs/instalar.md) (in Spanish) covers permissions and what brands like Xiaomi need; [compatibility](docs/compatibilidad.md) lists what works on each version.

## Credits
[Archivo](https://github.com/Omnibus-Type/Archivo) font (OFL) and [Lucide](https://lucide.dev) icons (ISC). Their licenses are inside the app.
