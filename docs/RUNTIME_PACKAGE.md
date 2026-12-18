# Runtime package format

DGR Mobile Loader does not ship Box64, Wine or any GPU driver inside the APK. On first run it
downloads a **runtime package** from a URL you configure (Settings → Runtime package), verifies it
(optional SHA-256), extracts it into the app's private storage and starts the game through the
package's **entrypoint script**.

This keeps the repository far below GitHub's 100 MB file limit and lets you swap runtimes
(different Box64/Wine/DXVK/Turnip versions) without rebuilding the app.

> **Status:** the loader side of this contract is implemented and builds in CI. No ready-made
> package is published with this project yet, and none has been tested end to end on a device.
> `runtime-template/` contains a reference entrypoint that you adapt to the Box64/Wine build you
> package.

## Archive

* `.tar.xz` (preferred) or `.tar.gz` (also plain `.tar`). Zstandard is not supported.
* `manifest.json` must be at the archive root, or inside one single top-level folder.
* Symlinks, hard links and permission bits are preserved; entries that would escape the runtime
  folder (`..`, absolute paths, writes through outside symlinks) are rejected.
* Architecture must be `arm64-v8a` (64-bit ARM).

## manifest.json

```json
{
  "name": "DGR runtime (Box64 + Wine + DXVK + VKD3D-Proton + Turnip)",
  "version": "2026.12.1",
  "arch": "arm64-v8a",
  "entrypoint": "bin/dgr-entry.sh",
  "display": "termux-x11",
  "requiresAdreno": false,
  "vulkanIcds": {
    "turnip": "share/vulkan/icd.d/freedreno_icd.aarch64.json"
  },
  "env": {
    "BOX64_LD_LIBRARY_PATH": "${DGR_RUNTIME_DIR}/x86_64-lib"
  },
  "description": "Free-form text shown nowhere in the UI yet"
}
```

| Field | Required | Meaning |
|---|---|---|
| `entrypoint` | yes | Relative path of a POSIX shell script. Run as `/system/bin/sh <entrypoint> <mode> [args…]`. |
| `arch` | no | `arm64-v8a` (default) or `aarch64`. |
| `display` | no | `termux-x11` (the loader starts the Termux:X11 server) or `package` (your entrypoint provides its own X server). Overrides the user's choice. |
| `x11Socket` | no | For `display: package` only: socket path relative to the package, so the touch HUD can inject input over XTEST. |
| `requiresAdreno` | no | `true` turns the "non-Adreno GPU" warning into a blocking error. |
| `vulkanIcds` | no | Vulkan ICD JSON per driver (`turnip`, `vortek`), relative to the package. The loader sets `VK_ICD_FILENAMES` to the one matching the detected GPU: Turnip on Adreno, Vortek on everything else. |
| `env` | no | Extra environment variables. `${NAME}` expands to variables defined earlier (all `DGR_*` variables are available). |

## Entrypoint modes

The loader calls the entrypoint with one of three modes. Working directory is the package root.

| Mode | When | Must do |
|---|---|---|
| `init` | First launch, when `$WINEPREFIX/system.reg` does not exist yet | Create the Wine prefix (`wineboot -i`) and wait until it is finished. Exit code 0 = success. |
| `run <exe> [args…]` | Every launch | Start `<exe>` (a Windows path such as `D:\DrunkenGoddessReflux\Binaries\Win64\DrunkenGoddessReflux-Win64-Shipping.exe`) with the given Unreal Engine arguments and **block until the game exits**. |
| `stop` | User pressed Stop | Ask Wine to shut down (e.g. `wineserver -k`). The loader then terminates every remaining process it started. |

Before `run`, the loader has already:

* symlinked `$WINEPREFIX/dosdevices/d:` → the user's game folder,
* merged the selected preset into `Engine.ini`, `Scalability.ini` and `GameUserSettings.ini` in
  `$WINEPREFIX/drive_c/users/<user>/AppData/Local/<Project>/Saved/Config/Windows/`,
* started Termux:X11 (when `display` is `termux-x11`) — its socket is `$DGR_X11_SOCKET_DIR/X0`.

## Environment provided by the loader

| Variable | Example / meaning |
|---|---|
| `WINEPREFIX`, `DGR_PREFIX` | `/data/data/io.github.cng605568art.dgrloader/files/prefix` |
| `DGR_RUNTIME_DIR` | Package root |
| `HOME`, `TMPDIR`, `XDG_RUNTIME_DIR` | Private folders of the app |
| `DISPLAY` | `:0` |
| `DGR_X11_SOCKET_DIR` | Folder that contains the X11 socket `X0`. Your libX11 must find the socket here (for example with a patched socket dir or a bind mount of `/tmp/.X11-unix`). |
| `DGR_GAME_DIR` | Host path of the game (also drive `D:`) |
| `DGR_GAME_EXE` / `DGR_GAME_EXE_UNIX` | Executable as Windows path / host path |
| `DGR_UE_PROJECT` | Unreal project name (folder name under `%LOCALAPPDATA%`) |
| `DGR_GRAPHICS_API` | `dx11`, `dx12` or `vulkan` — always `dx11` on non-Adreno GPUs |
| `DGR_VULKAN_DRIVER` | `turnip` (Adreno) or `vortek` (Mali, Xclipse, PowerVR, other) |
| `VK_ICD_FILENAMES` | Set from `vulkanIcds` for the selected driver, when the package provides it |
| `DGR_PRESET` | `battery_saver`, `balanced` or `high_quality` |
| `DGR_GPU_FAMILY` / `DGR_GPU_RENDERER` | e.g. `adreno` / `Adreno (TM) 740`, `mali` / `Mali-G57 MC2` — choose Turnip vs. another Vulkan path |
| `DXVK_ASYNC=1`, `MESA_SHADER_CACHE_DISABLE=false`, `BOX64_DYNAREC_STRONGMEM=1` | Stutter/stability defaults for UE5 |
| `MESA_SHADER_CACHE_DIR`, `DXVK_STATE_CACHE_PATH`, `VKD3D_SHADER_CACHE_PATH` | Persistent shader caches |
| `DXVK_HUD` | `fps,frametimes` when the FPS counter is enabled |

User variables from Settings → Custom environment variables are applied last and override everything.

## GPU selection

`GraphicsSelector` decides the driver and API before every launch (and for the Winlator hand-off):

| GPU | Vulkan driver | UE5 API |
|---|---|---|
| Qualcomm Adreno | Mesa Turnip | the user's choice (`-dx11` default) |
| Mali, Xclipse, PowerVR, other | Vortek | `-dx11` forced (DXVK) |

## Why Winlator's own files cannot be repackaged here

Winlator is LGPL-2.1 and its APK contains Box64, Wine, Mesa Turnip and Vortek, so copying them is
allowed with attribution. They still cannot simply be extracted into a DGR runtime package:

* **Vortek has two halves.** The ICD inside the Linux rootfs (`libvulkan_vortek.so`) only forwards
  Vulkan calls. The renderer that executes them, `libvortekrenderer.so`, is loaded by Winlator's
  Java class `com.winlator.xenvironment.components.VortekRendererComponent` and draws into
  windows of Winlator's built-in X server. Outside the Winlator app nothing runs that server, and
  DGR Mobile Loader uses Termux:X11 instead.
* **The rootfs is tied to Winlator's install path.** Its glibc loader, Box64 build and libraries
  expect `/data/data/com.winlator/files/…`, which another app cannot use.
* Wine in Winlator also depends on Winlator's Java side for display, audio, shared memory and input.

So on Mali phones the loader hands the game to Winlator (External app mode) with the Vortek and
`-dx11` settings filled in, instead of pretending to run Vortek itself.

## Why the APK targets API 28

Android 10+ forbids apps that target API 29 or newer from executing files they downloaded into
their own storage (W^X). Box64, Wine and their helpers are such files, so — like Termux and
Winlator — the loader targets API 28. This is fine for a sideloaded APK; it would not be accepted
on Google Play.

## Publishing a package to this repository

1. Build or obtain an arm64 runtime that follows this document.
2. Upload it somewhere reachable over HTTPS.
3. In GitHub → Actions → **Publish runtime package** → *Run workflow*, paste the URL and a tag.
4. The workflow validates the archive, converts it to `dgr-runtime-arm64.tar.xz`, records its
   SHA-256 and attaches both to a new Release. The app's default URL
   (`…/releases/latest/download/dgr-runtime-arm64.tar.xz`) then resolves to it.

Respect the licences of everything you redistribute: Box64 (MIT), Wine (LGPL-2.1+), DXVK (zlib),
VKD3D-Proton (LGPL-2.1), Mesa (MIT). LGPL components require offering the corresponding source.
