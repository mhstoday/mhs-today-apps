# MHS Today for iPhone and Apple Watch

Native SwiftUI apps (not a web page in an app shell), written to the same design as the Android apps next to
them:

| | |
|---|---|
| `MhsCore/` | The schedule logic and the mhstoday.com API in Swift, a port of `../shared`. **Tested**: `scripts/test-core.sh` checks it against the same 28,800 answers from the site's own JavaScript (it passes, on Linux and macOS). |
| `iOS/` | The iPhone/iPad app, laid out like the Android app (and the site on a phone): the blue bar with the M on top, pages as cards, the tabs at the bottom, More in a sheet. **Today** (the day and its letter, what's happening now, the schedule with your classes, Previous/Next, the next two weeks), **My classes**, **Simple mode** (clock, block you're in, countdown, what's next, the day's schedule) with its **Options**, and **Account** (sign in/out, update now). Works offline from the saved copy. |
| `Widgets/` | Home-screen widgets (small, medium), lock-screen widgets (circular, rectangular, inline), and the **class timer Live Activity** (lock screen, Dynamic Island, and on a paired Apple Watch's Smart Stack). |
| `Watch/` | The Apple Watch app: Now, schedule, settings. Signed in by the iPhone. |
| `WatchWidgets/` | Watch-face complications (circular, corner, rectangular, inline) and a Smart Stack card with a live countdown. |
| `Shared/` | What the targets share: the saved copy (app group), Keychain, colors, the Live Activity's data, the phone-to-watch link. |

## The class timer (optional)

Options › **Show class and time left**, off by default (the Apple Watch app has the same switch):

- **iPhone**: a Live Activity names the class you're in and counts down to the bell, with a progress bar and what's
  next. The countdown ticks by itself. The class changes at each bell when the app updates the activity: when you
  open the app, and when iOS wakes it near the bell (a background refresh the app asks for; iOS decides the exact
  moment, so the name can lag a little while the app is closed, and the activity goes "stale" at the bell so an old
  class is never shown as current). Exact, instant updates would need push updates from a server and an Apple
  developer account's push key; nothing in the apps needs that to work.
- **Apple Watch**: a paired watch shows the iPhone's Live Activity in its Smart Stack (watchOS 11+); the watch card
  and complications count down on their own and are raised in the Smart Stack while a class is on.
- The Android apps have the same option (a Live Update on Android 16, an Ongoing Activity on Wear OS).

## Build (needs a Mac with Xcode 16+)

```sh
brew install xcodegen
cd apple && xcodegen            # makes MhsToday.xcodeproj from project.yml
open MhsToday.xcodeproj         # set your team in Config.xcconfig (or in each target's Signing tab), then Run
```

You need to create the app group `group.app.mhstoday` (Signing & Capabilities > App Groups) for the four targets;
Xcode does it for you with automatic signing. The app and the watch app are separate installs of the same
project: run the `MhsToday` scheme on a paired iPhone and the watch app installs with it.

What was and wasn't checked: `MhsCore` is tested on Linux and macOS. All four targets build with Xcode 26.4
(`xcodebuild -scheme MhsToday -destination 'generic/platform=iOS Simulator' build`; don't pass `-sdk`, it would
force the watch targets onto the iOS SDK), and the iPhone and watch apps start in the iOS 26.4 and watchOS 26.4
simulators. The iPhone app (without the watch app) was installed on a real iPhone with iloader. Widgets and the
Live Activity have not been tried yet.

## Sign in

MHS Today signs in with Google only, and Google doesn't allow sign-in inside an app. Like the Android app's
paste option: sign in at mhstoday.com in a Private window on a computer, copy the `__Host-mhs_sid` cookie, close the
window without signing out, and paste it in Sign in (Account). The watch is signed in by the phone (WatchConnectivity).
A one-tap "Sign in with Google" would need the site to publish an `apple-app-site-association` file for the app (a
site change), so it isn't there.

## Light and dark

Today and My classes follow the phone's light or dark mode, with the site's colors (the same values as the Android
app's `SiteUi.kt`). Simple mode, Options, Account and the widgets use Simple mode's own background (Black, Dark blue
or Light) and color, chosen in Options (the same values as `Theme.kt`). The Live Activity is always white on dark.

Debug builds can start on any page for simulator screenshots: `xcrun simctl launch <id> app.mhstoday.ios -screen
simple` (today, classes, simple, options, account), `-more YES` (the More sheet), `-demo YES` (a sample student's
classes, nothing saved).

## The site's pages, built in

Like the Android app, the iPhone app has the site's Assignments, Events, Calendar, Lunch, Friends, Groups, Links,
Profile and Feedback pages and class editing built in (iOS/Site/, ported from phone/…/ui/site/), reading the same
/api endpoints with your session; each answer is saved for offline. Nothing opens Safari: other websites open in
an in-app page (iOS/Views/WebPageView.swift). The Admin page is still Android/admin.mhstoday.com only.
Debug screenshots of the signed-in pages: `-screen assignments -demo YES -demofile <path to the Android preview's
phone/src/preview/assets/demo.json>`. Announcements become notifications (iOS/Announcements.swift; debug:
`-testAnnouncement "text"`).
