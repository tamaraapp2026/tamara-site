# SFD Customer — released builds

## 1.6 (versionCode 7) — 2026-12-11
- Biometric bridge rebuilt as a WebMessageListener: origin-locked to https://tamaraapp2026.github.io,
  main-frame only, addJavascriptInterface removed.
- server.allowNavigation locked to our host, so the WebView never renders a third-party page.
- Biometric API reduced to read-only diagnostics + enable/login/disable; the session token is returned
  only after a successful system biometric prompt.
- Two biometric modes: crypto-bound (strong biometrics) and auth-only (weak biometrics), with precise
  error codes instead of one generic message.
- In-app diagnostics line in Account: app version, bridge present, biometric status, mode.
- Map library (Leaflet) vendored locally: no third-party script runs on the tracking screen.
- In-app updater (customer-version.json + FileProvider) unchanged from 1.2.

## 1.5 (vc6) / 1.4 (vc5) — diagnostics iterations
Status codes from BiometricManager, auth-only fallback mode, explicit error messages, PIN fallback.

## 1.2 (vc3) — first Capacitor build
Native shell with brand icons/splash, in-app updater, geolocation permission.

## 1.1 (vc2) — first APK
Plain WebView shell with the same package id and signing key.
