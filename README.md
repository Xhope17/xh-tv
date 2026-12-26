# xh-tv

Lightweight, ad-free Android TV launcher built in pure Java without Gradle or external dependencies.

## Features
- Minimalist rounded app grid with D-pad focus zoom
- Built-in dark gradients and custom local wallpaper support
- Customizable clock and date (position, 12h/24h format, size, visibility)
- Pin favorites, reorder apps with arrow keys, and hide/restore apps from the remote

## Build
Requires JDK (`javac`, `keytool`) and Android SDK `build-tools` + `platform` (`android.jar`) inside `.sdk/`.

```bash
./build.sh
```

Output: `xh-tv.apk`

## Install via ADB
```bash
adb connect <TV_IP>:5555
adb install -r xh-tv.apk
```
