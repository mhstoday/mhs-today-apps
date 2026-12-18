# MHS Today for Android phones

[MHS Today](https://mhstoday.com)'s **Simple mode** on an Android phone (Android 8 and newer): the date and day
letter, a big clock, the block you're in, a second-by-second countdown and what's next, with the day's bell
schedule below.

- **Home-screen widget** (long-press the home screen → Widgets → MHS Today): a live clock, the block you're in,
  a live countdown and what's next. Resize it to show more or less. Long-press it → the pencil / Widget settings
  for its options: "Same as the app" (the default) follows the app's Options, or turn it off to give the widget
  its own. It redraws itself at each bell, with no internet needed.
- **Your classes**: signed in, it shows your own classes and lunch, as the site does. Signed out, the school's
  bell schedule.
- **Offline**: the school calendar and your classes are saved on the phone and everything is worked out on the
  phone. It refreshes when opened and every 6 hours in the background.
- **Options**: what's next, today's schedule, date, seconds, 24-hour clock, minutes-only, keep the screen on,
  color and background (black, the site's dark blue, light).

## Install

The latest APK is on the `apk` branch:

```sh
gh api -H "Accept: application/vnd.github.raw" "repos/EphraimSonnenberg/mhs-today-apps/contents/mhs-today-phone.apk?ref=apk" > mhs-today-phone.apk
adb install -r mhs-today-phone.apk
```

(or copy the APK to the phone and open it, allowing installs from that app.)

## Sign in

MHS Today signs in with Google only, which can't happen inside an app, so the phone borrows a session from a
browser:

1. In a private/incognito window on a computer, sign in at mhstoday.com.
2. DevTools (F12) → Application (Chrome) or Storage (Firefox) → Cookies → `https://mhstoday.com` → copy the
   value of `__Host-mhs_sid`.
3. Close the window (don't press Sign out; that would end the phone's session too).
4. Either paste it in the app (Sign in → Paste and sign in), or with the phone on adb run
   `phone/tools/link-phone.sh` and paste it there.

Use a fresh sign-in for each device: signing out on one device ends that session everywhere it's used.

## Build

From the repo root (needs JDK 21 and the Android SDK, platform 37.2):

```sh
./gradlew :phone:assembleRelease    # phone/build/outputs/apk/release/phone-release.apk
```
