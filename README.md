# PROJECT FULL SEND
## Galaxy S9 PUBG Mobile Stretch & Performance Suite (starlte)

A complete setup for running PUBG Mobile (`com.tencent.ig`) on a Samsung Galaxy S9 (SM-G960F, Exynos 9810) with a **stretched 4:3 aspect ratio** (wider character models), no crashes, and maxed-out performance/input responsiveness.

> **Status (2026-12-02):** Working on LineageOS 17 (Android 10/16-based build reported by ROM), rooted with KernelSU + LSPosed (Zygisk). The stretch hook, crash guard, auto-stretch watcher, performance script, and VisorX vibrance are all active.

---

## What this repo contains

| Path | Purpose |
|---|---|
| `app/src/main/java/com/carlo/stretch/MainHook.java` | LSPosed/Xposed module: display stretch hook + `WindowDecorActionBar` NPE crash fix |
| `app/src/main/AndroidManifest.xml` | Module manifest (scoped to `android` and `com.tencent.ig`) |
| `app/src/main/assets/xposed_init` | Legacy Xposed entrypoint |
| `app/src/main/res/values/arrays.xml` | `xposedscope` (`android`, `com.tencent.ig`) |
| `app/libs/XposedBridgeApi-82.jar` | Xposed API 82 (compileOnly) |
| `dist/stretch-fixed.apk` | Prebuilt, signed APK ready to install |
| `device-scripts/98-pubg-stretch-watch.sh` | Magisk/KSU `service.d` daemon: auto-apply stretch only when PUBG is foreground |
| `device-scripts/99-pubg-perf.sh` | Magisk/KSU `service.d` script: CPU/GPU/devfreq locks + input latency + no animations |
| `docs/logs/` | Sanitized LSPosed/logcat snippets from debugging |
| `docs/screenshots/` | Redacted result screenshots + device proof |
| `LICENSE` | MIT |

---

## 1) StretchDisplay LSPosed module

### What it does
1. **Stretches the display** by hooking `DisplayDevice.setProjectionLocked(...)` in the `android` (system_server) process and forcing the display projection to the full physical screen rect. When `wm size` is set to a non-native aspect ratio (e.g. 1080x1440 on a 1080x2220 panel), Android renders at that aspect and the hook stretches it to fill the panel — giving wider FOV / fatter models in PUBG.
2. **Fixes PUBG Facebook login crash** on fullscreen-forced setups. `ss.colytitse.setappfull` forces activities fullscreen; when Facebook `CustomTabActivity` opens with an ActionBar theme, Android 10's `WindowDecorActionBar.init()` fires a visibility callback before `mContainerView`/`mContext` are initialized, causing an NPE. The hook guards `doHide`/`doShow` while `mContext == null` and re-applies visibility after init.

### Android 16 / new ROM compatibility
The original hook assumed the old signature layout and crashed with:
```
java.lang.ClassCastException: android.graphics.Rect cannot be cast to java.lang.Integer
  at com.carlo.stretch.MainHook$1.beforeHookedMethod(MainHook.java:45)
```
On Android 16 the signature is:
```
setProjectionLocked(Transaction, int rotation, Rect layerStackRect, Rect displayRect, DebugTransactionDetails)
```
The fix: detect rotation by scanning args for `Integer`, and set the **last `Rect` arg** (displayRect) to the full physical size. See `MainHook.java`.

### Build

**Prereqs:** JDK 17, Android SDK platform 29/34, build-tools 33.0.1 (or compatible), `apksigner`/`zipalign`/`d8`. No Gradle wrapper required for the quick repack path.

**Quick repack (used in this project):**
```bash
JDK=/home/carlo/jdk-17.0.13+11
BT=/home/carlo/android-sdk/build-tools/33.0.1
AJ=/home/carlo/android-sdk/platforms/android-34/android.jar
P=/home/carlo/stretch-module

rm -rf /tmp/smbuild && mkdir -p /tmp/smbuild/{classes,dex}
$JDK/bin/javac -source 8 -target 8 -bootclasspath $AJ \
  -cp $P/app/libs/XposedBridgeApi-82.jar \
  -d /tmp/smbuild/classes \
  $P/app/src/main/java/com/carlo/stretch/MainHook.java

$BT/d8 --release --min-api 29 --output /tmp/smbuild/dex \
  $(find /tmp/smbuild/classes -name '*.class')

# Repack into base APK (replace classes.dex/classes2.dex)
python3 - <<'PY'
import zipfile
base='$P/app/build/outputs/apk/debug/app-debug.apk'
out='/tmp/smbuild/patched.apk'
with zipfile.ZipFile(base) as zin, zipfile.ZipFile(out,'w') as zout:
    for item in zin.infolist():
        if item.filename in ('classes.dex','classes2.dex'): continue
        zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
        zi.compress_type = item.compress_type
        zi.external_attr = item.external_attr
        zout.writestr(zi, zin.read(item.filename))
    zout.write('/tmp/smbuild/dex/classes.dex','classes.dex',compress_type=zipfile.ZIP_DEFLATED)
PY

$BT/zipalign -f -p 4 /tmp/smbuild/patched.apk /tmp/smbuild/aligned.apk
$BT/apksigner sign --ks ~/.android/debug.keystore \
  --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --out $P/dist/stretch-fixed.apk /tmp/smbuild/aligned.apk
$BT/apksigner verify --print-certs $P/dist/stretch-fixed.apk
```

### Install / activate
```bash
adb install -r dist/stretch-fixed.apk
# Enable in LSPosed Manager, scope: System Framework (android) + com.tencent.ig
adb reboot
```

Verify after reboot (LSPosed verbose log):
```
Stretch: class loaded
Stretch hooks: 1
Stretch: Rect(0, 0 - 2220, 1080) rot=1   # when in landscape
```

---

## 2) Auto-stretch watcher (only when PUBG is open)

**Problem:** `wm size` is global. Leaving it stretched makes the whole phone look weird.  
**Solution:** `device-scripts/98-pubg-stretch-watch.sh` polls the foreground window every 2s. When `com.tencent.ig` is focused, it applies the stretch resolution+density; when you leave, it resets to physical.

### Install
```bash
adb push device-scripts/98-pubg-stretch-watch.sh /data/local/tmp/
adb shell "su -c 'cp /data/local/tmp/98-pubg-stretch-watch.sh /data/adb/service.d/98-pubg-stretch-watch.sh && chmod 755 /data/adb/service.d/98-pubg-stretch-watch.sh'"
# Start now (or reboot)
adb shell "su -c 'nohup sh /data/adb/service.d/98-pubg-stretch-watch.sh >/dev/null 2>&1 &'"
```

### Config (edit variables at top of script)
```sh
PKG="com.tencent.ig"
STRETCH_W="1080"   # wm size width
STRETCH_H="1440"   # wm size height  -> 1440x1080 landscape = 4:3
STRETCH_D="432"    # wm density
```

### Notes
- Requires root (for `wm` and `dumpsys` from shell in service.d context). 
- Poll is every 2s, negligible CPU/battery impact. One-time relayout flicker on switch is expected.
- Disable: `su -c 'pkill -f pubg-stretch-watch.sh; wm size reset; wm density reset'` and remove the file from `/data/adb/service.d/`.

---

## 3) Performance + input latency script

`device-scripts/99-pubg-perf.sh` (Magisk/KSU `service.d`):

- **CPU:** lock all 8 cores to max (1950000 kHz) via `scaling_min_freq`.
- **GPU (Mali-G72):** lock min/max to 572000 via `dvfs_min_lock`/`dvfs_max_lock`.
- **Devfreq:** lock `mif` (1794000) and `int` (534000) via `scaling_devfreq_min`.
- **Animations:** window/transition/animator = 0, background_process_limit = 0.
- **Input booster:** touch/multitouch level 0 (strongest).
- **SurfaceFlinger low latency:** `debug.sf.latch_unsignaled=1`, `debug.sf.disable_backpressure=1`, phase-offset props set to 0 via `resetprop -n` (some take full effect after reboot).

> **Caution:** Locking CPU/GPU to max increases heat and battery drain. Use for gaming sessions. To revert, remove script and reboot, or manually reset sysfs nodes.

### Install
```bash
adb push device-scripts/99-pubg-perf.sh /data/local/tmp/
adb shell "su -c 'cp /data/local/tmp/99-pubg-perf.sh /data/adb/service.d/99-pubg-perf.sh && chmod 755 /data/adb/service.d/99-pubg-perf.sh'"
```

---

## 4) Vibrance (VisorX)

For screen vibrance/saturation we installed **Visor X v10.0** by Rafael System (Magisk module, id `visorx_by_rafael`).
- Source/release: https://github.com/ByRafaelSystem/magisk-visorx-fixed/releases/tag/V10.0
- Profile used: **FUERTE** (saturation 1.80, contrast 1.20).
- Control: KSU/Magisk WebUI, or write profile name to `/data/adb/modules/visorx_by_rafael/active_profile` and `touch trigger`.

VisorX handles vibrance via SurfaceFlinger color saturation; the perf script intentionally does *not* touch mdnie so they don't conflict.

---

## 5) Resolution options (1080x2220 panel)

| Landscape | Ratio | Pixels | Stretch | Density (suggested) | Notes |
|---|---:|---:|---:|---:|---|
| 1280x960 | 4:3 | 1.23M | strong | 384 | Lighter, more FPS |
| **1440x1080** | 4:3 | 1.55M | **strong** | **432** | **Current. Best stretch/clarity balance** |
| 1600x1080 | 3:2 | 1.73M | mild | 432 | Less distortion |

---

## 6) Dev notes (what broke / how it was debugged)

### The crash that looked like “stretch broke”
- Symptom: PUBG killed on Facebook login (`com.facebook.CustomTabActivity`).
- Logcat: `NullPointerException` in `WindowDecorActionBar.doHide()` / `AnimationUtils.loadInterpolator(mContext)`.
- Root cause: Android 10 `WindowDecorActionBar.init()` installs visibility callback before assigning `mContainerView`/`mContext`; with fullscreen forced by `ss.colytitse.setappfull`, callback fires early. Fixed by guarding `doHide`/`doShow` while `mContext == null`, then re-applying visibility after `init()`.

### Android 16 ROM swap regression
- After moving to LineageOS 17 / Android 16-based build, stretch stopped. LSPosed showed:
  - `docs/logs/android16-classcast.log`
- Cause: `setProjectionLocked` signature/layout changed. Old hook read args by fixed indices and cast a `Rect` to `Integer`.
- Fix: scan args by type (first `Integer` = rotation, last `Rect` = displayRect) and set displayRect to physical. Verified by `docs/logs/lsposed-stretch.log` (`Stretch hooks: 1`, no exceptions, rect becomes `Rect(0, 0 - 2220, 1080) rot=1` in landscape).

### Stretch-only-when-PUBG-open
- `wm size/density` is global, so a `service.d` watcher toggles it based on `dumpsys window` `mCurrentFocus/mFocusedApp`.
- Tradeoff: small relayout flicker on switch; negligible steady-state overhead (poll every 2s).

## 7) Troubleshooting

### Stretch not applying
- Check LSPosed log: `adb logcat -d | grep -i Stretch` or pull `/data/adb/lspd/log/verbose_*.log`. Look for `Stretch: class loaded`, `Stretch hooks: 1`, and no `ClassCastException`.
- Confirm scope: module must be enabled for `android` (System Framework) in LSPosed.
- Confirm `wm size` is a non-native aspect ratio.

### PUBG crashes on Facebook login
- Ensure StretchDisplay is enabled for `com.tencent.ig` scope too. Look for `Stretch guard err` in LSPosed logs.
- `ss.colytitse.setappfull` + CustomTabActivity + ActionBar theme is the trigger.

### Watcher not switching
- `adb shell "su -c 'ps -A | grep pubg-stretch'"` — should show the daemon.
- Manual test: `adb shell "su -c 'dumpsys window | grep -E mCurrentFocus'"`.
- Watcher must run as root to execute `wm` reliably in service.d.

### Revert everything
```bash
adb shell "su -c 'pkill -f pubg-stretch-watch.sh; wm size reset; wm density reset'"
adb shell "su -c 'rm /data/adb/service.d/98-pubg-stretch-watch.sh /data/adb/service.d/99-pubg-perf.sh'"
# Disable StretchDisplay in LSPosed, disable VisorX in Magisk/KSU, reboot
```

---

## Credits / references
- Xposed API 82: https://api.xposed.info/
- Visor X by Rafael System: https://github.com/ByRafaelSystem/magisk-visorx-fixed
- LSPosed: https://github.com/LSPosed/LSPosed

## Screenshots

> Player names / IDs / chat are redacted.

| PUBG Mobile (stretched 4:3, in-game) | Home screen (stretched applied) |
|---|---|
| ![PUBG stretched gameplay redacted](docs/screenshots/pubg-stretch-gameplay-redacted.png) | ![Home screen stretched redacted](docs/screenshots/home-stretch-redacted.png) |

### Device proof

Real About Phone crop (sensitive rows redacted) + on-device `getprop`/`wm` values:

![Device proof SM-G960F](docs/screenshots/device-proof.png)

## Disclaimer
Modifying system behavior via Xposed/LSPosed/root can cause bootloops, instability, or bans in online games. Use at your own risk. Keep backups.
