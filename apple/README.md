# MHS Today for iPhone and Apple Watch

Native SwiftUI apps (not a web page in an app shell), written to the same design as the Android apps next to
them:

| | |
|---|---|
| `MhsCore/` | The schedule logic and the mhstoday.com API in Swift, a port of `../shared`. **Tested**: `scripts/test-core.sh` checks it against the same 28,800 answers from the site's own JavaScript (it passes, on Linux and macOS). |
| `iOS/` | The iPhone/iPad app: **Now** (Simple mode: clock, block you're in, countdown, what's next, the day's schedule), **Today** (any school day's schedule, Previous/Next), **Classes** (blocks, teachers, rooms, lunch, where each meets), **Settings** (options, the class timer, sign in/out). Works offline from the saved copy. |
| `Widgets/` | Home-screen widgets (small, medium), lock-screen widgets (circular, rectangular, inline), and the **class timer Live Activity** (lock screen, Dynamic Island, and on a paired Apple Watch's Smart Stack). |
| `Watch/` | The Apple Watch app: Now, schedule, settings. Signed in by the iPhone. |
| `WatchWidgets/` | Watch-face complications (circular, corner, rectangular, inline) and a Smart Stack card with a live countdown. |
| `Shared/` | What the targets share: the saved copy (app group), Keychain, colors, the Live Activity's data, the phone-to-watch link. |

## The class timer (optional)

Settings › **Show class and time left**, off by default (the Apple Watch app has the same switch):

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
simulators. Widgets, the Live Activity and a real device have not been tried yet.

## Sign in

MHS Today signs in with Google only, and Google doesn't allow sign-in inside an app. Like the Android app's
paste option: sign in at mhstoday.com in a Private window on a computer, copy the `__Host-mhs_sid` cookie, close the
window without signing out, and paste it in Settings › Sign in. The watch is signed in by the phone (WatchConnectivity).
A one-tap "Sign in with Google" would need the site to publish an `apple-app-site-association` file for the app (a
site change), so it isn't there.

## Not in the iPhone app (yet)

The Android app also has the site's Assignments, Events, Calendar, Lunch, Friends, Groups, Links, Feedback, Profile
and Admin pages built in. The iPhone app has Now, Today and Classes; those pages are still on mhstoday.com.
