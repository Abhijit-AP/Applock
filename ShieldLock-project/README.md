# Shield Lock

Simple app lock for Android (Kotlin, minSdk 30). No AccessibilityService.

## Build the APK
**Android Studio (easiest):** File > Open this folder, wait for Gradle sync, then Build > Build APK(s)
(or Build > Generate Signed App Bundle / APK is NOT needed; a signing key is already included).
Output: `app/build/outputs/apk/release/app-release.apk`

**Command line:** `./gradlew assembleRelease`

**GitHub (no installs):** push this folder to a new GitHub repo, open Actions > "Build APK" > Run workflow,
then download the `ShieldLock-apk` artifact.

Always build with the included `app/shieldlock.jks` key so new versions install over old ones.

## First run on the phone
1. Create a passcode (4 or 6 digits).
2. Settings: grant Usage access, Display over other apps, Notifications, unrestricted battery.
   On Samsung also add the app to Settings > Battery > Background usage limits > Never sleeping apps.
3. Optional: turn on "Require passcode to uninstall" (device admin).
4. On the main screen toggle the apps you want locked.
