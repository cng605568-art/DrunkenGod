# DGR Mobile Loader

> **Unofficial fan-made compatibility launcher. Not affiliated with WHO YOU, Fuyuki Hayashi, or
> Alliance Arts. No game files are included. You must supply your own legally purchased Steam
> installation folder.**

DGR Mobile Loader is a Bring-Your-Own-Files (BYOF) Android launcher, written in Kotlin with
Jetpack Compose, for trying the PC Unreal Engine 5 game *Drunken Goddess Reflux* on ARM64 phones
through an open-source x86-64 → ARM64 translation stack (Box64 + Wine + DXVK/VKD3D + Mesa Turnip).

This repository contains **no** game executables, `.pak`/`.utoc`/`.ucas` archives, artwork or audio.
All icons are original vector drawings.

---

## Features

| Area | What it does |
|---|---|
| **Folder picker & validator** | Picks your copied Steam folder with the Storage Access Framework (`OpenDocumentTree`), keeps read/write access across reboots (`takePersistableUriPermission` + DataStore), and checks for `DrunkenGoddessReflux.exe` / `Binaries/Win64/*-Win64-Shipping.exe` and `Content/Paks` with `.pak`/`.utoc` files — green ticks or a clear explanation. |
| **UE5 mobile optimizer** | Three presets — **Battery Saver 540p** (30 FPS, 65 %), **Balanced 720p 60 FPS** (80 %), **High Quality 900p** (100 %). Always disables Lumen (`r.DynamicGlobalIlluminationMethod=0`, `r.ReflectionMethod=0`) and Virtual Shadow Maps (`r.Shadow.Virtual.Enable=0`), caps `t.MaxFPS`, sets `r.ScreenPercentage`, and merges everything into `Engine.ini`, `Scalability.ini` and `GameUserSettings.ini` under `%LOCALAPPDATA%\<Project>\Saved\Config\Windows` without wiping your own tweaks. Also passes `-dx11`/`-dx12`/`-vulkan`, `-ResX`/`-ResY` and optional `-ini:` overrides. |
| **Runtime bridge** | `RuntimeBridgeManager` downloads a runtime package from a configurable URL on first run (resumable, progress bar, optional SHA-256, symlink-safe `.tar.xz` extraction), sets `DXVK_ASYNC=1`, `MESA_SHADER_CACHE_DISABLE=false`, `BOX64_DYNAREC_STRONGMEM=1`, maps your game folder to **D:** and boots the executable with one tap. |
| **External hand-off** | Already use Winlator? The loader writes the `.ini` preset plus a one-tap `DGR-Launch.bat` into your game folder, copies drive/arguments/env settings to the clipboard and opens the app. |
| **Touch HUD** | Translucent overlay: floating stick (W/A/S/D), Space, Shift, E, left/right click, Esc, plus touchpad-style mouse look. Editor to drag buttons, scale 50–150 % and set opacity 20–100 %, saved in DataStore. Input goes to the game's X server through XTEST. |
| **Controllers** | Detects Bluetooth/USB controllers (Xbox, PlayStation, Backbone…), hides the touch HUD automatically and maps the pad to keyboard/mouse (table below). |
| **CI** | GitHub Actions builds the APK on every push — no Android Studio needed. |

## Current status — please read

* ✅ The app, validator, optimizer, HUD, controller mapping, external hand-off and the CI build are
  complete and compile on GitHub Actions.
* ⚠️ **No Box64 + Wine runtime package is published yet.** The built-in launch path downloads one
  from the URL in Settings and runs it according to [`docs/RUNTIME_PACKAGE.md`](docs/RUNTIME_PACKAGE.md).
  A reference entrypoint lives in [`runtime-template/`](runtime-template); it has not been tested on a
  device. Until a package exists, use **External app (Winlator)** mode.
* ⚠️ The built-in mode shows the game through the free [Termux:X11](https://github.com/termux/termux-x11)
  app, started by the loader. That integration relies on Termux:X11 internals that can change.
* ⚠️ **Hardware reality:** UE5 under x86 emulation and DirectX → Vulkan translation is very heavy.
  The app detects the GPU and picks the graphics path automatically:
  **Adreno → Mesa Turnip**; **Mali / Xclipse / others → Vortek with `-dx11` forced**. Vortek's
  renderer only runs inside the Winlator app, so on those phones the game is started through
  **External app (Winlator)** mode with the driver settings filled in. Playable frame rates are
  still unlikely on mid-range phones. See [why Winlator's files can't be repackaged](docs/RUNTIME_PACKAGE.md#why-winlators-own-files-cannot-be-repackaged-here).

## 1. Get the APK (no PC tools needed)

Every push to `main` runs **Actions → Build APK**:

* **Direct phone download:** open
  `https://github.com/cng605568-art/DrunkenGod/releases/tag/latest-debug` on your phone and tap
  `DGR-Mobile-Loader-debug.apk`.
* **Or** open the repository's **Actions** tab → latest *Build APK* run → *Artifacts* →
  `DGR-Mobile-Loader-debug` (a zip that contains the APK; signing in to GitHub is required).

Install it (allow "Install unknown apps" for your browser/file manager when Android asks).
Debug builds are signed with the committed `app/debug.keystore`, so each new build installs over
the previous one and keeps your downloaded runtime and settings.

### Pushing your own changes

```bash
git clone https://github.com/cng605568-art/DrunkenGod.git
cd DrunkenGod
# edit files…
git add -A
git commit -m "Describe your change"
git push origin main      # Actions builds a fresh APK automatically
```

You can also edit files directly on github.com — every commit to `main` triggers a build. Use
**Actions → Build APK → Run workflow** to rebuild manually.

## 2. Copy the game to your phone

1. On your PC, in Steam: right-click the game → **Manage → Browse local files**.
2. Copy that whole folder (it contains `DrunkenGoddessReflux.exe` and a `DrunkenGoddessReflux`
   sub-folder with `Binaries` and `Content`) to your phone, e.g. to `Internal storage/Games/DrunkenGoddessReflux`.
   USB file transfer or an SD card both work. Do not copy it into `Android/data`.

## 3. Select the folder in the app

1. Open **DGR Mobile Loader**, read and accept the disclaimer.
2. Tap **Select Steam Game Folder**, open the folder you copied and tap **Use this folder → Allow**.
3. Wait for the checks:
   * **Folder access** — permission is saved and survives reboots.
   * **Windows executable** — the `*-Win64-Shipping.exe` (preferred) or `DrunkenGoddessReflux.exe`.
   * **Content/Paks archives** — number of `.pak` / `.utoc` / `.ucas` files found.
   * **Direct file access** — tap **Grant all files access** so Wine can read the files directly.
4. Choose a performance preset and graphics API (**DirectX 11** is the most compatible).

## 4. Launch

**Built-in Box64 + Wine**

1. Install [Termux:X11](https://github.com/termux/termux-x11/releases) and open it once.
2. Tap **Download runtime** (uses the URL in Settings → Runtime package).
3. Allow **Display over other apps** for the touch HUD.
4. Tap **Launch Game**. The game appears in Termux:X11 with the HUD on top. Stop it from the app
   or the notification. Output is in **Session log** (terminal icon).

**External app (Winlator)**

1. Select *External app (Winlator)* in the Runtime card and pick your app.
2. Tap **Open in external app**. The loader writes `DGR-Mobile-Config\*.ini` and `DGR-Launch.bat`
   into your game folder and copies the setup to the clipboard.
3. In Winlator: add drive **D:** → your game folder, set **Graphics Driver** to the one the loader
   shows (Vortek on Mali, Turnip on Adreno) with **DX Wrapper: DXVK**, add the environment
   variables, and create a shortcut to `D:\DGR-Launch.bat` (it applies the preset, then starts the
   game with `-dx11` on non-Adreno GPUs).

## Controller mapping

| Controller | Game input |
|---|---|
| Left stick | W / A / S / D |
| Right stick | Mouse look |
| D-pad | Arrow keys |
| A / B / X / Y | Space / Shift / E / Q |
| RB, RT | Left click |
| LB, LT | Right click |
| L3 / R3 | Ctrl / middle click |
| Start / Select | Esc / Tab |

A connected hardware keyboard is forwarded as well.

## Performance presets

| Preset | Resolution | Render scale | FPS cap | Shadows | Reflections |
|---|---|---|---|---|---|
| Battery Saver 540p | 960×540 | 65 % | 30 | 512 px, 1 cascade | off |
| Balanced 720p 60FPS | 1280×720 | 80 % | 60 | 1024 px, 2 cascades | off |
| High Quality 900p | 1600×900 | 100 % | 60 | 2048 px, 3 cascades | screen-space |

Lumen GI, Lumen reflections and Virtual Shadow Maps are disabled in every preset. Use
**Preview generated Engine.ini** in the app to see the exact output.

## Signed release builds (optional)

The `release` job runs only when these repository secrets exist
(**Settings → Secrets and variables → Actions → New repository secret**):

| Secret | Value |
|---|---|
| `SIGNING_KEY` | Your keystore, base64-encoded: `base64 -w0 release.jks` |
| `ALIAS` | Key alias |
| `KEY_STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password |

Create a keystore once with
`keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias dgr`.
Never commit it. The signed `DGR-Mobile-Loader-release.apk` then appears as a second artifact.

## Project structure

```
app/src/main/java/io/github/cng605568art/dgrloader/
├── data/        SettingsRepository (DataStore)
├── domain/      GameFolderValidator, IniOptimizer, IniDocument, LaunchArgsBuilder, StoragePaths, models
├── runtime/     RuntimeBridgeManager, RuntimeInstaller, TarExtractor, EmbeddedRuntimeBackend,
│                ExternalLauncherBackend, TermuxX11Display, GameSessionService, RuntimeInstallService …
├── input/       X11Connection (XTEST), X11InputInjector, GamepadMapper, ControllerMonitor
├── overlay/     HudOverlayController, ControllerBridgeView
└── ui/          home, settings, hud (TouchHud + editor), logs, theme, icons, components
docs/RUNTIME_PACKAGE.md     runtime package contract
runtime-template/           reference manifest + entrypoint
.github/workflows/          build-apk.yml, publish-runtime.yml
```

## Why targetSdk 28?

Android blocks apps targeting API 29+ from executing binaries they downloaded (W^X). The runtime is
downloaded on first run, so — like Termux and Winlator — this sideloaded app targets API 28.

## Legal

This project only launches files you provide from your own purchased copy. It does not
circumvent DRM, does not download game data, and is not endorsed by the game's developer or
publisher. All trademarks belong to their owners.
