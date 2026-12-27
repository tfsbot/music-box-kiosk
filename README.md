# Music Box Kiosk

Turns a spare Android phone into a simple music player and camera for a child. There is one home screen with **Music** (YouTube Music), **Camera**, **My Photos** and the Bluetooth speaker. Everything else is out of reach until a parent enters a PIN.

## What it does

- Locks the phone to YouTube Music, the camera and a built-in photo viewer. No Play Store, browser, settings or recent apps.
- No lock screen. After a restart it comes straight back, still locked.
- Tapping the speaker bar restarts Bluetooth so the phone reconnects to its last speaker.
- Keeps photos on the phone: hides Google Photos and similar apps, denies photo access to other apps, and cuts the camera app off from the internet.
- Holding the power button shows the power menu.
- Optionally switches the cellular radio off.

The app has no internet permission, ads or tracking.

<img src="docs/home.png" width="260" alt="Home screen with big Music, Camera and My Photos buttons and a speaker bar">

## Before you start

- A phone with **Android 10 or newer**, and YouTube Music installed or available from the Play Store.
- **A factory reset.** Android only allows this kind of lockdown on a phone with no accounts. Back up anything you want first.
- A computer with [Android platform-tools](https://developer.android.com/tools/releases/platform-tools) (adb).

> **Emergency calls:** do not rely on a locked phone to reach emergency services. The emergency dialer was blocked in testing, even though the power menu still shows an Emergency button.

## Set up

1. Factory reset the phone. **Skip** adding a Google account.
2. Turn on USB debugging: Settings > About phone, tap *Build number* seven times, then Developer options > USB debugging.
3. Download `MusicBoxKiosk.zip` from this project's Releases page and unzip it, or [build it yourself](#build).
4. Plug the phone in, allow the computer on its screen, and run one of:

   ```
   powershell -ExecutionPolicy Bypass -File setup.ps1      # Windows
   bash setup.sh                                           # macOS, Linux, Git Bash
   ```

   To switch cellular off too, add `-NoCellular` (Windows) or `--no-cellular`.
5. On the phone, press and hold **Music Box** at the top left for the parent menu. Connect Wi-Fi, add a Google account under *All Android settings*, install YouTube Music if needed, and pair the speaker.
6. Go back to Music Box and tap the **red bar**. The first time, it asks you to choose a PIN.
7. Turn USB debugging off, then lock again.

## Parent menu

Press and hold **Music Box**, then enter the PIN: lock, pair a speaker, Wi-Fi, all Android settings, normal home screen, change PIN, or remove lockdown completely. Five wrong PINs block it for a minute, and each wrong one after that doubles the wait, up to an hour. Restarting does not reset this.

**Forgotten PIN?** The only way back in is a factory reset, which erases the photos.

## Build

Needs JDK 17+ and the Android SDK (`build-tools;34.0.0`, `platforms;android-34`). There is no Gradle and no libraries.

```
./build.sh
```

The first build creates `signing.jks` and `signing.pass`. **Back them up and never share them.** A phone only accepts updates signed with the same key, so one set up from a release needs release updates, and one set up from your own build needs your builds. To update a phone, build again and rerun the setup script; the PIN and settings are kept.

## Known limits

- Developed on one phone, a BLU View 5 (B160V, Android 14). Other models may use a different camera app or have extra apps that behave differently, so check yours before handing it over.
- The camera app's own thumbnail button may do nothing while locked. Use My Photos.
- Photos can still be copied off with a USB cable or by a parent who unlocks the phone. "Remove lockdown completely" also removes the photo protection.
- Music with the screen off generally needs YouTube Premium. YouTube Music's own content settings still apply, so set those on the account.

## License

[MIT](LICENSE). Not affiliated with Google, YouTube or BLU.
