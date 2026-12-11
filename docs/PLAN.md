# Work Plan

Goal: bring the app to feature parity with the original App Inventor app
(see "Product Context" in `AGENTS.md`). The original behavior is the reference.

Status legend: `[ ]` todo, `[x]` done.

## Current state (audit summary)
- Done: stages 0-5 (protocol, data model, pure-Java logic with unit tests, shared state in
  `DropControllerApp`, reworked `BluetoothHelper`, persistence, Settings tab, Drops tab with Single Sequence Mode
  via `SequenceRunner`, Loop Page `LoopActivity` driven by `LoopController`, Drain, About, Graph),
  bottom navigation, Bluetooth runtime permissions.
- Stage 6 (polish): done except a manual pass on a device.
- Stage 8 is done (verified on a device).
- Stages 9 and 10 are implemented (code, unit tests, build and lint pass). Left: the manual pass on a device for
  stage 9 (rotation, dark mode, 5+ presets) and stage 10 (export, move the file, import on a clean install, import twice).
  Ideas and open questions are collected in `docs/NOTES.md`.
- Stage 11 (device simulator for testing without hardware) is implemented; only the manual pass on an emulator is left.
  The review findings of stage 11 were fixed (the review log was removed before the release).

## Decisions
- Language stays Java 11.
- Loop Page is a separate `Activity` opened from the Drops tab; closing it returns to Drops.
- The wire protocol is taken from the Arduino sketch in `firmware/` and documented in `docs/PROTOCOL.md`.

## Stage 0. Wire protocol (blocks stages 3-5)
- [x] Read the Arduino sketch (`firmware/`).
- [x] Document every command sent by the app and every message sent by the device in `docs/PROTOCOL.md`.
- [x] Resolve the open questions: decisions are recorded in `docs/PROTOCOL.md` (`[N4]`, Bulb mode times,
      trigger STOP calculation, `[FTS]` timeout, message pacing, handshake).
- [ ] Do not change message formats without asking.

## Stage 1. Foundation
- [x] Replace `DropData` with a real model: numeric fields, START/SIZE deltas (INC/DEC + 0-999),
      SOL 1-6, defaults and reset.
- [x] Add trigger models: camera (OFF / ON + time / ON + Bulb, delta) and flash 1-3 (OFF / ON + time, delta).
- [x] Put logic in plain Java classes without Android dependencies: delta apply with clamping
      (e.g. START to 0..9999), STOP calculation (start + size), loop state machine
      (TIMER / BUTTON, STOP, RESET). Cover them with JVM unit tests.
- [x] Add a shared state holder that outlives fragments (settings, drop data, connection),
      owned by `Application` or `MainActivity`.
- [x] Fix `BluetoothHelper`: UI callback interface, handle `bytes == -1` and null socket/streams,
      write off the main thread, `volatile isConnected`, line-based receive parser,
      `getApplicationContext()`, no double disconnect Toast.
- [x] Extend `AppPreferences` with int support; persist settings and drop data.
- [x] Remove dead code: `services/DropsFragment`, the demo input dialog in `SettingsFragment`,
      template `ARG_PARAM*` leftovers, duplicate imports in `MainActivity`.

## Stage 2. Settings tab
- [x] NOT-CONNECTED / CONNECTED button with paired-device list (move from Drops tab).
- [x] Number of drops picker (1-9).
- [x] Loop Mode OFF/ON, delay method TIMER/BUTTON, wait time (seconds).
- [x] Trigger pulse times (ms, default 50) for camera and flashes.
- [x] Camera and flash 1-3 enable switches.
- [x] Sounds on/off.
- [x] RESET: restore all settings and drop data to defaults (Sounds, theme and the last device are kept).

## Stage 3. Drops tab
- [x] Per-drop rows: SOL, START, START delta, SIZE, SIZE delta; only the selected number of drops is active.
- [x] Camera trigger controls (OFF / ON + time / ON + Bulb) and flash 1-3 controls, with deltas. The Bulb switch sits
      at the end of the camera row's label line, level with the camera icon (it was a separate row below the camera
      fields); it is the optional `sw_extra` switch of `view_value_delta`, used only by the camera row.
- [x] Hide the controls of a trigger that is OFF in Settings (was: disable). The Triggers card disappears when
      all four triggers are OFF. Done in `DropsFragment.updateTriggerStates`, `ValueDeltaRow.setVisible`.
      Changed on the user's request; the original app greys the controls out.
- [x] START button states: grey (not connected), green (connected), ACTIVE (sequence running).
- [x] Single Sequence Mode: START sends data immediately, deltas ignored,
      button returns to START when the device reports the sequence finished.

## Stage 4. Loop Mode and Loop Page
- [x] `LoopActivity` showing per drop: SOL, START [delta], SIZE [delta], STOP, plus CT, FT1, FT2, FT3.
- [x] TIMER: first sequence starts immediately, then countdown (wait time) before each next one;
      STOP pauses at the current sequence number, START continues, RESET sets sequence to 1
      and drop data to start values.
- [x] BUTTON: each sequence waits for the Loop Page START button.
- [x] After each sequence apply deltas (INC adds, DEC subtracts), clamp to range, never reject.
- [x] Stop timers and callbacks in lifecycle methods.

## Stage 5. Remaining tabs
- [x] Drain: open a selected valve manually (protocol from stage 0).
- [x] About: app version and device firmware version after connection.
- [x] Graph: chart of drop times and trigger times; shutter shown open from its start time
      for the exposure duration. Replace the generic polyline in `GraphCanvasView`.

## Stage 6. Polish
- [x] Settings tab label turns blue when connected.
- [x] Sounds. The original app's sound events are unknown, so the events were chosen with the user (new behavior):
      sequence start, sequence end ([FTS] from the device) and the end of the Loop Mode countdown.
      Done: `SoundPlayer` (tones from `ToneGenerator`, no audio files, honors the Sounds switch),
      `LoopController.Listener.onCountdownFinished`, `SequenceRunner.Listener.onDeviceFinished`.
      Closed: no further work on sounds (user's decision); the device check of the tones is dropped from the plan.
- [x] Move hard-coded strings to `strings.xml`.
- [x] Manifest: `uses-feature` for Bluetooth, `neverForLocation` flag on `BLUETOOTH_SCAN`,
      catch `SecurityException` when permissions are denied (already done in `BluetoothHelper`).
- [x] Declare `androidx.recyclerview` explicitly in `libs.versions.toml`.
      Not needed now: nothing in `app/src` uses RecyclerView. Add it to the catalog when the first use appears.
- [x] Handle activity re-creation (rotation) and select the current nav item on start.
- [ ] Run `./gradlew assembleDebug lintDebug testDebugUnitTest` after each stage.

## Stage 7. UI redesign (Material Design 3)
Decisions (agreed with the user):
- Appearance only: no changes to behavior, data, persistence or the wire protocol. Same widgets' data flow
  (`ValueDeltaRow`, listeners, `binding` flags); only views, styles and themes change.
- Palette: blue ("water"), light and dark. START keeps green (ready) / yellow (ACTIVE) / grey (not connected).
- Scope: all screens, plus a colored (tinted) window background.

Steps:
- [x] Read the code bound to the views (`ValueDeltaRow`, `DropsFragment`, `SettingsFragment`, `LoopActivity`,
      `MainActivity`) so view ids and types stay compatible.
- [x] Theme: blue Material 3 color scheme (`values/` and `values-night/`), shapes, typography, tinted background,
      semantic colors (connected, start states) moved to theme/colors.
      Done: `colors.xml` (light and night), `themes.xml` (roles, shapes, `Widget.DropController.Card`,
      text appearances), `bools.xml` (system bar icons). `values-night/themes.xml` removed: the night colors come from
      `values-night/colors.xml`. Legacy styles stay until their screens are redesigned.
- [x] Navigation and splash: top app bar with a connection indicator, modern bottom navigation, new splash screen.
      Done: `MaterialToolbar` with the tab title, a Bluetooth icon tinted by state and a status subtitle
      (`top_app_bar_menu.xml`, `MainActivity.updateConnectionIndicator`); splash with icon, title and a filled button.
- [x] `view_value_delta` + `ValueDeltaRow`: `TextInputLayout` fields, INC/DEC as `MaterialButtonToggleGroup`.
      Done: label above the row, outlined dense fields, INC/DEC single-selection group (selection required);
      the commit/clamp logic of `ValueDeltaRow` is unchanged.
- [x] Drops tab: one `MaterialCardView` per drop, SOL as an exposed dropdown, triggers card, bottom START button.
      Done: card per drop, triggers card, rounded `MaterialButton` START (tinted by `DropsFragment` as before).
      SOL stays a `Spinner` with an outlined background (`bg_dropdown`), not an `AutoCompleteTextView`: this keeps
      the selection code unchanged (appearance-only rule).
- [x] Loop Page: status card, one card per drop, CT/FT lines, filled/tonal action buttons.
      Done: status card (primary container), one card per drop (`item_loop_card`), one card for CT/FT1-FT3,
      START filled / STOP tonal / RESET outlined. Texts and the controller logic are unchanged.
- [x] Settings tab: grouped cards, `TextInputLayout` number fields, TIMER/BUTTON as a segmented button,
      number of drops as a dropdown, connection button/state, RESET as a tonal/outlined button.
      Done: cards for Connection / Drops / Loop Mode / Triggers / Sounds + RESET (outlined in the error color).
      The number of drops stays a `Spinner` with `bg_dropdown` (same appearance-only rule as SOL).
- [x] Drain and About: cards and the same style.
      Done: Drain has a hint card, a card with the valve switches and a tonal CLOSE ALL button; About has one card
      with the app and firmware lines. The in-screen titles were removed (the top app bar shows the tab title),
      so `drain_title` and `about_title` are deleted.
- [x] Graph: colors taken from the theme (light and dark), card around the chart.
      Done: bar colors from `graph_*` (light and night), axis/text/grid colors from the theme roles
      (`colorOnSurfaceVariant`, `colorOnSurface`, `colorOutlineVariant`); chart is inside a card.
- [x] Remove styles and strings that became unused (`SettingsRow*`, `SettingsNumberField`, `ValueField`, ...).
      Done: legacy styles, `settings_title`, `status_icon_description`, `graph_empty`, `graph_title`, and the
      `black`/`white` colors are deleted.
- [x] Color pass (contrast): drop card colors come from a two-color scale (`drop_card_lightest` / `drop_card_darkest`,
      light: white to `#4A7384`, dark: `#4A7080` to `#1B3340`). `DropsFragment.getCardShade` puts drop 1 at 20% of the
      way to the darkest color, then +40%, -34%, +40%, ... (20, 60, 26, 66, 32, 72, 38, 78, 44%), so the cards
      alternate between light and dark and slowly get darker overall. Text color is chosen per card by contrast (light
      cards: dark text, dark cards: light text). START label color per state
      (`start_*_text`, readable on grey / green / yellow in light and dark); light `graph_flash` darkened to
      `#D17B00` (was 1.9:1 on the card surface).
- [x] Theme selector in Settings (card with Sounds and RESET). `AppSettings.themeMode` (`ThemeMode`: SYSTEM / LIGHT /
  DARK), saved by `StateStorage`; `DropControllerApp.applyThemeMode()` calls `AppCompatDelegate.setDefaultNightMode`
  on start and after a change (open activities are recreated; `MainActivity` skips the splash and keeps the tab).
  Changed after the first version (a Dark theme switch, which could not go back to "follow the system"): the
  selector is now a SYSTEM / LIGHT / DARK segmented button (`tg_theme`, selection required). Like Sounds, the theme
  is not part of a preset; RESET keeps it.
- [x] RESET asks for confirmation first (`MaterialAlertDialogBuilder`, "Reset everything?"; Cancel keeps the data).
  New behavior, not in the original app: RESET erases all drop data. Dialogs in `SettingsFragment` are dismissed in
  `onDestroyView` so rotation does not leak a window.
- [x] Number of drops in Settings: a row of 9 drop icons instead of the dropdown. Touching or dragging over the n-th
  icon selects n drops (the first n icons are filled with the accent color, the rest are dimmed, the number is shown
  next to the title). Appearance and input only: the value still goes through `AppSettings.setNumDrops` and is saved
  at once. The `Spinner` and `bg_dropdown` stay in use for SOL on the Drops tab.
- [x] More interactive Settings (appearance and input only; the model, saving and the protocol are unchanged):
  - Wait time: a slider (0-120 s) under the field. The slider and the field follow each other; times above 120 s are
    typed into the field (the slider then stays at its end).
  - Trigger pulse times: quick value chips 20 / 50 / 100 / 200 ms under the camera and flash fields. The chip that
    equals the current value is checked; a custom value checks none.
  - Triggers enabled: four filter chips (Camera, Flash 1-3) replace the four switches. Checked means ON.
  - Loop Mode OFF: the delay method and wait time block is dimmed (alpha 0.4) but stays editable.
  - Trigger names are spelled out ("Camera trigger", "Flash trigger N") on the Loop Page.
  - Icons instead of text labels (Graph and Drops tab): a drop, a flash and a camera (`ic_drop_*`, `ic_flash_*`,
    `ic_camera_*`). Graph rows are tinted with the text color; drops and flash triggers keep their number next to the
    icon. On the Drops tab the drop card title is the drop icon with the number, and the trigger rows are labeled with
    the camera icon and the flash icon with its number (`ValueDeltaRow.setIconLabel`). The full names stay as content
    descriptions for screen readers.
  - Settings: the pulse time fields have the camera / flash icon as the start icon and the short hint "Time (ms)"; the
    trigger enable chips show the camera icon and the flash icon with its number (no check mark, the checked state is
    the chip color). The Bulb chip (camera Bulb mode, available while the camera trigger is enabled) stays in the same
    group and shows the text "Bulb" (no icon).
- [ ] Run `./gradlew assembleDebug lintDebug testDebugUnitTest` after each step; manual pass on a device
      (rotation, dark mode, 9 drops scrolling, keyboard Done). The commands pass; the device pass is left.

## Stage 8. Presets: model, storage, Save / Load on the Drops tab
New feature requested by the user (not in the original app): save the whole setup under a name and load it again
later instead of entering the values by hand. Stages 9 (Graph tab) and 10 (JSON file) build on this stage.

Decisions (agreed with the user unless marked "proposed"):
- A preset holds the drop data (`SequenceData`: all 9 drops, camera, flashes, deltas) and the settings that describe
  the setup (`AppSettings`: number of drops, Loop Mode ON/OFF, delay method, wait seconds, camera and flash pulse
  times). The Sounds switch is a device preference, not part of a preset: loading keeps the current value (proposed).
- Loading a preset replaces the shared model, so the Settings tab shows the number of drops, Loop Mode and trigger
  switches (camera, FT1-FT3) exactly as saved, and the Drops tab shows the saved values. Nothing else is changed.
- Presets are stored on the device (SharedPreferences, same `KeyValueStore` abstraction), separate from the current
  working state, which keeps being saved as before. Save and Load work without a Bluetooth connection and never
  touch it.
- While a sequence is running (START was pressed and the device has not finished, `SequenceRunner.isActive()`) the
  Save and Load buttons are disabled. In Loop Mode the Loop Page covers the tabs for the whole loop, and Back ends
  the loop, so presets cannot change during a loop.
- A preset has a numeric id (the storage key) and a name. The name is required (1-40 characters, trimmed) and unique
  (compared ignoring case). Saving under an existing name asks to overwrite. The id keeps unusual characters out of
  the storage keys and makes renaming cheap (proposed).
- Presets are listed in the order they were created.
- The wire protocol and the behavior of START, Loop Mode and deltas are unchanged.

Steps:
- [x] 8.1 Model and storage: `Preset` in `data/` (id, name, `AppSettings` copy, `SequenceData` copy, a
      `hasSameContentAs(...)` that ignores id, name and Sounds). `PresetRepository` (plain Java over `KeyValueStore`,
      no Android dependencies): list, add, overwrite, rename, delete, find by name. Each preset reuses `StateStorage`
      through a prefixed `KeyValueStore` wrapper (`preset.<id>.`), plus the name and the id list. `KeyValueStore`
      and `AppPreferences` need a way to remove keys (delete/overwrite).
- [x] 8.2 Unit tests (JVM, in-memory store): save/load round trip, Sounds not overwritten, overwrite by name, rename
      (duplicate, empty and too long names rejected), delete, unique names ignoring case, list order, missing
      entries fall back to defaults, `hasSameContentAs`.
- [x] 8.3 `DropControllerApp`: expose the repository and `applyPreset(...)`, which copies the preset into the shared
      `settings` / `sequence` (Sounds untouched), saves both and is refused while `SequenceRunner.isActive()`.
- [x] 8.4 Drops tab layout: one row at the bottom: START takes the free width, SAVE and LOAD are icon buttons
      (tonal, round, 64 dp: the same height as START) to its right. Changed after the first version (START with SAVE
      above LOAD, then icon-sized buttons) on the user's request. Strings in `strings.xml` (used as content descriptions).
- [x] 8.5 Locking: Save and Load are disabled while `SequenceRunner.isActive()` and enabled again when the sequence
      ends (same update path as `updateStartButton`).
- [x] 8.6 Save dialog: a text field for the name (Done confirms, empty or too long name rejected with an error in the
      field, overwrite confirmation for an existing name). Commit the open fields first (`commitAll()`), then save.
- [x] 8.7 Load dialog: the list of saved presets (empty list: a message); choosing one applies it and refreshes the
      Drops tab at once. The dialog only picks; renaming and deleting are done on the Graph tab (stage 9).
- [x] 8.8 Check that loading refreshes every screen: `SettingsFragment` (switches, number of drops, Loop Mode
      fields) and `DropsFragment` (visible drops, hidden triggers) read the shared model when they start, so no extra
      code is expected; verify on a device. Verified by the user on a device.
- [x] 8.9 Run `./gradlew assembleDebug lintDebug testDebugUnitTest`; update `docs/NOTES.md`.
      Done: commands pass; `NOTES.md` has a "Stage 8 remarks" section.
      Implementation: `Preset`, `PresetRepository`, `PrefixedKeyValueStore` (+ `remove`/`removeWithPrefix` in
      `KeyValueStore`), `AppSettings.copySetupFrom`/`hasSameSetupAs`, `DropControllerApp.applyPreset`,
      `PresetRepositoryTest`, Save / Load dialogs in `DropsFragment`, `dialog_preset_name.xml`.

## Stage 9. Presets on the Graph tab (cards, Load, rename, delete)
Depends on stage 8. The current chart stays at the top of the tab; the saved presets are listed below it.

Decisions (agreed with the user):
- One card per preset: the name, its chart (`GraphModel.build` with the preset data), a Load button and a trash icon
  button next to it.
- Load applies the preset to Settings and Drops (a Toast confirms). It is disabled while a sequence runs.
- Renaming: a long press on the name turns it into an edit field. Done or leaving the field confirms. An empty name,
  a name over 40 characters or a name used by another preset is rejected with an error text in the field. Back or an
  unchanged name cancels.
- Deleting: the trash icon asks for confirmation first ("Delete <name>?", Delete / Cancel); only Delete removes the
  preset.

Steps:
- [x] 9.1 Layout and adapter-free list: `item_preset_card` (name, chart view, Load, trash) inflated into a container
      below the current chart, one card per preset; the empty state shows a short hint. `GraphCanvasView` is reused
      with the preset model. Strings in `strings.xml`.
- [x] 9.2 Load button: applies the preset (`applyPreset`), Toast, disabled while `SequenceRunner.isActive()`
      (the fragment listens to the runner in `onStart`/`onStop`).
- [x] 9.3 Rename by long press: the name `TextView` switches to a `TextInputEditText` with the rules above;
      the keyboard opens on its own; the list is rebuilt after a change.
- [x] 9.4 Delete: trash icon, confirmation dialog, list rebuilt after deleting.
- [x] 9.5 Rotation and dark mode (no state lost mid-edit is acceptable: an edit is simply cancelled on rotation).
- [x] 9.6 Run `./gradlew assembleDebug lintDebug testDebugUnitTest`; manual pass on a device with 5+ presets.

## Stage 10. Export and import of presets (JSON file)
Depends on stages 8 and 9 (the buttons live on the Graph tab).

Decisions (agreed with the user unless marked "proposed"):
- Export writes all presets into one JSON file; import reads such a file. The JSON has a `format` marker and a
  `version` number, then a list of presets (name, settings, drops, camera, flashes). Deltas are stored as direction
  and amount. Unknown or missing fields fall back to defaults and numbers are clamped by the model setters, like in
  `StateStorage`. A file that is not valid JSON or has no `presets` list is rejected as a whole (nothing imported).
- File access uses the Storage Access Framework (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT` through the
  Activity Result API), so no storage permission is needed and the user can choose any place. The picker starts in
  the Downloads folder (`EXTRA_INITIAL_URI`; honored on Android 8+, older versions open the picker's last folder).
  Default file name: `dropcontroller-presets.json`.
- Import rules, per preset of the file:
  - same name and identical content (settings except Sounds, and all drop data) as an existing preset: skipped;
  - same name but different content: saved under the name with `1` appended (`Name` becomes `Name1`); if `Name1`
    exists too, the first free number is used (`Name2`, ...). If a preset with the new name and the same content
    already exists, it is skipped, so importing the same file twice does not create copies. The name is shortened
    when needed to stay within 40 characters (proposed for these extra cases);
  - otherwise: saved under its own name.
  A Toast reports the counts "imported / renamed / skipped".

Steps:
- [x] 10.1 `PresetJson` (plain Java): write and read the format. `org.json` is a stub in JVM unit tests, so add the
      `org.json:json` artifact as a `testImplementation` through `libs.versions.toml`.
- [x] 10.2 `PresetRepository.importAll(...)`: the skip / rename-with-1 / save rules above, returns the counts.
- [x] 10.3 Unit tests: JSON round trip, invalid and unknown-version files rejected, missing fields use defaults,
      import: identical skipped, same name different content renamed (`Name1`, `Name2`), repeated import adds
      nothing, long names shortened.
- [x] 10.4 Export button on the Graph tab: system file picker (starts in Downloads, default name above), writes the
      file off the main thread, disabled when there are no presets. Toast on success; `IOException` is caught and
      reported.
- [x] 10.5 Import button on the Graph tab: system file picker (starts in Downloads, filter `application/json` plus
      `*/*` because some file managers report JSON with another type), reads the file off the main thread, applies
      the import rules and refreshes the list. Toast with the counts, or an error for a bad file.
- [x] 10.6 Update `AGENTS.md` (Product Context: presets, export/import, the `org.json` test dependency) and
      `docs/NOTES.md`; run `./gradlew assembleDebug lintDebug testDebugUnitTest`; manual pass on a device (export,
      move the file, import on a clean install, import twice).

Open questions (to collect in `docs/NOTES.md` when the stages start):
- Export is all presets in one file; a single-preset export could be added later.
- The duplicate check compares all nine drops, also the hidden ones (beyond the number of drops).
- Should a preset also be loadable from the Loop Page? Proposed: no.
- Sharing presets between phones works by moving the JSON file; there is no built-in share button.

## Stage 11. Testing without hardware (device simulator)
Goal: check the app on an emulator or without a dropController, without changing the wire protocol or the release
behavior. The Android emulator has no Bluetooth Classic adapter, so a simulated device is used instead of a real
socket.

Decisions:
- The firmware is modelled in plain Java (`logic/DeviceSimulator`), not in the app's Bluetooth code, so it can be
  unit tested on the JVM and reused by an in-process link.
- `BluetoothHelper` talks to a `DeviceLink` (input/output streams). The real path is still the RFCOMM socket
  (`RfcommLink`); `SimulatorLink` connects the same read/write threads to the simulator through pipes.
- The simulator is offered only in debug builds (`ApplicationInfo.FLAG_DEBUGGABLE`), as an extra entry in the
  Settings device list. Release builds and the real connection are unchanged.
- The simulator copies the firmware checks (`dropDataIsOK`), answers `[HELLO]`, `[VERSION]`, `[AYT]` and drain
  commands, and sends `[FTS]` after the latest STOP time (immediately after rejected data).

Steps:
- [x] 11.1 `logic/DeviceSimulator`: parse the app's messages, track valves, validate and time a sequence.
- [x] 11.2 `DeviceSimulatorTest`: hello/version/AYT, drain, accepted sequence and its finish delay, flash and
      Bulb camera timing, rejected data (missing trigger, wrong drop count), chunked and noisy input, reset.
      `SimulatorLinkTest`: the pipes and the scheduled `[FTS]`.
- [x] 11.3 `services/DeviceLink` + `SimulatorLink` (pipes and the `[FTS]` schedule); `BluetoothHelper` uses the
      link for the real socket too (`RfcommLink`) and exposes `connectSimulator()`.
- [x] 11.4 Settings: "Simulated dropController (debug)" in the device list, debug builds only
      (`isSimulatorAvailable()`), string in `strings.xml`.
- [x] 11.5 `./gradlew assembleDebug lintDebug testDebugUnitTest` passes.
- [ ] 11.6 Manual pass on an emulator: connect to the simulated device, About shows the firmware version,
      Single Sequence START -> ACTIVE -> START, Loop Mode TIMER and BUTTON, STOP/RESET, Drain.
- [x] 11.7 Superseded by 11.8: the in-memory `logic/ProtocolLog` and the debug-only overflow item "Protocol log
      (debug)" were removed as a duplicate of the file log; its live update moved to the communication log dialog.
- [x] 11.8 `logic/ProtocolFileLog` appends every message to `files/logs/protocol.log` and keeps the file under
      200 KB by dropping the oldest lines. The About tab button "Communication log" shows it in every build,
      with Share (through `FileProvider`) and Clear. The dialog updates live through `ProtocolFileLog.Listener`.

## Stage 12. Publishing (permission from Martyn Currey, author of the dropController)
Martyn agreed to the app name, the dC icon, the included firmware and a Google Play release from our own developer
account. He asked to use "V3" in the name (people tried the V3 app with the V4 controller) and to be told when the
app is published, so he can link it and the GitHub repository from the website.

- [x] 12.1 Name: `app_name` and the splash title are "dropController V3".
- [x] 12.2 About tab: note that the app is for the V3 and not for the V4, plus credits for Martyn Currey and the site.
- [x] 12.3 `applicationId` is `com.scadi.dropcontrollerv3` (the `namespace` and the Java packages stay).
- [x] 12.4 MIT `LICENSE` for the app, `firmware/README.md` for the firmware (Martyn's files, unchanged), README updated.
- [x] 12.5 Legacy `mipmap-*/ic_launcher*.webp` (Android 7.x) checked: they show the dC icon.
- [ ] 12.6 Ask Martyn which license the open source V3 uses and name it in `firmware/README.md`.
- [ ] 12.7 Release signing (keystore outside the repository), `bundleRelease`, decide on `isMinifyEnabled`.
  Done so far: signing config read from `keystore.properties` or `DROP_*` env variables, `./gradlew buildApks`
  collects debug and release APKs in `build/dist/`. Open: create the real keystore, `bundleRelease`, minify.
- [ ] 12.8 Store listing: description (V3 only, not for V4), screenshots, 512x512 icon, feature graphic.
- [ ] 12.9 Privacy policy and the Data safety form (no data is collected; Bluetooth permissions; file picker export).
- [ ] 12.10 Check the Google Play requirements for a new personal developer account (closed testing etc.).
- [ ] 12.11 After publishing, send Martyn the Play Store link and the GitHub link.

## Stage 13. Informative Bluetooth device picker
- [x] 13.1 Rows with an icon for the kind of the device (`logic/BluetoothDeviceKind`: HC-05/HC-06 name, serial module,
      phone, computer, audio), name, address and a hint for devices that look like a dropController.
- [x] 13.2 The device used last time is saved (`StateStorage.saveLastDevice`, a device preference kept by RESET), listed
      first, highlighted and marked with a check.
- [x] 13.3 An empty list opens a dialog that explains the pairing (PIN 1234) with a button to the system Bluetooth settings.

## Stage 14. BLE transport (BT05 / HM-10 style modules)
Goal: work with a standard HC-05/HC-06 (Bluetooth Classic, as now) and also with a BLE UART module such as the BT05
(JL chip, service `0xFFE0`, characteristic `0xFFE1`: NOTIFY, READ, WRITE, WRITE WITHOUT RESPONSE). Checked with
nRF Connect and Serial Bluetooth Terminal: `[AYT]` gives `[YIA]`, `[VERSION]` gives `[V,dC3_AS25006,...]` at 9600
baud, so the firmware is not changed. The wire protocol is not changed either; only the transport is new.

Decisions:
- Both transports stay. The Classic path (`ConnectThread`, `RfcommLink`) is not changed; BLE is a second
  `DeviceLink` (`BleLink`) that ends in the same `BluetoothHelper.connected(...)`.
- Transport rule (`logic/BluetoothTransport.forPairedDevice`): a paired device of type LE only uses BLE; CLASSIC, DUAL and
  unknown types use RFCOMM; a device found by the BLE search uses BLE. No automatic fallback.
- A BLE module is usually not paired, so the device picker has a "Search BLE modules" button that scans for a few
  seconds and lists the modules found (service `0xFFE0` or a name such as BT05 / HM-10).
- The last used device is saved together with its transport; values saved before this stage are read as Classic.
- No MTU request: packets stay at 20 bytes, the longest app message is 13 characters. Longer replies from the device
  arrive in several notifications and `MessageFramer` joins them.
- The communication log gets a `# transport: RFCOMM` or `# transport: BLE` line and the GATT events.

Steps:
- [x] 14.1 `logic/ByteQueueInputStream`: blocking `InputStream` fed by the GATT callbacks; `close()` ends the stream.
- [x] 14.2 `logic/BleChunker`: splits a message into packets of at most 20 bytes.
- [x] 14.3 `logic/BluetoothTransport`: the transport rule, and the device-key format for the saved last device.
- [x] 14.4 JVM tests for 14.1-14.3, plus a simulator round trip through 20-byte packets.
- [x] 14.5 `services/BleLink`: `connectGatt`, services, `FFE0/FFE1` (fallback: any notify + write characteristic),
      notify through the CCCD, one write at a time, one retry after GATT error 133, GATT events in the log.
- [x] 14.6 `BluetoothHelper.connectBle(...)`, transport line in the log.
- [x] 14.7 `services/BleScanner` and the "Search BLE modules" button and list in the device picker.
- [x] 14.8 Manifest (`bluetooth_le` feature not required), location permission up to API 30,
      `BluetoothDeviceKind` knows BT05 / HM-10 / JDY.
- [x] 14.9 Docs: `PROTOCOL.md`, `AGENTS.md`, `NOTES.md` (what is not tested on a device).
- [x] 14.10 `./gradlew testDebugUnitTest assembleDebug lintDebug` passes.
- [ ] 14.11 Manual pass on a phone with the BT05: search, connect, About shows the firmware, a sequence runs,
      `[FTS]` arrives, disconnect and reconnect, a long idle time (the terminal lost the link after about 3 minutes).

## Stage 15. Project tooling: CI and repository hygiene
Goal: a clean build in CI and a repository without per-machine files. Branch: `feature/gradle-updates-tasks`.

Decisions:
- CI runs on `ubuntu-latest` with `gradle/actions/setup-gradle` and one step, `./gradlew assembleDebug check`.
- `.idea/` is not tracked (ignored as a whole). Files only one developer needs (V4 circuit images, `.opencode`) go to
  `.git/info/exclude`, not to `.gitignore`. The V4 circuit image is not part of the repository (V4 is a different
  device; the image belongs to Martyn Currey).
- `gradlew` is executable in the git index, otherwise the Linux runner fails with "Permission denied".
- No Gradle alias tasks: the standard tasks and `buildApks` are enough.
- The firmware files, `firmware/README.md` and `docs/PROTOCOL.md` are not changed by this stage. A firmware build
  script (`build.ps1` with a toolchain setup) was written and dropped from this branch: it is Windows-only and could not
  be tried without the Arduino IDE. Bring it back as a separate change only after it was run on a machine with the IDE.

Steps:
- [x] 15.1 BLE branch (`bugfix/search-ble-button`) merged into `main`; this branch rebased on it. Its build passes.
- [x] 15.2 CI workflow, `gradlew` mode, `.idea/` untracked, `.gitignore` cleaned up, `AGENTS.md` (AGP 9.5.3, CI).
- [x] 15.3 Open the pull request and check that CI is green on GitHub. Pull request #10 and the push of `6303912` to
      `main` both ran CI (CI#1, CI#2) and are green (seen on the GitHub Actions page on 2026-12-02).

Later:
- [ ] 15.4 Decide whether to mask the MAC address and phone model in the shared `protocol.log`.
- [ ] 15.5 JVM tests for the choice of the serial characteristic (`BleLink`) and the scan filter (`BleScanner`):
      move the pure logic to `logic/`.
- [ ] 15.6 Check `BleLink.writePacket`: `results.clear()` before a write can drop a late confirmation of the
      previous packet after a timeout. Confirmed by the audit of 2026-12-02; moved to 16.5.
- [ ] 15.7 Release signing: `keystore.properties`, signed `buildApks`; raise the version only after 14.11.
- [ ] 15.8 Ask Martyn Currey about the firmware license (12.6).
- [ ] 15.9 Firmware build script (see the decision above).

## Stage 16. Fixes from the audit of 2026-12-02
Baseline: `./gradlew check --rerun-tasks` passes (211 JVM tests, lint 0 errors and 2 warnings: `OldTargetApi`,
`GradleDependency`); CI is green on `main`. The `androidTest` classes have never been run. The findings come from
reading the code; none was reproduced yet. Details: "Stage 16 remarks" in `docs/NOTES.md`.

Verification policy (a compromise between cost and confidence):
- Plain Java (`logic/`, `config/`, `data/`): write a failing JVM test first, then the fix, then show it green.
- Android-only code (no mocking library, no Robolectric): extract the decision into `logic/` when it is small and
  testable; otherwise describe a manual repro (steps, expected, observed before and after) in the commit message.
- One commit per finding (or per closely related group). Before each commit run
  `./gradlew assembleDebug lintDebug testDebugUnitTest`. The test count must not drop below 211 and lint must not
  get new warnings.
- CI (`.github/workflows/ci.yml`) must be green on GitHub for the pull request; put the run link in the description.
- A short valve-safety table (step 16.1) decides the order of the fixes.
- Real `protocol.log` files from a device do not exist yet. When they appear (HC-06 and BT05), replay them in a JVM
  test; until then the `DeviceSimulator` and the firmware sources are the reference.
- Not done now (revisit before the Play release, stage 12): mutation testing, fuzzing, JaCoCo, SpotBugs, a
  multi-API emulator matrix, a second independent reviewer, dependency and secret scanning.
- Behavior questions are not decided silently; they go to the user (16.11 was decided on 2026-12-02).
- Do not change message formats and do not edit `firmware/`.

Steps:
- [x] 16.0 Why `./gradlew check --rerun-tasks` hung: not reproduced. It finished three times (36-98 s) and the baseline
      above is recorded. The first stall is unexplained; what to do if it comes back is in `docs/NOTES.md`.
      Left: put the baseline numbers into the pull request description.
- [x] 16.1 Valve-safety table in `docs/NOTES.md` (read from the firmware sources, not measured). Findings that change
      this plan: a running sequence cannot be stopped or interrupted from the app (the firmware does not read the
      serial ports during `makeDrops()`), so the old wording of 16.3 was wrong; the real valve hazard is a drain
      valve left open after a lost link, because the firmware has no timeout.

Batch A, device behavior. Order of work: 16.3, 16.4, 16.5, 16.6, 16.2 (valve safety first, then the write path, then
the Loop Page):
- [ ] 16.2 Loop Page: `android:keepScreenOn` in `activity_loop.xml`; add `uiMode|fontScale|locale|layoutDirection|
      density|smallestScreenSize` to `configChanges`; `launchMode="singleTop"` or a disabled START button after the
      first tap (two pages can open); `onSendSequence` tells "sequence already running" apart from "not connected".
      Files: `LoopActivity`, `DropsFragment.java:427`, manifest.
- [x] 16.3 Drain tab and open valves (the one real valve hazard, table row 5):
      - `logic/OpenValveTracker` (plain Java, `OpenValveTrackerTest`, 14 new tests; written first, red, then green)
        keeps the valves that may be open: marked when `[O<v>1]` was written, cleared by `[O<v>0]` / `[OX]`. It is owned
        by `BluetoothHelper` (`getOpenValveTracker()`), so it outlives the Drain tab and the connection;
      - a lost link keeps the marks: `BluetoothHelper.valvesLeftOpen()` raises one notice, `MainActivity` shows a dialog
        ("Valve N may still be open ...") and the Drain tab shows a warning card and keeps the switches on until a close
        command was written; the switches no longer clear silently;
      - the switches and CLOSE ALL are disabled while `SequenceRunner.isActive()`, with a hint card; `onPause` sends
        `[OX]` only when no sequence runs (it would be thrown away then);
      - `[OX]` in `onPause` stays.
      Beyond the wording above (decide if you want it kept): `BluetoothHelper.disconnect()` writes `[OX]` before `[BYE]`
      when a valve may be open (an existing message, no format change); and replacing a connection by a new `connect*`
      also counts as a lost link for the notice.
      Android-only parts (manual check, with 14.11 / 16.13): open a valve, switch the device off, see the dialog and
      the warning on the Drain tab; reconnect, press CLOSE ALL, the warning goes; start a sequence, the Drain tab is
      locked and shows the hint.
      Whether to send `[OX]` after every connect is question 16.14.
- [ ] 16.4 Failed write: `ConnectedThread.write` reports success; `sendAll` stops at the first failure and tells
      `SequenceRunner`, which ends the sequence with an error instead of waiting for `[FTS]`. Keep the decision in a
      small `logic/` class so it has a JVM test.
- [ ] 16.5 `BleLink.writePacket` (15.6): remove `results.clear()`; after a write timeout close the link, so a late
      confirmation cannot be taken for the next packet. Put the "write in flight" rule in `logic/` if possible.
- [ ] 16.6 `BluetoothHelper.disconnect()`: `closing.cancel()` waits behind a blocked write in the single write
      executor. Close the socket outside that queue (a short watchdog on the main handler).

Batch B, release and robustness:
- [x] 16.7 Manifest and backup: `uses-feature` `android.hardware.location` and `android.hardware.location.gps` with
      `required="false"`; `logs/` excluded in `backup_rules.xml` and `data_extraction_rules.xml` (cloud backup and
      device transfer; the `TODO` is gone). The merged manifest of `assembleRelease` contains both features.
      Left open: whether the last device (a MAC address) should be restored on a new phone; it is currently backed up
      with the shared preferences, and a stale address only makes the "last device" row point to a missing device.
- [x] 16.8 `MainActivity`: Bluetooth permissions are requested only when `savedInstanceState == null`; empty
      `grantResults` means cancelled (no "granted" toast). Android-only: manual check by rotating the phone while the
      permission dialog is open.
- [x] 16.9 `DropsFragment`: the overwrite confirmation dialog is kept in a field and dismissed in `onDestroyView`.
      Android-only: manual check by rotating the phone while "Overwrite?" is shown (no leaked window in the log).
- [x] 16.10 Small fixes, each with a JVM test where the code is plain Java: `PresetRepository.rename` for an unknown
      id; `ProtocolFileLog.clear()` creates `logs/`; a newline in a received payload; `getBondedDevices()` null;
      `cancelDiscovery()` in its own `try`; the `connected` event and state set before `thread.start()`;
      `DeviceSimulator` on `S` must not reset the counters (the firmware does not).
      Done, with JVM tests that failed first: `PresetRepository.rename` returns the new `NameCheck.NOT_FOUND` for an
      unknown id; `ProtocolFileLog.clear()` creates `logs/`; a line break in a payload is replaced by a space;
      `DeviceSimulator` keeps its counters on `S`. Android-only: `getBondedDevices()` null is an empty set,
      `cancelDiscovery()` has its own `try`, the `connected` event and state are set before `thread.start()`.
- [x] 16.11 RESET keeps the Sounds switch (decided by the user on 2026-12-02), like the theme and the last device.
      `AppSettings.resetToDefaults()` no longer sets Sounds; `DeltaTest.appSettings_resetToDefaults_keepsSoundsSwitch`
      failed before the fix; `AGENTS.md` says that Sounds and theme are kept by RESET.
- [ ] 16.14 Question for the user (no code before the answer): after every connect, should the app send `[OX]` right
      after `[HELLO]`? It uses an existing message, so no format changes, and it closes a drain valve left open by a
      lost link. Cost: it is thrown away if the device still runs a sequence, and a user who connects on purpose to a
      running drain test would see the valve close. Related, not part of this question: after an aborted sequence
      (table row 2) the firmware keeps partial data; sending `[EOD]` to clean it could start a full sequence if only
      `[EOD]` was missing, so do not add it without a decision.
- [ ] 16.15 Tell Martyn Currey about the firmware observations of the valve-safety table (no timeout for a drain valve,
      `numDrops` not reset by `S...`, `dropCommand` has no bounds check). `firmware/` stays unchanged.
- [ ] 16.12 Run `androidTest` once on one emulator (`LogDialogsSmokeTest` has never run) and note the result here.
- [ ] 16.13 Update `AGENTS.md` and this file; manual pass on a device for batch A (Loop Page with the screen off,
      Drain tab, a disconnect during a sequence), together with 14.11.

Backlog (not scheduled, only if time allows): `BleScanner` name from the scan response, location service check on
API 30 and below, `strings.xml` for scanner failure reasons; `ByteQueueInputStream.close()` clears the queue;
`PresetJson` `optInt` / `null` handling on Android and surrogate pairs in names; `PresetRepository.importAll`
repeated reads and batched preference writes; Sounds and theme keys written inside every preset; `ToneGenerator`
release; `dropViews` / `dropRows` cleanup; connection error toast on Graph and About; communication log dialog on
rotation; accessibility of `GraphCanvasView` and the number-of-drops row; import group in
`DropControllerApp`; `ACCESS_FINE_LOCATION` requested lazily.

## Out of scope
- Drop data validation (the original app has none).
- New behavior not present in the original app.
