# SFD Customer APK — build

WebView wrapper for https://tamaraapp2026.github.io/tamara-site/customer/
Package: com.speedforce.customer · label: SFD · minSdk 23 · targetSdk 34

Built without Gradle using Android build-tools 34 + platform 34 android.jar + JDK 17:

```
aapt2 compile --dir proj/res -o res.zip
aapt2 link -o base.apk -I android.jar --manifest proj/AndroidManifest.xml -R res.zip \
  --java gen --min-sdk-version 23 --target-sdk-version 34 --version-code N --version-name V
javac -source 8 -target 8 -bootclasspath android.jar -cp android.jar -d classes \
  gen/com/speedforce/customer/R.java proj/src/com/speedforce/customer/MainActivity.java
d8 --lib android.jar --min-api 23 --output dexout/ $(find classes -name '*.class')
zip -j base.apk dexout/classes.dex     # classes.dex at APK root
zipalign -f -p 4 base.apk a.apk
apksigner sign --ks sfd-release.jks --ks-key-alias sfd --out SFD-Customer-N-vcM.apk a.apk
```

The signing key `sfd-release.jks` (alias `sfd`) must be reused for every update or
Android will refuse to install over the previous version. Its password is in the
user's vault. Bump versionCode on each release.

Web content is loaded from the live URL, so publishing web changes updates the app
without a new APK.
