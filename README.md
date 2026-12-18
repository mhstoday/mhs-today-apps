# MHS Today for Wear OS

[MHS Today](https://mhstoday.com)'s **Simple mode** on a watch (built for a Pixel Watch, works on Wear OS 3+):
the date and day letter, a big clock, the block you're in, a second-by-second countdown and what's
next, with the day's bell schedule below. Also on the watch face:

- **Complication** (long-press the watch face → Edit → Complications → MHS Today): the block you're in with a
  live countdown. Short ("12m" over "Chemistry"), long ("Hour 3 – Chemistry · 12m left") or a ring that
  empties as the block runs out.
- **Tile** (swipe from the watch face): a live clock, the block you're in, a live countdown and what's next.
  Its **Options** button opens Tile options: "Same as the app" (the default) follows the app's Options, or turn
  it off to give the tile its own (date, seconds, 24-hour, minutes only, what's next, color, background).
  Wear OS has no edit button for tiles, hence the button on the tile itself.

- **Your classes**: signed in, it shows your own classes and lunch, as the site does. Signed out, the school's bell schedule.
- **Offline**: the school calendar (every school day, day letter and custom schedule of the year) and your
  classes are saved on the watch, and everything is worked out on the watch, so it keeps working with no
  connection. It refreshes when opened and every 6 hours in the background.
- **Options**: what's next, today's schedule, date, seconds, 24-hour clock, minutes-only, color and background.

This is an independent client: it reads the same public endpoints the site's own Simple mode page uses
(`/api/calendar`, `/api/me`, `/api/classes`) and needs no change to the server.

## Install

The latest APK is on the `apk` branch:

```sh
gh api -H "Accept: application/vnd.github.raw" "repos/EphraimSonnenberg/mhs-today-wearos/contents/mhs-today-watch.apk?ref=apk" > mhs-today-watch.apk
adb install -r mhs-today-watch.apk
```

Builds are signed with `debug-signing/debug.keystore`, so every build installs over the last one.

## Sign in

MHS Today signs in with Google only, which a watch can't show, so the watch borrows a session from a browser:

1. In a private/incognito window on your computer, sign in at mhstoday.com.
2. DevTools (F12) → Application → Cookies → `https://mhstoday.com` → copy the value of `__Host-mhs_sid`.
3. Close the window (don't press Sign out; that would end the watch's session too).
4. With the watch on adb: `tools/link-watch.sh` and paste the value. It answers `Signed in as …`.

You can also type the value on the watch (Sign in → Type session). Sessions last 60 days. **Sign out** on the
watch ends the session on the site too.

## Build

Needs JDK 21 and the Android SDK (platform 37.2).

```sh
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew :app:testDebugUnitTest    # checks the day letter / bell logic against the site's own JavaScript
```

`app/src/main/java/app/mhstoday/watch/logic/` is a line-by-line port of the site's `public/js/calendar.js`,
`public/js/bellSchedule.js` and the `state()` of `public/js/pages/simple.js`. `SchoolLogicTest` checks it
against 28,800 answers from that JavaScript (`tools/make-fixture.js` regenerates them:
`node tools/make-fixture.js <mhs-today checkout> <saved /api/calendar> app/src/test/resources/fixture.json && gzip -9 …`).
