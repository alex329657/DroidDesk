# DroidDesk — Galaxy Z Fold7 build

A fork of [orailnoor/DroidDesk](https://github.com/orailnoor/DroidDesk) (GPL-3.0) tuned for the
Galaxy Z Fold7 (Snapdragon 8 Elite for Galaxy, Adreno 830, One UI 8). Everything also works on
other phones; the Fold-specific parts simply stay inactive there.

## What changes

| Area | Upstream | Fold7 build |
|---|---|---|
| Fold / unfold | X screen keeps one fixed 150 % scale | Per-panel profile, applied live without restarting the session: cover 150 %, main screen 125 % (more desktop, same physical widget size), monitor/DeX 100 % |
| Fonts & cursor | Xft DPI 140, cursor 32 everywhere | DPI/cursor pushed to XFCE on every profile change (96 DPI / 24 px on a monitor) |
| Flex mode | — | Half-open like a laptop: desktop moves to the top half, bottom half becomes a trackpad |
| Refresh rate | One UI usually keeps the SurfaceView at 60 Hz | Tags the X11 surface with the panel's maximum rate (120 Hz while it draws; the LTPO panel still idles down on a static desktop). `force_max_refresh` pins the fastest display mode permanently |
| Adreno 830 | Generic Turnip + Zink | `TU_DEBUG=sysmem` on Adreno 8xx (GMEM hangs/glitches on gen8 Turnip), GPU self-test after start, automatic fallback to llvmpipe if Zink cannot get a context |
| DeX / USB-C monitor | Works, phone scale | Detected as an external profile (100 %, 96 DPI); the activity handles display moves in place instead of being recreated |
| Session survival | README note | One-time in-app checklist: child-process restrictions, battery "Unrestricted", "Apps on cover screen → Always" |
| Updates | upstream releases | Follows this fork's releases (`--dart-define=DROIDDESK_REPO`) |

The package name stays `com.orailnoor.droiddesk` because the relocated Termux bootstrap
hard-codes that prefix. That means this build **replaces** the upstream app (uninstall upstream
first; your Linux files are deleted with it, so back them up).

## Building

No local toolchain needed: push this branch to your GitHub fork and the
`Build DroidDesk (Galaxy Z Fold7)` workflow produces the APK as a run artifact. Pushing a tag
such as `v1.3.2` also publishes a release, which the in-app updater then follows.

For in-place updates, add a release key as repository secrets once
(`DROIDDESK_KEYSTORE_BASE64`, `DROIDDESK_KEYSTORE_PASSWORD`, `DROIDDESK_KEY_ALIAS`,
`DROIDDESK_KEY_PASSWORD`); see RELEASING.md for creating the key.

Local build: `cd app && flutter build apk --release --dart-define=DROIDDESK_REPO=<you>/DroidDesk`.

## One-time phone setup

1. Developer options → **Disable child process restrictions** → on.
2. Apps → DroidDesk → Battery → **Unrestricted**.
3. Display → **Continue apps on cover screen** → **Always** (otherwise folding stops it; One UI 9 has one switch for all apps, older versions list DroidDesk separately as "Apps on cover screen").

The app shows this checklist on first start until it is done or dismissed.

## Tuning and troubleshooting

- Profiles are stored in the `fold7_display` shared preferences (`cover_scale`, `inner_dpi`,
  `external_cursor`, …). `FoldDisplayProfile.save()` is the hook for a future settings screen.
  The same file holds `high_refresh` (default on: 120 Hz vote for the X11 surface) and
  `force_max_refresh` (default off: pin the display mode at 120 Hz, costs battery when idle).
- If the GPU self-test switched you to software rendering it writes
  `~/.config/droiddesk/force-llvmpipe`. After a Mesa update (`pkg upgrade`), delete that file
  and restart the desktop to try Turnip again. You can also create it yourself to force
  llvmpipe. The self-test retries three times; timeouts while the desktop is still starting do
  not trigger the fallback.
- Adreno 8xx runs Turnip with `TU_DEBUG=sysmem` (stable, slower). To try the faster GMEM path
  on a newer Mesa: `touch ~/.config/droiddesk/turnip-gmem` and restart the desktop; delete the
  file if the desktop hangs or shows artefacts.
- Software rendering (llvmpipe) uses all cores but two (`LP_NUM_THREADS`, 6 on the Fold7) so
  Android stays responsive and the phone throttles later.
- Turnip gen8 support for Adreno 830 is still young; the packaged Termux Mesa may not include
  it yet. The fallback keeps the desktop usable either way.
- Chroot (rooted) mode gets the display-profile and Flex-mode features; the GPU changes apply
  to the default non-root runtime.

## Issues found on a real Fold7 and how they were fixed

Tested on SM-F966B (12/512 GB), Android 17, One UI 9, non-root runtime.

| Problem | Cause | Fix |
|---|---|---|
| **Black desktop after coming back** from the app store, the Android home screen or Flex mode. X kept rendering (buffers of the right size), the screen stayed black. | Back finished `DesktopActivity`. Reopening created a new instance that re-attached the singleton `LorieView` to the *live* X11 connection ("reused live X11 service"); that path never shows frames (native `libXlorie`, no source). A fresh connection and a surface change inside one activity both work. | Back now brings `MainActivity` to the front and keeps the desktop alive under it; every desktop launch uses `FLAG_ACTIVITY_REORDER_TO_FRONT` when one is open (`MainActivity.desktopIntent()`). The reuse path is still there if Android itself destroys the activity. |
| **`apt` breaks after an update**: `unable to execute installed coreutils package post-installation script … No such file or directory`, then every `apt install` fails. | Termux maintainer scripts start with `#!/data/data/com.termux/files/usr/bin/sh`. `droiddesk-relocate-shebangs` rewrites them after each dpkg run, but `patchShebangs(force = true)` (run after every in-app upgrade) also rewrote the prefix *inside the relocator*, so `old_prefix` became the new prefix and the relocator did nothing. | The relocator keeps the Termux prefix as split literals (`"/data/data/com.termux""/files/usr"`), and `patchShebangs` skips it. The script is rewritten on every session start, so existing installs heal by themselves. Manual repair: `droiddesk-relocate-shebangs --all && dpkg --configure -a`. |
| **Soft keyboard covers the terminal prompt.** | The desktop window is edge-to-edge, so `adjustResize` never shrinks it. | The keyboard + extra-keys height is reserved as a bottom content inset of the X screen (the same mechanism as Flex mode; the larger inset wins). A maximized window keeps its last line above the keyboard. |
| Cursor hard to find on both panels (thin I-beam over a dark terminal). | 32 px cursor, no cursor theme set. | 48 px on cover/inner, themed cursor (Adwaita, breeze, DMZ) via xsettings and `Xcursor.theme`. |
| Survival checklist kept asking for "Disable child process restrictions" after it was enabled. | Android 14+ stores the flag as `persist.sys.fflag.override.settings_enable_monitor_phantom_procs`, not in `Settings.Global`. | The check reads `Settings.Global` first, then the system property. |
| **In-app upgrade stops at `less`**: `unable to execute installed less package post-installation script … No such file or directory`. | The relocator uses Termux's own `find`/`grep`/`sed`; they were being upgraded in the same apt run, so `less.postinst` kept Termux's `#!`. | Before each dpkg call the wrapper runs `droiddesk-relocate-shebangs --scripts`, which rewrites maintainer scripts with Android's toybox `grep`/`sed`. |
| **Upgrade stops at `nodejs`**: `unable to execute new nodejs package pre-installation script (…/tmp.ci/preinst)`. | dpkg runs a new package's `preinst` from `tmp.ci` inside the same `--unpack` call, so no relocation pass can reach it. | `libsocket_hook.so` hooks `execve`/`execv`/`execvp`: a script whose `#!` interpreter is under Termux's prefix runs through the relocated interpreter. The hook is rebuilt on the phone when its source changes. |
| "Launch DroidDesk" and other bottom buttons hidden under the Samsung taskbar. | `MainActivity` is edge-to-edge and Flutter's `SafeArea` got no bottom inset for the pinned taskbar (126 px `navigationBars`). | The content view is padded by the navigation bar / taskbar height, and Flutter receives insets without it. |
| GPU self-test dropped to llvmpipe on a slow start. | `glxinfo` timeouts or "unable to open display" counted as a GPU failure. | Three attempts 5 s apart; timeouts and display errors are "inconclusive" and never trigger the fallback. |

Notes for users:

- The in-app store hides updates of core packages on purpose (`apt`, `bash`, `coreutils`,
  `dpkg`, `termux-am`, parts of XFCE — `isProtectedPackage()`), so it can say "up to date" while
  `apt list --upgradable` shows them. Update those from the terminal with `apt upgrade`.
- When `apt` asks about `bash.bashrc` or `profile`, answer **N** (keep the current file). The
  package versions point at `/data/data/com.termux/...` and break `profile.d` and
  command-not-found. If you already took them:
  `sed -i "s|/data/data/com.termux/files/usr|$PREFIX|g" $PREFIX/etc/profile $PREFIX/etc/bash.bashrc`.
- Known upstream noise, not fixed here: `termux-battery-status` is polled every 5 s through a
  missing `com.termux` path, and the renderer logs a line per frame on a size mismatch.
