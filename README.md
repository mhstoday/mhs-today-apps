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
| Android phone (Android 8+): the site's pages built in, Simple mode, home-screen widget | [`phone/`](phone) | Done (Friends, Groups next) |
| iPhone and Apple Watch | | Planned: needs a Mac (see [porting notes](docs/PORTING.md#apple-watch-most-students-needs-a-mac)) |
| Garmin (Forerunner, Venu, Fenix…): app, glance, watch-face complication | `garmin/` | Planned (see [porting notes](docs/PORTING.md#garmin-forerunner-venu-fenix)) |

## How it's built

```
shared/      the schedule logic and mhstoday.com API, used by every app (plain Kotlin)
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

## Build

Needs JDK 21 and the Android SDK (platform 37.2).

```sh
./gradlew :shared:test               # the schedule logic against the site's JavaScript
./gradlew :wear:assembleRelease      # the watch app
./gradlew :phone:assembleRelease     # the phone app
```

## Signing in

MHS Today signs in with Google only, and Google doesn't allow its sign-in inside apps' own web views, so the
apps borrow a session from a browser where you're signed in: copy the `__Host-mhs_sid` cookie from
mhstoday.com and paste it in (or send it over adb). Sessions last 60 days. If the site ever
adds a "link a device" code, every app could use that instead.
