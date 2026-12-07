# Changes in this fork

Stability fixes on top of upstream v2.7.0. None of these could be tested on a device before
release; they come from reading the source.

## Fixes

- **App-wide freeze while the game is suspended.** The X server writes to its clients over blocking
  sockets. A suspended game never reads, so once the socket filled up (trackpad movement or pad
  buttons while paused) the write blocked forever with the X server locks held, on the UI thread.
  The app froze, including its Resume button. Output for a suspended game is now held in memory and
  sent on resume, and pointer movement is dropped while suspended.
- **Game left frozen behind an unlabeled button.** The container used the "manual" suspend policy,
  so every time the app lost the screen or the menu opened, the game stayed stopped until a small
  white button was tapped. It now uses "auto": the game resumes by itself.
- **Pad buttons going dead (System, Close).** A pad button whose key was still marked as held was
  ignored until the pad was rebuilt. System and Close both send Escape, so they could block each
  other. A press now always goes through.
- **Audio never coming back after a pause.** A failed or timed-out PulseAudio pause/resume left the
  sink suspended for the rest of the session. Resume now always un-suspends and retries.
- **Stale pause state** from a session closed while suspended is cleared before the next launch.
- **Activity restarts mid-game** on display, density, font size and dark mode changes are avoided.
- **Low storage guard.** The launcher refuses to start the game with almost no free storage, since
  cut-short writes break the Wine prefix and destabilize the device.
- **Old update APKs** in the app cache are deleted instead of piling up.

## Performance

- A **Frame cap** setting on the launcher, per game (30, 45, 60, 90, 120 or "Game's own"). It
  defaults to 60 fps, with 30 in the background, to limit heat and thermal throttling over long
  sessions. The launcher writes it into Config.wtf at each launch; "Game's own" leaves WoW's
  settings alone.
- X output buffers grow geometrically instead of being recopied on every write when full.

## Other

- The in-app updater checks this fork's releases, so an upstream release does not replace these fixes.

## Added after review (2.7.0.1)

- **The X server never blocks on a client that is not reading**, suspended or not. Output that does
  not fit in the client's socket is kept in order and sent by a background thread. This covers the
  game being busy (loading screens, long hitches) while input keeps arriving, which previously could
  hang the UI thread. Pointer motion is dropped while a client is far behind.
- Held-back output is discarded when a client disconnects, so it can never be written to a reused
  file descriptor.
- Key auto-repeat pauses while the game is suspended.
- The second-screen pad is rebuilt if Android dismisses it after a display change.

## Diagnostics and comfort (2.7.0.1)

- **Freeze reports.** If the app stops responding for more than four seconds, a report of what every
  thread was doing, plus free memory and storage, is written to
  `Android/data/app.aynthorwow/files/freeze_logs/` (the newest five are kept).
- **Low storage warning during play** (under 200 MB free), and the launcher shows free storage.
- **The game is stopped 1.5 seconds after the app loses the screen**, not at once, so brief
  interruptions no longer stop and restart it.
- **Memory log.** Every five minutes of play a line with free device memory, the game's memory use
  and free storage is added to `freeze_logs/memory.log`, and a warning appears when Android reports
  the device low on memory.

## 2.7.0.2: Battle.net login error BLZ51914400

Based on the description in jaredgei/wow-forever-android issue 57 (no code was published there, so this is an independent implementation of the idea).

- Every install shared the one `MachineGuid` baked into the Wine prefix image, and the Windows computer name was the device's IP address, so it changed with every network.
- New `InstallIdentity` generates once per install, and stores in `files/wow_identity.properties`: a random MachineGuid, a computer name of the form `DESKTOP-XXXXXXX`, a volume serial, a ProductId and an InstallDate.
- Before every Wine start the values are written to the prefix (`system.reg` and `drive_c/.windows-serial`), so they survive a prefix re-extraction.
- The `gethostname()` shim returns the stored computer name (env var `GAMENATIVE_HOSTNAME`) instead of the IP address.
- Not implemented: the optional "type the credentials with human-like timing" idea from the issue.
- Untested on a device.

## 2.7.0.3: top screen and right side up

- If the launcher is opened on a secondary screen (the Thor's bottom screen), it reopens itself on the primary (top) screen. This is skipped while a game is running.
- The game uses fixed landscape instead of sensor landscape, so the tilt sensor can no longer flip the picture upside down.
- Untested on a device. Assumes the Thor reports its top screen as Android's primary display.

## 2.7.0.4: crash between login and the character screen

- 2.7.0.2 made `gethostname()` return the fixed computer name, but nothing could look that name up, so a program asking for its own address got an error instead of the device address. The shim now answers lookups of the fixed name (`getaddrinfo`, `gethostbyname`, `gethostbyname_r`) with the device's address, as before the change.
- The shim was run on Linux with a test program; not tested on a device.

## 2.7.0.5: the crash at game start, found by independent QA

- Cause: `libwinlator.so` and `libgamenative_dns_v4mapped.so` are shipped as prebuilt files and Gradle never compiles the C sources. The non-blocking write added in 2.7.0.1 therefore had no native code in the APK, and the first X server reply after the game started threw `UnsatisfiedLinkError`, which closed the whole app. Every build from 2.7.0.1 to 2.7.0.4 had this.
- For the same reason the `gethostname()` changes of 2.7.0.2 and 2.7.0.4 never reached the APK: only the registry and volume serial half of the login fix was active in those builds.
- Fix: the non-blocking send lives in a new small library, `libxnonblock.so` (`cpp/fork/xnonblock.c`), and the CI workflow now compiles it and the DNS shim with the NDK and checks their symbols and their presence in the APK. If `libxnonblock.so` is ever missing, the app falls back to the original blocking write instead of crashing.
- A client that stops reading for good is dropped after 32 MB of held-back output instead of growing without limit.
- The change to `xconnector_epoll.c` was reverted, since that file is not compiled.
- Compiled on CI; not yet run on a device.

## 2.7.0.6: close the app when the game exits

- New launcher switch "Close app when game exits", on by default. After Exit Game in WoW the launcher closes itself, so the device returns to whatever started it (Cocoon, the home screen) instead of the "Launch WoW" screen.
- How: the original app restarts its own process after every game session (a used session cannot be reused). With the switch on, that restart is replaced by closing the activity and ending the process.
- The app stays open (restarts to the launcher as before) when the game never showed a window, or ended with an error status before its window had been up for a minute, since that is a failed launch.
- Quitting through the launcher's own in-game menu is unchanged.
- An independent review caught that the first version of this change lost a race against the restart and would not have closed the app; this is the corrected design. Not yet run on a device.

## 2.7.0.7: settings backup and a System button that survives the Escape bug

- Settings backup. The launcher keeps zip backups in `LauncherBackups` inside the game folder (shared storage, so they survive uninstalling the app). A backup holds the launcher's switches and frame cap, the button pad layout and remaps, and the game's `WTF` folder (key bindings, interface and addon settings, macros). The saved login is never included.
  - Automatic: once a day, when the game is launched. The newest 7 automatic and the newest 5 manual backups are kept, each kind separately.
  - Manual: "Back Up Settings" and "Restore Settings" under the Play button. Restore asks which backup, backs up the current state first (and changes nothing if that fails), and restarts the launcher. The game folder location is not changed by a restore.
- System button helper (launcher switch, on by default). WoW has a client bug where Escape stops opening the game menu after some hours, which also kills the pad's System button. The launcher now installs a tiny addon, `ThorSystemButton`, into the game's `Interface/AddOns`. It binds Ctrl+Alt+Shift+F10 to a secure click on the game's own menu icon, and the System button sends that combination. Tapping System twice quickly sends plain Escape as before, in case the addon is not loaded; that is also how to send Escape on the login and character screens, where addons do not run. Turning the switch off removes the addon. A System button that was remapped in the pad settings is left alone.
- Compiled on CI; not yet run on a device. The addon in particular could not be tried in the game.

## 2.7.1.0: optimized build

- The published APK is now a non-debuggable build ("optimized" build type). Until now the fork shipped debug builds, which Android runs with fewer optimizations. The code is the same as the debug build: no shrinking or renaming, so nothing reached by name from native code can go missing.
- Signed with the same key as before, so it installs over earlier fork builds. CI checks the signature, the native libraries and the non-debuggable flag.
- With a non-debug build the app logs less to logcat. The freeze and crash logs written to files are unaffected.
- Compiled on CI; not yet run on a device.

## 2.7.1.1: System button helper, second attempt

- On a Thor the helper of 2.7.0.7 did not open the menu. The cause is not known yet. The current game client refuses scripted clicks on some of its own buttons, which would explain it, but this could not be confirmed.
- The addon now checks whether the press changed anything, and if not opens or closes the game menu itself. Addons may only do that outside combat; in combat a quick double tap on System still sends Escape.
- The key combination changed from Ctrl+Alt+Shift+F10 to Ctrl+Shift+F7: Windows programs can read Ctrl+Alt as AltGr, and F10 is a Windows system key, so the old one may never have reached the game as intended.
- The addon's version line now lists the patch levels around the installed game version, in case the game was refusing the addon as out of date.
- The addon writes short lines to chat ("ready", "System press received", "opening the menu directly"), so it is possible to see how far a press gets.
- The Lua was run against stand-in functions on a PC; not tried in the game.

## 2.7.1.2: faster exit

- What made exit slow: after Exit Game the app waited for Wine's whole desktop to wind down by itself, which only happens after every helper program the game started has ended, plus Wine's own delay. The existing shortcut for this (watching the process list once the game window closes) never worked for WoW, because it asks a helper that is not started for ARM64 clients.
- Now, when the game's window closes, the app watches the game's own process through /proc, four times a second. As soon as that process has ended (seen running first, then missing twice in a row), the session is shut down. At that point the game has finished saving, so its settings are not at risk.
- The game's process is noted when its window appears, and it counts as running for as long as it exists in any form that could still write.
- A game that only recreates its window (for example after a graphics change) keeps its process and is left alone. If the game's process cannot be recognized, nothing changes and exit works as before.
- The launcher shows a line such as "Last exit: 1.2 s from the game's window closing to shutdown (the game's process ended)", so a slow exit can be traced without logs.
- An independent review found that the first version of this change would have had no effect; this is the reworked version. Compiled and unit tested on CI; not yet run on a device.

## 2.7.1.3: fixes from the master QA

Two independent reviews of the whole fork found no blocking problem. Fixed from their findings:

- A game that finished starting while the app was briefly not in front (a system dialog, the notification shade) was paused at once, and coming back within a second and a half did not resume it, leaving it stopped behind "Launching game". Coming back now resumes it.
- A release can only be published from the main branch, and CI checks that the published APK carries the fork's fixed signing key, not just the same key as the debug build.
- Known and left as is: published APKs are signed with the key that is in this repository (as upstream's debug builds are), so the signature does not prove who built an APK. Only install APKs from this repository's releases page or the in-app updater.
- Compiled on CI; not yet run on a device.

## 2.7.1.4: launch timing, backup off the launch path, graphics presets

- **Launch timing.** The launcher shows a line such as "Last launch: 24.3 s from Play to the game's first window (preparing 1.8 s, setting up 3.0 s, Wine and game starting 19.5 s). Slowest preparing step: drivers and components, 1.1 s." It shows which part of a launch is worth speeding up, without reading logs. The clock stops when the game's first window appears, which is before the login screen can be used. Nothing was made faster on a guess.
- **The daily settings backup no longer runs during a launch.** It starts in the background when the launcher comes up. At that point the game is not running and has saved its settings when it last exited. A launch waits for it only if it is still running when Play is pressed, and for 20 seconds at most. Leftovers of a backup that was cut short are removed before the next one.
- **Graphics presets (Forever and Retail).** A "Graphics" choice on the launcher: Unchanged (the default), Battery, Balanced, Quality. A preset is written into the game's settings once, at the next launch; the launcher says so while one is waiting. After that the launcher does not write the preset again, also not when the same preset is picked again later, so changes made in the game's own Graphics menu stay. One exception, as before this version: a setting the game removes from its settings file because it is back at the game's default is put back at launch, now with the preset's value. It sets view distance, environment detail, ground clutter, shadows, water, particles, ambient occlusion, depth effects and texture filtering. Battery also turns fog effects, secondary lighting and edge smoothing down; the other two leave those as they are. Resolution, render scale, texture resolution, spell density and the frame cap are never touched. "Unchanged" writes nothing, so it does not undo an earlier preset. "Quality" is sized for a handheld: mostly the menu's middle levels. The Classic clients have a different Graphics menu and do not get the choice. The setting names and ranges were checked against the game's interface code; the presets were not tried in the game, and the far clip values are an estimate.
- **Background shader compiling: no change.** The bundled DXVK is an ARM64 build of 2.4.1. Its DLLs do not contain the "async" option, so switching it on would do nothing. On a driver with pipeline libraries, which Turnip has in its source, this DXVK version already compiles shaders when the game loads them and not when they are first drawn. Whether that is active on the device was not checked.
- Two independent reviews. The first found that an earlier version, which made the backup while the app was closing, could be cut short again and again with a large settings folder and could end a launch started in those seconds; the backup was moved to the launcher's start for that reason. It also found that a preset could be partly undone at the following launch. The second checked the setting names and values against the game's interface code, which led to lower ground clutter and particle values, no forced edge smoothing, and no presets for Classic.
- An independent review found no blocker; from it, the extra multi-finger gestures were turned off and kept gestures always show the pointer.
- Compiled and unit tested on CI; not yet run on a device.

## 2.7.1.5: tap the screen to click

- **"Tap screen to click"** on the launcher, per game, on by default. A tap on the game screen now clicks exactly under the finger, so a quest button ("Complete Quest", "Accept") or a bag can be tapped instead of steered to with a stick. Before, the game screen worked like a laptop touchpad: a finger moved the pointer from where it was, and a tap clicked wherever the pointer already was.
- Gestures: tap = left click (sent when the finger lifts); long press (0.4 s) = right click, to talk to an NPC or loot; drag = hold the left button (move an item, turn the camera); two-finger tap = right click; pinch = zoom. Double-tap is off, so two quick taps on two buttons stay two single clicks. Two-finger drag (arrow keys, which would walk the character) and the three-finger gestures are off. The pointer stays visible for the sticks.
- This uses the touchscreen mode the game session already had (the in-game menu's touchscreen switch); the launcher now turns it on at launch. Gestures changed in the game's own touch settings are kept (with the pointer made visible). The launcher switch wins over the in-game touchscreen and "disable mouse" switches at each launch. Switching it off on the launcher brings back the touchpad behaviour at the next launch.
- An independent review found no blocker; from it, the extra multi-finger gestures were turned off and kept gestures always show the pointer.
- Compiled and unit tested on CI; not yet run on a device.

## 2.7.1.6: quicker typing on the pad keyboard

- **The key goes to the game first.** On each key press the pad keyboard used to vibrate and open its letter pop-up before sending the key. Both are calls into the Android system that can take several milliseconds each on a busy device, and the pop-up added and later removed a whole window for every key. The key is now sent the moment the finger lands; vibration and pop-up follow.
- **The letter pop-ups are reused.** Two pop-up windows are kept while typing and only moved and refilled, instead of a new window per key. They are taken down after 3 seconds without typing and when the keyboard closes.
- **Shift, Ctrl, Alt and Caps no longer re-draw the whole keyboard.** Only keys whose label or colour changes are updated.
- What is left is the game itself: it reads keys once per frame, so at the 60 fps cap a letter shows up to one or two frames (about 17 to 33 ms) after the key, plus the time to draw that frame. Nothing was changed there.
- Not yet run on a device.

## 2.7.1.7: camera stick after closing the map

- **Right stick stops turning the camera after the map closes.** With the game's gamepad support on, the map turns on the game's own gamepad cursor and turns off the stick camera. Closing the map with a key (the second screen's Map button sends M) sometimes left it that way, so the right stick steered a cursor nobody saw until R3 was clicked twice. The launcher now installs a small addon, "Thor Camera Fix", that turns the stick camera back on shortly after the map closes, unless another window that wants the cursor (bags, a game window, spell targeting) is still open or the cursor was turned on by hand. It only acts when the game cursor is still on, so a pointer used by touch or mouse is left alone. It prints "Thor Camera Fix: gave the right stick back to the camera." in chat the first time it acts in a session.
- Cause found from the game's interface code and gamepad addons; not reproduced on a device. An independent review found no blocker; from it, the addon now uses the same "may I turn the cursor off" check as the game's own windows and only turns the stick camera on when it just turned the cursor off.
