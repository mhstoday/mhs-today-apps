#!/usr/bin/env bash
# Signs the MHS Today phone app in with your mhstoday.com session, over adb (or paste it in the app instead:
# Sign in → Paste and sign in).
#
# 1. In a private/incognito window, sign in at https://mhstoday.com (a fresh sign-in just for the phone:
#    closing the window later doesn't sign the phone out; "Sign out" on the site would).
# 2. Open DevTools (F12) → Application (Chrome) or Storage (Firefox) → Cookies → https://mhstoday.com,
#    and copy the value of __Host-mhs_sid.
# 3. With the phone connected to adb, run:  phone/tools/link-phone.sh [-s <serial>]   and paste it when asked.
set -euo pipefail
serial=()
if [ "${1:-}" = "-s" ]; then serial=(-s "$2"); shift 2; fi
token="${1:-}"
if [ -z "$token" ]; then
  read -r -s -p "Paste your __Host-mhs_sid value: " token
  echo
fi
adb "${serial[@]}" shell am broadcast -a app.mhstoday.phone.LINK -p app.mhstoday.phone --es token "'$token'" \
  | sed -n 's/.*data="\(.*\)".*/\1/p'
