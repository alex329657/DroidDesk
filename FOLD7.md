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
3. Display → **Apps on cover screen** → DroidDesk → **Always** (otherwise folding stops it).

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
