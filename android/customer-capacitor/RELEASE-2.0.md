# SFD Customer — 2.0 (versionCode 8) — 2026-12-12

Signing-key rotation release. No user-facing feature change.

- New signing key `sfd-release-2.0.jks` (RSA 4096, valid to 2054-04-29, alias `sfd`,
  certificate SHA-256 `139ab45925e1a512a336b40408e7dfde831627003e1e26ef3ec9e2c9f3bf6c03`),
  kept in the private repo `tamaraapp2026/tamara-delivery` under `android/keys/`; password in the
  user's vault item "SFD Android signing key 2.0 (sfd-release-2.0.jks)".
- The previous key was exposed in this public repo's history, so it is retired for good.
- Same applicationId `com.speedforce.customer`, so this build **cannot install over 1.x**. Every
  installed copy must be uninstalled and reinstalled once (loses session, saved fingerprint and cart;
  the profile photo stays on the server).
- Published as `SFD-Customer-2.0-vc8.apk`. `customer-version.json` deliberately still points at
  1.6/vc7 so the in-app updater does not offer an update that would fail on the signature check.
