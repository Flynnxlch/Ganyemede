# Drop/ — put the full scrcpy release here

This app does **not** include scrcpy. It launches the official scrcpy (`scrcpy.exe` on Windows, `scrcpy` on Linux) from this folder.
You need to download it once and extract **the whole release** here. A `git clone` of scrcpy does not work: that is only the source code.

Pinned version: **scrcpy 5.0.1**

- Windows 64-bit: `scrcpy-win64-v5.0.1.zip`
- Linux x86_64: `scrcpy-linux-x86_64-v5.0.1.tar.gz` (see [Linux](#linux))

## Windows: steps

1. Open the official releases page: <https://github.com/Genymobile/scrcpy/releases>
2. Find **v5.0.1** and download `scrcpy-win64-v5.0.1.zip`.
   (Not the `win32` build, and not the source code archives.)
3. Right-click the zip → **Extract All…**
4. Put the extracted files into `Drop/` using **one** of these layouts:

   **A. Folder as-is (recommended)**
   ```
   Drop/
   ├─ README.md
   └─ scrcpy-win64-v5.0.1/
      ├─ scrcpy.exe
      └─ …all other files…
   ```

   **B. Files placed directly in Drop/**
   ```
   Drop/
   ├─ README.md
   ├─ scrcpy.exe
   └─ …all other files…
   ```

   The app looks for `scrcpy.exe` (`scrcpy` on Linux) in `Drop/` first, then one folder below.
   Use only one copy per system; don't keep several versions side by side. A Windows and a Linux build may sit
   next to each other, each in its own folder.

## Windows: check that everything is there

The folder containing `scrcpy.exe` must also contain **all** of these:

| File | What it is |
|---|---|
| `scrcpy.exe` | scrcpy itself |
| `scrcpy-server` | sent to the phone when mirroring starts (no extension; that's normal) |
| `adb.exe`, `AdbWinApi.dll`, `AdbWinUsbApi.dll` | Android Debug Bridge |
| `SDL3.dll` | window and input |
| `avcodec-*.dll`, `avformat-*.dll`, `avutil-*.dll`, `swresample-*.dll` | FFmpeg (video/audio decoding) |
| `libusb-1.0.dll` | USB access |
| `LICENSE.txt` | scrcpy's Apache-2.0 license (must be kept; it ships with the packaged app) |
| `scrcpy.png`, `disconnected.png`, `open_a_terminal_here.bat`, `scrcpy-noconsole.vbs` | icons and helper scripts |

**Copying only `scrcpy.exe` will not work.** It needs the DLLs, `scrcpy-server` and `adb.exe` next to it.

## Windows: quick test

Open a terminal in the folder that contains `scrcpy.exe` and run:

```bat
scrcpy.exe --version
```

The first line must say `scrcpy 5.0.1`. If you see a "missing DLL" error, the extraction was incomplete:
delete the folder and extract the whole zip again.

## Linux

1. Download `scrcpy-linux-x86_64-v5.0.1.tar.gz` from the [v5.0.1 release](https://github.com/Genymobile/scrcpy/releases/tag/v5.0.1).
2. In the project folder, run:

   ```sh
   tar -xzf scrcpy-linux-x86_64-v5.0.1.tar.gz -C Drop/
   Drop/scrcpy-linux-x86_64-v5.0.1/scrcpy --version
   ```

   The first line must say `scrcpy 5.0.1`.

Keep `scrcpy`, `adb` and `scrcpy-server` together in one folder. If the app says a file isn't marked as executable, run
the `chmod +x` command it shows. If scrcpy is installed as a package instead, `Drop/` can stay empty.

## Git

Everything in `Drop/` except this README is ignored by Git (see `.gitignore`). Don't commit the scrcpy files.
