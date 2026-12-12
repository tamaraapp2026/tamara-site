# SFD Customer app — Capacitor source (rebuildable)

Reproducible source for the SFD customer Android app. Last shipped build: **1.6 (versionCode 7)**.

The web app itself lives in `../../customer/` and is served from GitHub Pages; this project is only the
native shell (WebView + biometrics + in-app updater). Any web change reaches installed apps without a
new APK, because the shell loads the live URL.

## What is in here

```
capacitor.config.json      appId, appName, live server URL, allowNavigation (locked to our host)
package.json / lock        Capacitor 6 + capacitor-native-biometric
www/                       tiny placeholder bundle (the real UI comes from the live URL)
android/                   Gradle project (AGP 8.2.1, Gradle 8.2.1)
  app/src/main/java/com/speedforce/customer/
    MainActivity.java      Capacitor BridgeActivity + WebMessageListener for the biometric bridge
    BiometricBridge.java   Keystore + BiometricPrompt, request/response over postMessage
    UpdateChecker.java     reads customer-version.json, downloads and installs the new APK
  app/src/main/res/        brand icons, splash, strings ("SFD"), file_paths for the updater
```

No signing key, password, token or test data is included. `android/local.properties`, Gradle caches and
build outputs are excluded on purpose.

## Toolchain that built 1.6

| Tool | Version |
|---|---|
| JDK | Temurin 17.0.21 (JAVA_HOME must point at a JDK 17, not a JRE) |
| Gradle | 8.2.1 (the wrapper downloads it) |
| Android SDK platform | android-34 (`platforms/android-34/android.jar`) |
| Android build-tools | 34.0.0 (aapt2, d8, zipalign, apksigner) |
| Node / npm | 22.x / 10.x (only needed for `cap sync`) |
| Capacitor | @capacitor/core, cli, android = 6.x |
| Plugin | capacitor-native-biometric 4.2.2 (kept in package.json; the app talks to its own native bridge, the plugin is only a dependency of the earlier iteration — safe to drop if you prefer) |

## Build steps

```bash
# 1. install JS deps (creates node_modules)
npm ci

# 2. refresh native config/plugins from capacitor.config.json
npx cap sync android

# 3. build a signed release APK
cd android
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk        # must contain platforms/android-34 + build-tools/34.0.0
export SFD_KEYSTORE=/path/to/sfd-release.jks    # NOT in this repo — see below
export SFD_KEYSTORE_PASS='<from the user vault>'
./gradlew assembleRelease
# output: android/app/build/outputs/apk/release/app-release.apk
```

`app/build.gradle` reads `SFD_KEYSTORE` and `SFD_KEYSTORE_PASS` from the environment, alias `sfd`,
and signs the release build with them.

## The signing key (important)

Updates only install over the current app if the signature matches, so the **same** `sfd-release.jks`
(alias `sfd`, certificate CN=Speed Force, SHA-256 `d25a7b28…f340b`) must be reused for every release.

- The keystore file is **not** in this repo. The copy used to build 1.6 lives in the agent workspace at
  `/downloads/sfd-release.jks` and must be moved to permanent storage by the user.
- The keystore password is stored in the user's vault as the login item
  **“SFD Android signing key (sfd-release.jks)”**. Copy it with `tools vault write-file` when building.
- If the key is lost, existing installs cannot be updated in place: users must uninstall and reinstall.

## Version bumps

Bump both in `android/app/build.gradle`:

```gradle
versionCode 7   // +1 every release (Android compares this)
versionName "1.6"
```

Then publish the APK and update `customer-version.json` in the repo root (see below). Installed apps read
that file on launch and offer the update.

## Releasing a build

1. Build the signed APK (above).
2. Copy it to the repo root as `SFD-Customer-<versionName>-vc<versionCode>.apk` and also `SFD-Customer.apk`.
3. Update `customer-version.json`:

```json
{
  "app": "customer",
  "versionCode": 7,
  "versionName": "1.6",
  "url": "https://tamaraapp2026.github.io/tamara-site/SFD-Customer-1.6-vc7.apk",
  "minVersionCode": 1,
  "publishedAt": "2026-12-11T20:48:00+02:00",
  "md5": "<md5 of the apk>",
  "bytes": <size>,
  "notes": "short user-facing Arabic note"
}
```

4. Push. GitHub Pages takes 1–3 minutes to serve the new files; verify with
   `curl -o /dev/null -w '%{http_code}' https://tamaraapp2026.github.io/tamara-site/SFD-Customer-<...>.apk`.

## Security notes (why it looks like this)

- The biometric bridge is a `WebMessageListener` bound to `https://tamaraapp2026.github.io`, and rejects
  every message that is not from the main frame. `addJavascriptInterface` is deliberately **not** used.
- `server.allowNavigation` is limited to `tamaraapp2026.github.io`; any other host opens in the system browser.
- Bridge surface: `status`, `statusDetail`, `appVersion`, `hasSaved`, `mode` (read-only diagnostics),
  `enable(token, phone)`, `login()` (returns the session token only after a successful BiometricPrompt),
  `disable()`. No data-modifying calls.
- If the WebView does not support `WEB_MESSAGE_LISTENER`, the bridge stays off (fail closed) and the UI
  tells the user to update.
