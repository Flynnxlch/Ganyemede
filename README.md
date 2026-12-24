<div align="center">

# 📱 scrcpy GUI

**Mirror, control, record, and monitor your Android phone from your desktop — no command line required.**

[![Platform](https://img.shields.io/badge/Platform-Windows%2010%2F11%20%7C%20Linux-3B82F6?style=for-the-badge)](<#how-to-install--run>)
[![Java](https://img.shields.io/badge/Java-21%2B-F59E0B?style=for-the-badge)](<#what-you-need>)
[![scrcpy](https://img.shields.io/badge/scrcpy-5.0.1-34D399?style=for-the-badge)](https://github.com/Genymobile/scrcpy/releases/tag/v5.0.1)
[![License](https://img.shields.io/badge/License-MIT-9A9AA1?style=for-the-badge)](LICENSE)

*Pick your phone, adjust dropdowns and toggles, and press **Start** — official scrcpy opens in its own smooth, low-latency window.*

</div>

---

> [!NOTE]
> **scrcpy GUI is an independent desktop launcher** for the official [scrcpy](https://github.com/Genymobile/scrcpy). It does **not** include scrcpy inside the download — you drop the official scrcpy release into the `Drop/` folder once, and the app takes care of everything else. Video goes directly from your phone to scrcpy's own window, so performance stays at scrcpy's full speed.

## 🗺️ Quick Navigation

| Section | Jump to |
|---|---|
| ✨ **Overview** | [What You Can Do](#-what-you-can-do) |
| ✅ **Requirements** | [What You Need](#-what-you-need) |
| 📂 **Folders & Drop** | [Folder Layout, `Drop/`, and `PATH`](#-folder-layout-drop-and-path) |
| 🚀 **Install & Run** | [How to Run (Windows & Linux)](#-how-to-run-windows--linux) |
| 🔌 **Connect** | [How to Connect Your Phone](#-how-to-connect-your-phone) |
| 🎛️ **Settings Guide** | [Every Setting Explained](#-every-setting-explained) |
| 📊 **Live Monitor** | [Performance Card, Details, Library & Logs](#-live-monitor--extra-pages) |
| ⌨️ **Shortcuts** | [Keyboard Shortcuts](#-keyboard-shortcuts) |
| 🛟 **Help** | [Troubleshooting FAQ](#-troubleshooting-faq) |

---

## ✨ What You Can Do

```mermaid
flowchart LR
    A["📱 Android Phone<br/>(USB or Wi-Fi)"] --> B["🖥️ scrcpy GUI<br/>Pick device & settings"]
    B --> C["▶️ Press Start"]
    C --> D["🪞 Official scrcpy Window<br/>Live video, audio & control"]
    B --> E["📸 Screenshots & 🎥 Recordings<br/>Saved straight to Library"]
    B --> F["📈 Live Performance Monitor<br/>FPS, CPU, Memory, Network & Battery"]
```

- **One-click mirroring** over **USB** or **Wi-Fi** (including Android 11+ wireless pairing and same-Wi-Fi discovery)
- **Visual controls** for resolution, frame rate, quality, codec, camera mirroring, audio, window style, and input modes
- **Instant Behaviour toggles** right on the dashboard (Control device, Stay awake, Show touches, Turn screen off, Power off on close)
- **Built-in quick actions** for Back, Home, Recents, Volume, Wake, Power, Screenshot, and Recording
- **Live gaming performance monitor** showing phone FPS, mirror FPS, Smooth / Unstable / Laggy status, CPU, memory, network, and battery
- **Light & Dark themes** with smooth reduced-motion support

---

## ✅ What You Need

Before your first launch, check these items off:

- [ ] **Computer:** Windows 10/11 (64-bit) or Linux (64-bit)
- [ ] **Java:** **JDK 21 or newer** (a full JDK, not just the JRE)
  - On Windows, the **Temurin 21** installer from [adoptium.net](https://adoptium.net) works best — tick **Set JAVA_HOME** and **Add to PATH** during setup.
  - Even if you download the Java ZIP instead, the Windows launcher can ask for the folder and set it up for your account automatically.
  - On Linux, install OpenJDK 21 (or JDK 25 on newer releases like Fedora 44+) from your distribution's software manager or package manager.
- [ ] **Official scrcpy 5.0.1:** Download the release archive (not the source code) from the [scrcpy v5.0.1 Releases page](https://github.com/Genymobile/scrcpy/releases/tag/v5.0.1).
  - Windows 64-bit: `scrcpy-win64-v5.0.1.zip`
  - Linux x86_64: `scrcpy-linux-x86_64-v5.0.1.tar.gz`
- [ ] **An Android phone** with Developer options and USB debugging turned on (see [How to Connect Your Phone](#-how-to-connect-your-phone)).
- [ ] **Internet (first launch only):** The very first time you start the app, it downloads its supporting libraries automatically. Every launch after that works completely offline!

---

## 📂 Folder Layout, `Drop/`, and `PATH`

scrcpy needs its companion files right next to its program file — copying the main executable alone will not work.

### Where the app looks for scrcpy & adb

The app checks in this order automatically:

```mermaid
flowchart TD
    S["1. Folder chosen in Setup / Tool paths"] -->|not set or missing| D["2. Inside the project's Drop/ folder<br/>(directly or one subfolder down)"]
    D -->|not found| P["3. Already installed on your system PATH"]
    P -->|not found| U["Opens the built-in Setup page<br/>(drag & drop your scrcpy folder!)"]
```

> [!TIP]
> **Using `Drop/` (Recommended):** Extract the **entire** official scrcpy download into `Drop/` using either layout below. Keep only **one** copy per operating system (a Windows build and a Linux build may sit side by side in separate subfolders).

### Accepted `Drop/` layouts

**Layout A — Extracted folder as-is (recommended)**

```text
Drop/
├─ README.md
└─ scrcpy-win64-v5.0.1/          (or scrcpy-linux-x86_64-v5.0.1/ on Linux)
   ├─ scrcpy.exe                 (or scrcpy on Linux)
   └─ …all other extracted files…
```

**Layout B — Files placed directly in `Drop/`**

```text
Drop/
├─ README.md
├─ scrcpy.exe                    (or scrcpy on Linux)
└─ …all other extracted files…
```

### Checklist of required files in `Drop/`

<details>
<summary><strong>Click to inspect the required Windows companion files (scrcpy 5.0.1)</strong></summary>

| File | What it does |
|---|---|
| `scrcpy.exe` | The main scrcpy program |
| `scrcpy-server` | Helper sent to your phone when mirroring starts (no file extension is normal) |
| `adb.exe`, `AdbWinApi.dll`, `AdbWinUsbApi.dll` | Android Debug Bridge (talks to your phone) |
| `SDL3.dll` | Creates the mirror window and handles keyboard/mouse |
| `avcodec-*.dll`, `avformat-*.dll`, `avutil-*.dll`, `swresample-*.dll` | Video and audio decoding libraries |
| `libusb-1.0.dll` | USB communication library |
| `LICENSE.txt` | Official scrcpy license file (keep it inside the folder) |
| `scrcpy.png`, `disconnected.png`, helper scripts | Icons and bundled helpers |

> [!WARNING]
> **Never download a source code archive or clone scrcpy's code repository** — those don't contain the runnable app or DLLs. Always grab the pre-built release zip/tar.gz from GitHub Releases.

</details>

<details>
<summary><strong>Click to inspect the Linux requirements & notes</strong></summary>

- If you extract `scrcpy-linux-x86_64-v5.0.1.tar.gz` into `Drop/`, keep `scrcpy`, `adb`, and `scrcpy-server` together in the same folder.
- If scrcpy is already installed system-wide (for example on your `PATH`), you can leave `Drop/` completely empty — the app detects it automatically and simply shows a gentle notice if the version differs from **5.0.1**.
- If a Debian/Ubuntu system repository offers a very old scrcpy package, prefer the official release archive in `Drop/` instead.
- If the app reports a file isn't marked as executable, right-click it in your file manager → **Properties** → **Permissions** and allow executing the file as a program.

</details>

> [!TIP]
> **Don't want to touch `Drop/` manually?** You can extract scrcpy anywhere on your computer and simply **drag and drop that folder** (or click **Choose scrcpy folder…**) onto the app's **Setup** screen the first time you open it.

---

## 🚀 How to Run (Windows & Linux)

The launchers do **not** install anything behind your back and never ask for administrator rights.

<details open>
<summary><strong>🪟 Windows 10 / 11</strong></summary>

1. **Install JDK 21 or newer** (Temurin 21 installer from [adoptium.net](https://adoptium.net) recommended, with **Set JAVA_HOME** and **Add to PATH** ticked).
2. **Extract the full scrcpy 5.0.1 zip** into `Drop/` (or keep it anywhere to pick on the Setup page).
3. **Open the project folder** and **double-click `run.bat`**.
   - While launching, the window shows clear progress steps while preparing the app.
   - If Java 21+ isn't found, a friendly setup window pops up asking where you extracted your JDK and offers to save it for your Windows account.
   - If scrcpy or its files are missing, the in-app **Setup** page opens so you can browse or drag-and-drop your scrcpy folder and click **Continue**.
4. **First start** needs internet; every start after that works offline!

*Where your settings are saved:* `%APPDATA%\ScrcpyGUI`

</details>

<details>
<summary><strong>🐧 Linux (64-bit)</strong></summary>

> [!NOTE]
> Linux support is built in (separate tool names, XDG settings folder, and desktop folder opener), though it has not yet been tested on a physical Linux PC.

1. **Install JDK 21 or newer** from your distribution's software center / package manager (on Fedora 44+, choose JDK 25).
2. **Extract `scrcpy-linux-x86_64-v5.0.1.tar.gz`** into `Drop/` using your Archive Manager (or install scrcpy system-wide so it's on your `PATH`).
3. **Run `run.sh`** from your file manager (if needed, open **Properties → Permissions** and enable running it as a program).
4. **First start** needs internet; subsequent starts work offline!

*Where your settings are saved:* `~/.config/ScrcpyGUI` (or inside your `$XDG_CONFIG_HOME` folder).
*Wayland note:* On Wayland desktops, custom window position and size may be ignored by your desktop environment — that is a Wayland limitation, not an error.

</details>

---

## 🔌 How to Connect Your Phone

Choose whichever connection method suits you best:

```mermaid
flowchart TD
    Start["Want to connect a phone?"] --> Dev["Step 1: On your phone<br/>Settings → About phone → tap 'Build number' 7 times<br/>Open Developer options → turn on 'USB debugging'"]
    Dev --> Choice{"How do you want<br/>to connect?"}
    Choice -->|"Fastest & best quality"| USB["🔌 USB Cable<br/>Plug in with a data cable<br/>Tap 'Allow USB debugging'"]
    Choice -->|"Wireless (already paired)"| WiFi["📶 Same Wi-Fi / Hotspot<br/>Click '+ Pair device' in Device manager<br/>Pick your phone & click Connect"]
    Choice -->|"Wireless (Android 11+ first time)"| Pair["🔑 Pairing Code<br/>Enable 'Wireless debugging' on phone<br/>Enter pairing IP, port & 6-digit code"]
```

<details>
<summary><strong>🔌 Method 1: USB Cable (Recommended for gaming & lowest lag)</strong></summary>

1. On your phone, go to **Settings → About phone** and tap **Build number** 7 times to unlock Developer options.
2. Open **Developer options** and turn on **USB debugging**.
3. Plug your phone into your PC using a **data-capable USB cable** (charge-only cables won't show up).
4. Unlock your phone and tap **Allow** on the *Allow USB debugging?* prompt.
5. Your phone appears automatically in the **Device manager** card marked **Ready**.

</details>

<details>
<summary><strong>📶 Method 2: Same Wi-Fi / Hotspot & Pairing Code</strong></summary>

1. Click **+ Pair device** at the top of the **Device manager** card to open the Wi-Fi dialog.
2. **If your phone is already on the same Wi-Fi or hotspot:** look under **Same Wi-Fi / Hotspot**, select your phone, and click **Connect**.
3. **If setting up for the first time with a USB cable:** choose **USB cable** in the *How to connect* dropdown and click **Set up and connect** — the app detects your phone's IP and connects automatically so you can unplug the cable afterward.
4. **If pairing without a USB cable (Android 11+):** turn on **Wireless debugging** on your phone, tap **Pair device with pairing code**, choose **Pairing code** in the dialog, and type the 6-digit code (the dialog even auto-fills announced pairing addresses).
5. **To disconnect:** pick your Wi-Fi phone from the connected list in the Wi-Fi dialog and click **Disconnect** (or **Disconnect and turn off Wi-Fi access**).

> [!TIP]
> You can optionally enable **startup reconnect** in the Wi-Fi dialog. It remembers the phone's identity so it only reconnects to *your* saved phone even on shared networks.

</details>

> [!IMPORTANT]
> **Xiaomi / Redmi / POCO users:** Mirroring works with normal USB debugging, but to use your PC's mouse and keyboard to control the phone, you must also enable **USB debugging (Security settings)** inside Developer options on the phone.

---

## 🎛️ Every Setting Explained

Settings are intentionally organized into **two clear places** so your everyday dashboard stays clean:

- **Per-device settings** — click the **gear icon (⚙)** on a device row to open **Video**, **Audio**, and **Window** for *that specific phone*. Press **Apply** to save (and restart the mirror automatically if it's currently running).
- **Shared app settings** — click **Settings** in the left navigation rail to open **Input**, **Recording**, and **App**. These apply to all devices and save right away for the next start.
- **Instant Behaviour toggles** — sit right inside the **Quick actions** card on the dashboard and apply immediately when clicked.

---

### ⚡ Dashboard Controls (Always One Click Away)

<details open>
<summary><strong>Quick Actions & Behaviour Toggles</strong></summary>

**Phone keys & media:**
- **Back / Home / Recent apps** — Android navigation buttons right from your desktop.
- **Volume down / Volume up** — adjust your phone's volume remotely.
- **Wake screen** — gently wakes a sleeping phone without accidentally turning it off.
- **Power** — toggles the phone's screen on or off.
- **Take screenshot** — saves a crisp PNG image into your Screenshots folder and shows a toast with an **Open folder** link.
- **Record** — arms recording for the next start (shows a live red timer badge while recording; locked while mirroring so files stay intact).

**Behaviour icon toggles (apply immediately on click; locked while starting or recording):**

| Toggle | What it does |
|---|---|
| **Control device** | When off, switches to view-only mode so your mouse and keyboard don't touch the phone. |
| **Stay awake while charging** | Keeps the phone from sleeping while mirroring as long as it's plugged into USB or a charger. |
| **Show touches** | Shows visual dots on your phone where you tap with your finger. |
| **Turn screen off** | Blacks out the phone's physical screen while letting you keep seeing and controlling it on your PC. *(Turn it off or close the mirror to bring the screen right back.)* |
| **Power off on close** | Automatically turns the phone's screen off when you close the mirror window. |

> [!TIP]
> Combining **Stay awake while charging** + **Turn screen off** is perfect for long sessions: your phone stays cool and dark while you control it comfortably on your PC.

</details>

<details>
<summary><strong>Stream Settings Card & Presets (Dashboard Quick Tweaks)</strong></summary>

At the bottom center of the dashboard, tweak the essentials without leaving your device list:
- **Preset:** Switch quickly between **Smooth** (1280 · 60 fps · 4M), **Balanced** (1920 · 60 fps · 8M), **Best quality** (Native · 60 fps · 16M), **Low bandwidth (Wi-Fi)** (1024 · 30 fps · 2M), or **Custom** (set automatically whenever you adjust a control).
- **Resolution, Frame rate, Bitrate (with yellow tick meter), and Audio switch** — adjust at a glance, then hit **Apply**.
- Click **More settings →** to jump straight to that phone's full Video, Audio, and Window settings.

</details>

---

### 📱 Per-Device Settings *(Row Gear Icon ⚙ — press Apply to save)*

<details>
<summary><strong>🎬 Video</strong></summary>

| Setting | What it does |
|---|---|
| **Resolution** | Limits the video size (Native, 1920, 1600, 1280, 1024, or 720). Lower values feel smoother over Wi-Fi. |
| **Frame rate** | Caps frames per second (Unlimited, 30, 60, 90, or 120). Officially supported on Android 10+. |
| **Video quality** | Picks video bitrate from **Low (2M)** up to **Ultra (32M)**, or **Custom** to slide freely from 1M to 64M. |
| **Codec** | Choose **H.264** (widest compatibility), **H.265**, or **AV1** (newer phones, sharper at low bitrates). |
| **Encoder** | Leave on **Automatic**, or pick a specific hardware/software encoder reported by your phone. |
| **Video source** | Mirror your phone's **Display** or switch to **Camera** mode *(Android 12+ required)*. |
| **Camera options** *(shown only in Camera mode)* | Pick **Camera facing** (Back, Front, External), **Camera size** (overrides Resolution), and **Camera frame rate**. |
| **Display** | Choose which screen to mirror if your phone exposes multiple displays. |
| **Orientation & Lock** | Rotate or flip the captured picture (`0°`, `90°`, `180°`, `270°`, and flipped versions), with an optional **Lock orientation** checkbox. |

*Tip:* Use the **Refresh capabilities** button in the top bar of per-device settings to re-read your phone's encoders, displays, and camera sizes anytime.

</details>

<details>
<summary><strong>🔊 Audio</strong></summary>

> *Requires Android 11 (API 30) or newer — automatically disabled with a helpful note on older phones.*

| Setting | What it does |
|---|---|
| **Audio switch** | Turns phone-to-PC sound forwarding on or off. |
| **Audio source** | **Output** (forwards device audio and mutes phone speaker), **Playback** (captures app playback), or **Mic** (streams the phone microphone). |
| **Audio codec** | Choose **Opus** (recommended default), **AAC**, **FLAC**, or **Raw**. |
| **Audio bitrate** | Select **64K**, **128K**, **192K**, or **256K**. |

</details>

<details>
<summary><strong>🪟 Window</strong></summary>

| Setting | What it does |
|---|---|
| **Always on top** | Keeps the mirror window floating above other desktop windows. |
| **Fullscreen** | Launches the mirror filling your screen. |
| **Borderless** | Hides the mirror window's title bar and borders for a clean look. |
| **Custom position (X / Y)** | Places the mirror window at a specific spot on your screen when enabled. |
| **Place next to app** *(Experimental)* | Automatically sets X/Y right beside this launcher window. *(May shift on scaled displays like 150%.)* |
| **Width / Height** | Sets an exact starting window size (`0` = automatic). |

</details>

---

### ⚙️ Shared Settings *(Left Sidebar → Settings — saved automatically for all devices)*

<details>
<summary><strong>⌨️ Input</strong></summary>

| Setting | What it does |
|---|---|
| **Keyboard** | Choose how keys reach your phone: **Automatic**, **Android API**, **Physical keyboard**, **USB keyboard**, or **Disabled**. *(Physical/USB keyboard lets you set the layout once on your phone.)* |
| **Mouse** | Choose **Automatic**, **Android API**, **Physical mouse**, **USB mouse**, or **Disabled**. *(Captured mouse can be released anytime with Left Alt or the Windows key.)* |
| **Gamepad** | Choose **Automatic**, **Physical gamepad**, **USB gamepad**, or **Disabled**. |
| **Text input** | **Automatic**, **Prefer text** (better for accented/special characters), or **Raw key events** (better for games using WASD). |
| **Sync the clipboard** | Automatically copies text back and forth between your PC and your phone. |
| **Paste as typed text** | Types your PC clipboard as key presses — helpful on phones where normal pasting doesn't work. |

> [!NOTE]
> **USB-only modes** are automatically hidden/adjusted to **Automatic** when a phone is connected over Wi-Fi, since those modes require a physical USB cable. All input options stay quiet when **Control device** is turned off.

</details>

<details>
<summary><strong>🎥 Recording</strong></summary>

| Setting | What it does |
|---|---|
| **Format** | Save recordings as **MKV** *(recommended default — stays playable even if interrupted)* or **MP4**. |
| **Record without window** | Records quietly in the background with no mirror window and no PC audio output. Always prefer **MKV** when using this option. |

*Automatic naming:* Recordings never overwrite each other — if a filename already exists, the app automatically adds `_2`, `_3`, and so on.

</details>

<details>
<summary><strong>🧩 App</strong></summary>

| Setting | What it does |
|---|---|
| **Dark theme** | Switches instantly between the sleek Dark theme (default) and Light theme. |
| **Reduced motion** | Turns off UI transition animations for instant, static switching. |
| **Performance monitor** | Turns live FPS, CPU, memory, network, and battery monitoring on or off while mirroring (takes full effect for mirror FPS on the next start). |
| **Tool paths…** | Opens the tool setup dialog to change or verify your scrcpy folder and adb. |
| **Save folders…** | Choose where **Recordings** and **Screenshots** are saved (with quick **Open** buttons). |
| **scrcpy command** | Read-only preview with a **Copy** button showing what **Start** launches for the selected device. |

</details>

---

## 📊 Live Monitor & Extra Pages

- **Performance | History Card (Dashboard bottom-right):**
  - Switch between **Performance** (real-time phone FPS, Smooth / Unstable / Laggy / Idle status, 60-second chart, mirror FPS, jank %, CPU, memory, network, battery) and **History** (recent mirroring sessions from this run of the app).
  - Shows smart, optional **Suggestions** (one at a time — never applied automatically!) when the connection or phone struggles.
- **Device Details Page:** Double-click any device row (or click **View details →**) to see full device info (model, manufacturer, product, Android version, app on screen, connection, copyable serial) alongside live **Frames**, **CPU**, **Memory**, **Power**, and **Network** cards.
- **Library Page (Left rail):** Browse your saved **Recordings** and **Screenshots**, play/open files, or open their folder.
- **Logs Page (Left rail):** Searchable, color-coded live log filtered by level or device, with **Pause**, **Copy**, and **Clear**.
- **About Dialog (Bottom of rail):** App version, pinned scrcpy version, and open-source licenses.

---

## ⌨️ Keyboard Shortcuts

| Shortcut | Action |
|---|---|
| `Ctrl` + `Enter` | Start or Stop mirroring the selected device |
| `Ctrl` + `Shift` + `S` | Take a screenshot |
| `Ctrl` + `R` | Arm or disarm recording for the next start |
| `Ctrl` + `S` | Apply pending per-device settings |
| `F5` | Refresh the device list |
| `Ctrl` + `L` | Open the Logs page |
| `Esc` | Close open dialogs / return from sub-pages |

*(Shortcuts automatically pause while you are typing inside a search or text field, except `F5` and `Ctrl` + `L`.)*

---

## 🛟 Troubleshooting FAQ

<details>
<summary><strong>"Java 21 or newer is needed" or no Java compiler found</strong></summary>

Install a full **JDK** (21 or newer, such as Temurin 21), not just a JRE. On Windows, the launcher can guide you to the extracted JDK folder if it isn't on your system automatically.
</details>

<details>
<summary><strong>"scrcpy was not found" or missing files</strong></summary>

Make sure you downloaded the **pre-built release archive** for your OS — not a source code download. Keep all extracted files together in `Drop/`, or drag the folder directly onto the app's **Setup** page.
</details>

<details>
<summary><strong>Phone shows "Unauthorized" or doesn't appear</strong></summary>

Unlock your phone screen and tap **Allow** on the *Allow USB debugging?* prompt. If it still doesn't show up, try a different USB cable (many charging cables don't carry data) and click **Refresh**.
</details>

<details>
<summary><strong>Mirroring works, but mouse and keyboard do nothing (Xiaomi / Redmi / POCO)</strong></summary>

Turn on **USB debugging (Security settings)** in your phone's Developer options in addition to regular USB debugging.
</details>

<details>
<summary><strong>"Another adb is running" / version mismatch</strong></summary>

Close Android Studio or any other phone tool that ships its own adb, then click **Refresh**. This app sticks to one adb at a time so servers don't clash.
</details>

<details>
<summary><strong>Phone shows "No permissions" (Linux)</strong></summary>

Install your distribution's Android USB permission rules (udev rules), then unplug and replug your phone.
</details>

---

<div align="center">

Built with **Java 21**, **JavaFX 21**, **AtlantaFX**, **Ikonli (Feather)**, and **Inter Tabular** · Powered by **[scrcpy](https://github.com/Genymobile/scrcpy)** (Apache-2.0) · Live monitoring inspired by **[adbtop](https://github.com/aabolfazl/adbtop)** (MIT)

Released under the [MIT License](LICENSE).

</div>
