# MHS Today apps

Apps for [MHS Today](https://mhstoday.com), the schedule site for Mukwonago High School students: its
**Simple mode** (the day letter, the block you're in, a live countdown and what's next) on your watch and phone,
with your own classes when signed in, and working offline.

MHS Today is an independent student project by its own authors; these apps are separate clients that read the
same endpoints the site's own pages use (`/api/calendar`, `/api/me`, `/api/classes`) and need no change to the
server.

| App | Folder | Status |
|---|---|---|
| Wear OS watch (Pixel Watch, Galaxy Watch 4+, …): app, tile, watch-face complication | [`wear/`](wear) | Done |
| Android phone (Android 8+): the site's pages built in, Simple mode, home-screen widget | [`phone/`](phone) | Done (lesson plans and Admin stay on the site) |
| iPhone and iPad: SwiftUI app, widgets, lock-screen widgets, **Live Activity** | [`apple/`](apple) | Builds in Xcode 26.4 and runs in the simulator; not tried on a real iPhone yet |
| Apple Watch: app, complications, Smart Stack card | [`apple/`](apple) | Same (watch simulator) |
| Garmin (Forerunner, Venu, fenix…): widget and glance | [`garmin/`](garmin) | Compiles for every watch in its manifest (Connect IQ SDK 9.3.1); not run on a watch or in the simulator yet |

**Class timer** (optional, off by default, a switch in every app's options): your class and the time left as an
Android 16 Live Update / Wear OS Ongoing Activity ([`android-common/.../ClassTimer.kt`](android-common/src/main/kotlin/app/mhstoday/common/ClassTimer.kt)),
an iPhone Live Activity (mirrored on a paired Apple Watch), and a Garmin glance.

## How it's built

```
shared/      the schedule logic and mhstoday.com API, used by every app (plain Kotlin)
apple/       the iPhone and Apple Watch apps (Swift; MhsCore is the same logic in Swift, tested against the same answers)
garmin/      the Garmin Connect IQ widget (Monkey C)
android-common/  what the Android apps share: the saved copy, sync, options, adb sign-in
wear/        the Wear OS watch app
phone/       the Android phone app
docs/        porting notes for other watches
tools/       make-fixture.js: the site's own answers that shared/'s tests check against
debug-signing/  the key every build is signed with, so new builds install over old ones
```

`shared/` is a line-by-line port of the site's `public/js/calendar.js`, `public/js/bellSchedule.js` and the
`state()` of `public/js/pages/simple.js`. `SchoolLogicTest` checks it against 28,800 answers from that JavaScript
(every day of a school year, many times of day, three sets of classes); `tools/make-fixture.js` regenerates them:

```sh
node tools/make-fixture.js <mhs-today checkout> <saved /api/calendar> shared/src/test/resources/fixture.json
gzip -9 shared/src/test/resources/fixture.json
```

## Everything stays in the app

Every page of mhstoday.com is built into the apps; nothing sends you to the browser. Links to other websites
(school links, group links, the lunch menu's source) open in an in-app page with a close button
(Android `ui/web/WebPageActivity.kt`, iPhone `iOS/Views/WebPageView.swift`). Only mail, phone and calendar
links go to the app made for them, and "Sign in with Google" uses the system sign-in sheet (Google refuses
sign-in inside an app's own web view).

## Announcement notifications

When an admin posts an announcement (Admin → Announcements), the phone apps show a notification. They read
`GET /api/notices` (public) about every 15 minutes on Android (WorkManager) and whenever iOS wakes the iPhone app
(asked for every 30 minutes), plus each time the app opens. The first check after installing stays quiet. Watches
get them too: a paired Wear OS watch, Apple Watch or Garmin watch shows the phone's notifications. Debug Android
builds can show a test one: `adb shell am broadcast -n app.mhstoday.phone/.notify.TestAnnouncement --es text Hi`.

## Build

Needs JDK 21 and the Android SDK (platform 37.2).

```sh
./gradlew :shared:test               # the schedule logic against the site's JavaScript
./gradlew :wear:assembleRelease      # the watch app
./gradlew :phone:assembleRelease     # the phone app
```

Every pull request is tested on the homelab runner (`.github/workflows/test.yml`: the schedule logic, both Android
apps built and linted, `MhsCore` in a Swift container). Releases come from release-please: merging its release pull
request tags `vX.Y.Z` and attaches `mhs-today-phone`, `mhs-today-phone-preview` and `mhs-today-wear` APKs
(`.github/workflows/release.yml`). Commits and pull request titles follow conventional commits. The Apple and Garmin
apps aren't built there yet.

## Signing in

MHS Today signs in with Google only. The phone app has **Sign in with Google**: it starts the site's own
sign-in, opens Google's page in a Chrome Custom Tab, and catches the redirect back to
`https://mhstoday.com/auth/google/callback` (Android asks you once to let the app open mhstoday.com links).
The phone app and the watch app stay signed in together: signing in or out on one does the same on the
other, over the watch's own connection to the phone (Google's Wearable Data Layer, which only connects apps with
the same ID and signing key, so both apps are `app.mhstoday.phone`). Sessions last 60 days. The other ways are still there, folded away under "Other ways to sign in":
`tools/sign-in.sh` (sign in on a computer, sent over USB), or copying the `__Host-mhs_sid` cookie from a browser
and pasting it in. The watch is signed in over adb.

## Credits

The apps' icon is mhstoday.com's M (`public/app-icon-512.png`), traced into a vector. MHS Today is
licensed under the PolyForm Noncommercial License 1.0.0
(<https://polyformproject.org/licenses/noncommercial/1.0.0>), and these apps are a free, noncommercial companion
to it.

Required Notice: Copyright (c) 2026 Lawson Fingland <itclub@mhsit.club> (https://github.com/coolguy1333)
