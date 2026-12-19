#!/usr/bin/env bash
# Signs the MHS Today phone or watch app in, from a computer, in one step:
#
#   tools/sign-in.sh            # the phone or watch plugged in (asks which, if both)
#   tools/sign-in.sh phone      # or: watch
#
# A Firefox window opens at mhstoday.com: sign in with Google there. As soon as you're signed in, the
# window closes by itself and the app is signed in with that new session (its own, so signing out
# anywhere else doesn't sign it out). The session is never shown, and the window's temporary Firefox
# profile is deleted afterwards. Needs adb, firefox and sqlite3, and the phone or watch on adb.
set -euo pipefail

for tool in adb firefox sqlite3; do
  command -v "$tool" >/dev/null || { echo "Needs $tool. Install it and try again." >&2; exit 1; }
done

want="${1:-}"
case "$want" in ""|phone|watch) ;; *) echo "Usage: $0 [phone|watch]" >&2; exit 2 ;; esac

# ---- which device: the phone app or the watch app, on whatever is plugged in
serial=""; pkg=""
choices=()
while read -r s state; do
  [ "$state" = "device" ] || continue
  # (both apps are app.mhstoday.phone since phone 2.3 / watch 1.4; app.mhstoday.watch is the old watch app)
  kind=phone; adb -s "$s" shell getprop ro.build.characteristics 2>/dev/null | grep -q watch && kind=watch
  for p in app.mhstoday.phone app.mhstoday.watch; do
    if adb -s "$s" shell pm path "$p" 2>/dev/null | grep -q package:; then
      if [ -z "$want" ] || [ "$want" = "$kind" ]; then choices+=("$s $p $kind"); fi
      break
    fi
  done
done < <(adb devices | tail -n +2)

if [ "${#choices[@]}" -eq 0 ]; then
  echo "No ${want:-phone or watch} with MHS Today is connected to adb. Plug it in (and allow USB debugging), then try again." >&2
  exit 1
elif [ "${#choices[@]}" -gt 1 ]; then
  echo "More than one is connected:"
  for i in "${!choices[@]}"; do set -- ${choices[$i]}; echo "  $((i + 1))) the $3 ($1)"; done
  read -r -p "Which one? " n
  [[ "$n" =~ ^[0-9]+$ ]] && [ "$n" -ge 1 ] && [ "$n" -le "${#choices[@]}" ] || { echo "Cancelled." >&2; exit 1; }
  set -- ${choices[$((n - 1))]}
else
  set -- ${choices[0]}
fi
serial="$1"; pkg="$2"; kind="$3"

# ---- a fresh Firefox profile, just for this sign-in (no first-run pages)
profile="$(mktemp -d)"
copy="$(mktemp -d)"
ff=""
cleanup() {
  if [ -n "$ff" ] && kill -0 "$ff" 2>/dev/null; then kill "$ff" 2>/dev/null || true; wait "$ff" 2>/dev/null || true; fi
  rm -rf "$profile" "$copy"
}
trap cleanup EXIT
cat > "$profile/user.js" <<'EOF'
user_pref("browser.aboutwelcome.enabled", false);
user_pref("browser.startup.homepage_override.mstone", "ignore");
user_pref("browser.shell.checkDefaultBrowser", false);
user_pref("datareporting.policy.dataSubmissionEnabled", false);
user_pref("toolkit.telemetry.reportingpolicy.firstRun", false);
user_pref("browser.tabs.warnOnClose", false);
EOF

firefox --no-remote --new-instance --profile "$profile" "https://mhstoday.com/login.html" >/dev/null 2>&1 &
ff=$!
echo "Sign in with Google in the Firefox window that just opened."
echo "It closes by itself once you're signed in (or close it to cancel)."

# ---- wait for the site's session cookie to appear in that profile
token=""
for _ in $(seq 1 450); do
  sleep 2
  if [ -f "$profile/cookies.sqlite" ]; then
    rm -f "$copy"/c.sqlite*
    cp "$profile/cookies.sqlite" "$copy/c.sqlite" 2>/dev/null || true
    [ -f "$profile/cookies.sqlite-wal" ] && cp "$profile/cookies.sqlite-wal" "$copy/c.sqlite-wal" 2>/dev/null || true
    token="$(sqlite3 "$copy/c.sqlite" "SELECT value FROM moz_cookies WHERE host = 'mhstoday.com' AND name = '__Host-mhs_sid' ORDER BY lastAccessed DESC LIMIT 1;" 2>/dev/null || true)"
    [ -n "$token" ] && break
  fi
  kill -0 "$ff" 2>/dev/null || break # the window was closed
done
if [ -z "$token" ]; then
  echo "Not signed in (the window was closed, or it took too long). Run it again to try again." >&2
  exit 1
fi
kill "$ff" 2>/dev/null || true

# ---- hand the session to the app (a broadcast only adb can send), and say who it signed in
result="$(adb -s "$serial" shell am broadcast -a "$pkg.LINK" -p "$pkg" --es token "'$token'" | sed -n 's/.*data="\(.*\)".*/\1/p')"
token=""
echo "The $kind: ${result:-no answer (is MHS Today up to date on it?)}"
