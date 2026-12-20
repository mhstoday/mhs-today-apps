# Porting MHS Today to other watches

> The Apple (`apple/`) and Garmin (`garmin/`) apps are now written; these are the research notes they started from.

Research from December 2026. Every port has the same two building blocks, whatever the language:

- **The schedule logic.** In Kotlin in [`shared/`](../shared); a port in another language can be checked against
  the same answers (`shared/src/test/resources/fixture.json.gz`: 28,800 cases from the site's own JavaScript).
- **Signing in.** Google won't sign in inside an app's own web view, and the server can't be changed, so every
  port takes the `__Host-mhs_sid` session copied from a browser (pasted into a phone app or settings page, or sent
  over adb). A "link a device" code on the site would replace this for every app at once.

## Wear OS watches (Galaxy Watch 4+, OnePlus, TicWatch…): works now

The [`wear/`](../wear) app runs on any Wear OS 3+ watch, tile and complication included. Most have no USB data
connection, so install over Wi-Fi debugging (Developer options: tap the software version in Settings)
([Android Authority](https://androidauthority.com/wear-apk-install-app-3621609/),
[anexplorer](https://anexplorer.io/devmode/android/watch)). One UI 8 Watch on Galaxy watches changed how tiles are
laid out ([Android Central](https://www.androidcentral.com/wearables/new-galaxy-watch-8-tiles-are-best-part-of-one-ui-8-watch));
ours is a standard full-screen tile, but it's untested on a Galaxy watch. Effort: none, or the Play Store
($25 developer account and review; ask the site's owner before publishing under the MHS Today name).

## Apple Watch: most students, needs a Mac

A Swift/SwiftUI rewrite (about 1,000 lines). WidgetKit complications and Smart Stack widgets can count down live
with no updates ([WWDC26](https://developer.apple.com/videos/play/wwdc2026/8014/)). Sign-in: paste the session in a
small iPhone app, which passes it to the watch. Needs a Mac with Xcode and an iPhone; a free Apple account's
installs expire after 7 days, the paid one is $99 a year. One developer reported watchOS 27 beta complications
stopping after each app update until a reboot
([forum](https://developer.apple.com/forums/thread/844423)). Effort: medium to high. Kotlin Multiplatform could
share `shared/` with it, after replacing `org.json` and `java.time` with multiplatform libraries.

## Garmin (Forerunner, Venu, Fenix…)

A Monkey C rewrite; the Connect IQ SDK runs on Linux. A *glance* (Garmin's tile) and a watch-face complication;
data through the phone with `makeWebRequest`, saved on the watch. Google sign-in is blocked in Connect IQ's
browser ([forum](https://forums.garmin.com/developer/connect-iq/f/discussion/5106/makeoauthrequest---google-signin---disallowed_useragent),
[docs](https://developer.garmin.com/connect-iq/core-topics/authenticated-web-services)), so the session goes in the
app's settings in the Garmin Connect phone app. Install by copying the `.prg` over USB, or the Connect IQ Store.
Effort: medium.

## Amazfit (Zepp OS)

Zepp OS apps are JavaScript, so the site's `calendar.js` and `bellSchedule.js` can be used almost as they are. A
phone-side service fetches the data, the watch saves it, and a widget or shortcut card shows it
([architecture](https://docs.zepp.com/docs/guides/architecture/arc/),
[widgets](https://docs.huami.com/docs/guides/framework/device/secondary-widget/)). The session goes in the Zepp
app's settings page. Effort: medium, the easiest logic of any port.

## Fitbit: not possible

Google stopped installs and updates of third-party apps and clock faces on November 28, 2026, and the newer
Fitbit devices take none at all
([the5krunner](https://the5krunner.com/2026/11/09/quick-read-fitbit-shuts-third-party-apps-out-of-its-gallery/),
[Forbes](https://www.forbes.com/sites/andrewwilliams/2026/11/11/fitbit-versa-4-and-sense-2-will-lose-even-more-features/)).
