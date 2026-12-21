# MHS Today for Garmin watches (Connect IQ)

A native Connect IQ widget (Monkey C) for Forerunner, fenix, Venu, vivoactive and epix watches:

- **Detail view**: Day letter, the block you're in, a live countdown, what's next.
- **Glance** (in the glance loop): the Day letter, or, with the optional **class timer** turned on, your class and
  the time left. Settings in the Garmin Connect (or Garmin Connect IQ) phone app: *Class timer in the glance* (off by
  default), *24-hour clock*, and *Session* (paste the `__Host-mhs_sid` cookie, as for the other apps, to see your
  own classes; without it the app shows "Hour 3" etc.).
- The school calendar and your classes are fetched through the phone and saved on the watch, so it works offline.
  The schedule logic (`source/Schedule.mc`) is a port of the same logic the other apps use.

**Status: runs in Garmin's simulator.** `monkeyc` (Connect IQ SDK 9.3.1) builds it for every watch in `manifest.xml`,
and the glance and the detail view were run in the simulator as a fenix 7 (calendar fetched, the day shown). It
has not been on a real watch yet, and the signed-in view (your classes) has not been tried.

## Build

1. Install the [Connect IQ SDK](https://developer.garmin.com/connect-iq/sdk/) with its SDK Manager (sign in, download
   the SDK and the devices in `manifest.xml`), and a JDK 17+.
2. Make a developer key once: `openssl genrsa -out developer_key.pem 4096 && openssl pkcs8 -topk8 -inform PEM -outform DER -in developer_key.pem -out developer_key.der -nocrypt`.
3. `monkeyc -d fenix7 -f monkey.jungle -o MhsToday.prg -y developer_key.der`
4. Copy `MhsToday.prg` to the watch's `GARMIN/Apps` folder over USB (or test with the simulator: `monkeydo MhsToday.prg fenix7`).

Not done: a watch-face complication (Connect IQ complications need the app running to publish a value) and the Connect IQ
Store listing (needs a Garmin developer account).
