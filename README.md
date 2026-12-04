# dropController V3 App

Native Android app for the **dropController V3**, an Arduino-based solenoid valve controller for water drop
photography. The app talks to the controller over Bluetooth Classic (HC-06 module), sets up the drops, the camera
trigger and the flash triggers, and starts the sequence.

This app is a replacement for the original dropController V3 Android app. It is **not** for the dropController V4.

This project is a rewrite of the original dropController Android app (made with MIT App Inventor) as a maintainable
native Java app. The behavior of the original app is the reference.

The app works with a standard HC-05 / HC-06 module (Bluetooth Classic) and with a BLE UART module such as the BT05
or HM-10 (found with the "Search BLE modules" button of the device picker).

## Original project

- Website: <https://www.dropcontroller.com/>
- Android app, getting started: <https://www.dropcontroller.com/android-app-getting-started/>
- Android app, reference: <https://www.dropcontroller.com/android-app/>
- dropControllerV3 overview: <https://www.dropcontroller.com/dropcontrollerv3/>
- dropControllerV3 basic set up: <https://www.dropcontroller.com/basic-set-up/>

The dropController hardware, firmware and the original app are by Martyn Currey. See the website for the hardware,
kits and set up guides. This app is published with his permission: he agreed to the name, the dC icon (property of
dropController.com) and the included firmware, which he has released as open source.

## License

The app is released under the [MIT License](LICENSE). The firmware in `firmware/` is by Martyn Currey and is not
covered by that license (see [firmware/README.md](firmware/README.md)).

## Features

- **Connection**: pick the paired controller from the list of paired Bluetooth devices (pair it in the system
  settings first, PIN 1234), or search for a BLE module. The last used device is listed first. The Settings tab shows
  the connection state.
- **Drops tab**: for 1 to 9 drops set the valve (SOL 1-6), the START time and the SIZE (valve open time), each with
  an INC / DEC delta. Camera trigger (OFF, ON with a time, or Bulb) and three flash triggers with times and deltas.
  The START button is grey when not connected, green when connected and shows ACTIVE while a sequence runs.
- **Single Sequence Mode**: START sends the drop data to the controller at once.
- **Loop Mode**: runs sequences one after another, with a TIMER (countdown between sequences) or BUTTON (start each
  one by hand) delay method. After each sequence every value with a delta is increased or decreased. The Loop Page
  shows the values of every drop and trigger, with STOP and RESET.
- **Presets**: save the drop data and the setup (number of drops, Loop Mode, delay method, wait time, pulse times) under
  a name and load it later. Presets are listed as cards on the Graph tab, which can also rename and delete them.
- **Export / import**: all presets go into one JSON file, chosen with the system file picker.
- **Graph tab**: chart of the drop times and the trigger times, with the shutter shown open for the exposure.
- **Drain tab**: opens a valve by hand, for draining and flushing.
- **Settings**: number of drops, Loop Mode, trigger pulse times, which triggers are enabled, sounds, theme (system,
  light or dark) and RESET to the defaults (asks for confirmation).
- **About tab**: app version and, once connected, the firmware version of the controller; a note that the app is for
  the V3 only and credits for the original author. The communication log (every message and connection event) can be
  viewed and shared from here.

## Requirements

- Android 7.0 (API 24) or newer, with Bluetooth.
- A dropController V3 with the firmware from `firmware/` (see `docs/PROTOCOL.md`).

## Build

The project is a single Gradle module (`:app`) written in Java 11 with Gradle Kotlin DSL. A JDK 21 is used for the
build.

```
./gradlew assembleDebug          # debug APK
./gradlew installDebug           # install on a connected device
./gradlew testDebugUnitTest      # JVM unit tests
./gradlew lintDebug              # Android lint
./gradlew check                  # lint and JVM tests (as in CI)
./gradlew buildApks              # debug and release APKs in build/dist/
```

The release APK is signed when `keystore.properties` (git-ignored) or the `DROP_KEYSTORE_FILE`,
`DROP_KEYSTORE_PASSWORD`, `DROP_KEY_ALIAS` and `DROP_KEY_PASSWORD` environment variables are set; otherwise it is
unsigned. The debug build adds a simulated controller to the device list, so the app can be tried without hardware.

On Windows use `.\gradlew.bat`.

## Project layout

```
app/src/main/java/com/example/dropcontroller/
  config/      saved settings, drop data and presets
  data/        models: settings, drops, triggers, deltas, limits
  logic/       plain Java: protocol encoder, timing, loop state machine, device simulator, communication log
  fragments/   the tabs (Drops, Settings, Drain, Graph, About)
  services/    Bluetooth connection (Classic and BLE) and sequence runner
  views/       custom views (graph, value and delta rows, device picker)
firmware/      Arduino sketch of the controller
docs/          PROTOCOL.md (wire protocol), PLAN.md (work plan and status), NOTES.md (open questions), icon/
.github/       CI workflow (build, lint and tests)
```

## Documentation

- [docs/PROTOCOL.md](docs/PROTOCOL.md): messages exchanged with the controller.
- [docs/PLAN.md](docs/PLAN.md): staged work plan and the status of each feature.
- [docs/NOTES.md](docs/NOTES.md): open questions and ideas.
- [AGENTS.md](AGENTS.md): conventions for contributors and coding agents.
