#!/usr/bin/env bash
# Signs the MHS Today watch app in with your mhstoday.com session, over adb.
#
# 1. In a private/incognito window, sign in at https://mhstoday.com (a fresh sign-in just for the watch:
#    closing the window later doesn't sign the watch out; "Sign out" on the site would).
# 2. Open DevTools (F12) → Application (Chrome) or Storage (Firefox) → Cookies → https://mhstoday.com,
#    and copy the value of __Host-mhs_sid.
# 3. With the watch connected to adb, run:  wear/tools/link-watch.sh   and paste it when asked.
# (Signed in on the phone app? The watch is signed in too, by itself.)
# The session lasts 60 days; after that the watch goes back to the school bell schedule until you do this again.
set -euo pipefail
token="${1:-}"
if [ -z "$token" ]; then
  read -r -s -p "Paste your __Host-mhs_sid value: " token
  echo
fi
adb shell am broadcast -a app.mhstoday.phone.LINK -p app.mhstoday.phone --es token "'$token'" \
  | sed -n 's/.*data="\(.*\)".*/\1/p'
