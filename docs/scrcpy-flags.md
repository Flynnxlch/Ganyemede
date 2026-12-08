# scrcpy 5.0.1 — flags summary

Source: [`scrcpy-help-v5.0.1.txt`](scrcpy-help-v5.0.1.txt) (output of `scrcpy.exe --help`, v5.0.1, win64).
Every flag below appears in that file. Nothing here comes from other docs or memory.
If the pin changes (CLAUDE.md §4), regenerate both files.

**GUI** column: ✅ = exposed by the GUI per CLAUDE.md §10 · 🔧 = used internally by the app (not a user control) · 🕒 = planned (Phase 6 Input section, CLAUDE.md §10) · blank = not exposed.

## Video

| Flag | Values / default (from help) | GUI |
|---|---|---|
| `-m, --max-size=value` | pixels; default 0 (unlimited). In camera mode, picks the camera source size | ✅ Resolution |
| `--max-fps=value` | officially Android 10+ | ✅ Frame rate |
| `-b, --video-bit-rate=value` | `K`/`M` suffixes; default **8M** | ✅ Video quality |
| `--video-codec=name` | `h264`, `h265`, `av1`, `vp8`, `vp9`; default **h264** | ✅ Codec (h264/h265/av1 only) |
| `--video-encoder=name` | from `--list-encoders` | ✅ Encoder |
| `--video-codec-options=key[:type]=value[,...]` | | |
| `--video-source=source` | `display` or `camera`; default **display**; camera needs Android 12+ | ✅ Video source (Display/Camera) |
| `--display-id=id` | from `--list-displays`; default **0** | ✅ Display |
| `--capture-orientation=value` | `0`,`90`,`180`,`270`,`flip0`,`flip90`,`flip180`,`flip270`, optional `@` prefix (lock); default **0** | ✅ Orientation |
| `--display-orientation=value` | same values without `@`; default 0 | |
| `--orientation=value` | = `--display-orientation` + `--record-orientation` | |
| `--angle=degrees` | custom rotation | |
| `--crop=width:height:x:y` | | |
| `--min-size-alignment=alignment` | 1, 2, 4, 8, 16; default 1 | |
| `--ignore-video-encoder-constraints` | | |
| `--no-downsize-on-error` | | |
| `--no-video` | disable video forwarding | |
| `--no-video-playback` | | |
| `--video-buffer=ms` | default 0 | |
| `--hwdec=mode` | `auto`, `disabled`, `d3d11va` (Windows); default auto | |
| `--render-driver=name` | `direct3d`, `opengl`, `opengles2`, `opengles`, `metal`, `software` | |
| `--no-mipmaps` | | |
| `--new-display[=[<w>x<h>][/<dpi>]]` | create a virtual display | |
| `-x, --flex-display` | resize virtual display to window | |
| `--no-vd-destroy-content`, `--no-vd-system-decorations` | virtual display flags | |
| `--display-ime-policy=value` | `local`, `fallback`, `hide` | |
| `--v4l2-sink`, `--v4l2-buffer` | Linux only | |

## Audio

| Flag | Values / default | GUI |
|---|---|---|
| `--no-audio` | disable audio forwarding | ✅ Audio on/off (when off) |
| `--audio-source=source` | `output` (default), `playback`, `mic`, `mic-unprocessed`, `mic-camcorder`, `mic-voice-recognition`, `mic-voice-communication`, `voice-call`, `voice-call-uplink`, `voice-call-downlink`, `voice-performance` | ✅ Audio source (output/playback/mic only) |
| `--audio-codec=name` | `opus` (default), `aac`, `flac`, `raw` | ✅ Audio codec |
| `--audio-bit-rate=value` | `K`/`M` suffixes; default **128K** | ✅ Audio bitrate |
| `--audio-encoder=name` | from `--list-encoders` | |
| `--audio-codec-options=...` | | |
| `--audio-dup` | only with `--audio-source=playback` | |
| `--audio-buffer=ms` | default 50 | |
| `--audio-output-buffer=ms` | default 10 | |
| `--no-audio-playback` | | |
| `--require-audio` | fail instead of video-only if audio fails | |

## Camera

All only meaningful with `--video-source=camera`.

| Flag | Values / default | GUI |
|---|---|---|
| `--camera-facing=facing` | `front`, `back`, `external` | ✅ Facing |
| `--camera-size=<w>x<h>` | from `--list-camera-sizes` | ✅ Size |
| `--camera-fps=value` | default 30 if not specified | ✅ FPS |
| `--camera-id=id` | from `--list-cameras` | |
| `--camera-ar=ar` | `sensor`, `<num>:<den>`, `<value>` | |
| `--camera-high-speed` | | |
| `--camera-torch` | | |
| `--camera-zoom=zoom` | | |

## Window

| Flag | Values / default | GUI |
|---|---|---|
| `--always-on-top` | | ✅ |
| `-f, --fullscreen` | | ✅ |
| `--window-borderless` | | ✅ |
| `--window-title=text` | | 🔧 automatic `<model> (<serial>)` |
| `--window-x=value`, `--window-y=value` | default auto | ✅ Window position |
| `--window-width=value`, `--window-height=value` | default 0 (automatic) | ✅ Window size |
| `--no-window` | implies `--no-video-playback` | ✅ Record without window (with `--no-playback`) |
| `--no-window-aspect-ratio-lock` | | |
| `--render-fit=mode` | `letterbox` (default), `stretched`, `unscaled` | |
| `--background-color=hexcolor` | default `#222` | |
| `--disable-screensaver` | (computer side) | |

## Recording

| Flag | Values / default | GUI |
|---|---|---|
| `-r, --record=file.mp4` | format from `--record-format` or extension | ✅ Record |
| `--record-format=format` | `mp4`, `mkv`, `m4a`, `mka`, `opus`, `aac`, `flac`, `wav` | ✅ Format (mp4/mkv only) |
| `--record-orientation=value` | `0`, `90`, `180`, `270`; default 0 | |
| `-N, --no-playback` | = `--no-video-playback --no-audio-playback` | ✅ Record without window (with `--no-window`) |
| `--time-limit=seconds` | | |

## Control (device behaviour and input)

| Flag | Values / default | GUI |
|---|---|---|
| `-n, --no-control` | read-only mirror | ✅ Control on/off (when off) |
| `-w, --stay-awake` | while plugged in | ✅ |
| `-t, --show-touches` | | ✅ |
| `-S, --turn-screen-off` | | ✅ |
| `--power-off-on-close` | | ✅ |
| `--keep-active` | | |
| `--screen-off-timeout=seconds` | | |
| `--no-power-on` | | |
| `--keyboard=mode`, `-K` | `disabled`, `sdk`, `uhid`, `aoa`; no default stated in help | 🕒 Keyboard |
| `--mouse=mode`, `-M` | `disabled`, `sdk`, `uhid`, `aoa`; no default stated in help | 🕒 Mouse |
| `--gamepad=mode`, `-G` | `disabled`, `uhid`, `aoa`; no default stated in help | 🕒 Gamepad |
| `--mouse-bind=xxxx[:xxxx]` | | |
| `--no-mouse-hover` | | |
| `--no-key-repeat`, `--prefer-text`, `--raw-key-events`, `--legacy-paste` | | 🕒 `--prefer-text` / `--raw-key-events` (Text input), `--legacy-paste` |
| `--no-clipboard-autosync` | | 🕒 Clipboard sync (when off) |
| `--shortcut-mod=key[+...][,...]` | default `lalt,lsuper` | |
| `--push-target=path` | default `/sdcard/Download/` | |
| `--start-app=name` | `?` / `+` prefixes | |
| `--otg` | OTG mode, no mirroring | |

## Connection

| Flag | Values / default | GUI |
|---|---|---|
| `-s, --serial=serial` | | 🔧 always passed |
| `-d, --select-usb`, `-e, --select-tcpip` | | (never used: we always pass the serial) |
| `--tcpip[=[+]ip[:port]]` | | (Wi-Fi is done via adb, §9) |
| `-p, --port=port[:port]` | default 27183:27199 | |
| `--force-adb-forward` | | |
| `--tunnel-host=ip`, `--tunnel-port=port` | | |
| `--kill-adb-on-close` | | (never: the app must not kill the adb server) |
| Env `ADB` | path to adb | 🔧 always set (§3 adb policy) |
| Env `ANDROID_SERIAL`, `SCRCPY_ICON_DIR`, `SCRCPY_SERVER_PATH` | | |

## Capabilities (`--list-*`)

| Flag | Purpose | GUI |
|---|---|---|
| `--list-encoders` | video and audio encoders | 🔧 `CapabilitiesService` → Encoder |
| `--list-displays` | display ids | 🔧 → Display |
| `--list-cameras` | camera ids | 🔧 → Camera |
| `--list-camera-sizes` | valid camera sizes (incl. high-speed) | 🔧 → Camera size |
| `--list-apps` | installed apps | |

## Other

| Flag | Values / default | GUI |
|---|---|---|
| `-V, --verbosity=value` | `verbose`, `debug`, `info` (default), `warn`, `error` | |
| `--print-fps` | FPS counter in logs | |
| `--no-cleanup` | | |
| `--no-terminal-title` | | |
| `--pause-on-exit[=mode]` | `true`, `false` (default), `if-error` | |
| `-v, --version`, `-h, --help` | | 🔧 `--version` used by the startup check |

## Exit codes

| Code | Meaning (from help) |
|---|---|
| 0 | Normal program termination |
| 1 | Start failure |
| 2 | Device disconnected while running |

These match CLAUDE.md §8.

## Discrepancies between CLAUDE.md §10 and v5.0.1 `--help` (resolved 2026-12-07)

Every flag §10 names exists in v5.0.1. The mismatches found in Phase 0 were fixed in CLAUDE.md §10:

1. **"Screen" vs `display`**: the GUI option is now "Display". It's the default, so only `--video-source=camera` is ever sent.
2. **Defaults sent anyway**: §10 now lists scrcpy's default for each control, and the flag is omitted at that default (8M, h264, output, opus, 128K, display 0, orientation 0).
3. **Smooth preset 4M**: a "Standard 4M" option was added to Video quality.
4. **Audio needs API 30**: still used, but §10 now says this rule comes from scrcpy's online docs, not `--help`. Camera needing Android 12+ is confirmed by the help.
5. **Record without window**: now sends `--no-window --no-playback`.
6. **Audio-only record formats**: the format dropdown offers only MP4/MKV.
7. **Camera + Resolution**: `--max-size` is omitted in camera mode when a camera size is chosen.
8. **vp8/vp9**: available in v5.0.1 but intentionally not exposed.
9. **`--max-fps`**: Frame rate gets a tooltip saying it's officially supported since Android 10.
