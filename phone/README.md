# MHS Today for Android phones

[MHS Today](https://mhstoday.com) as a real Android app (Android 8 and newer). The site's pages are built into the
app, not a web page in a frame:

- **Today**: the day letter and schedule with your classes, rooms, friends in each class, lesson plans and what's
  due; what's happening right now; the next two weeks; countdowns; due soon (check things off); the lunch menu;
  the school calendars; upcoming events; where your friends are now. Previous / Next school day.
- **Assignments**: your to-do list, the tests and assignments classmates add for your classes (add, edit, add
  to your list, report), study sessions, and your Google Tasks once connected on the site.
- **Events**: everything you can see, by kind, with sign-ups; add an event (for everyone, a group you lead, or
  friends you invite), edit or delete your own.
- **Calendar**: the month with day letters and everything on it, filters, and each day's list.
- **Lunch**: the day's menu, your lunch time and which friends share it.
- **Profile**: name, avatar, pronouns, grade, bio, interests; privacy; calendar links; school calendars; delete
  your account. **My classes**: every block, teacher, room and lunch, the rotation, and "Fill in from Infinite
  Campus".
- **Friends**: where each friend is right now and their lunch, requests, what each friend can see, your friend
  code (copy, share an invite, new code), add by code or by name, people you may know.
- **Groups**: clubs, sports and student groups: search, join or ask to join, start a group; each group's board
  (posts, replies, announcements), polls, events and members; leaders accept requests, edit the group, invite
  a staff advisor.
- **Links**: the tools and important school links; suggest a tool. **Feedback**: send a bug, idea or question and
  read the answers.
- **Simple mode**: the date and day letter, a big clock, the block you're in, a second-by-second countdown and
  what's next, with the day's bell schedule.

- **Admin** (for admins): what's waiting (new teachers, groups, tool ideas), visitors, reports and profile photos to
  review, people (verify, lock, make admin, edit, remove), announcements and countdowns, blocked words, links and
  tools, and the feedback inbox.

The tabs at the bottom are Today, Assignments, Events and Calendar; **More** opens a menu with everything else.

Still on mhstoday.com: lesson plans (teachers), and the Admin page's calendar set-up, audit log and backups. Not possible without a change on the site: its notifications (browser push only) and connecting Google Tasks (Google's sign-in for it needs a browser).

- **Home-screen widget** (long-press the home screen → Widgets → MHS Today): a live clock, the block you're in,
  a live countdown and what's next. Resize it to show more or less. Long-press it → the pencil / Widget settings
  for its options: "Same as the app" (the default) follows the app's Options, or turn it off to give the widget
  its own. It redraws itself at each bell, with no internet needed.
- **Your classes**: signed in, it shows your own classes and lunch, as the site does. Signed out, the school's
  bell schedule.
- **Offline**: the school calendar and your classes are saved on the phone, so Simple mode and the widget work
  with no connection, and every page keeps the copy it last loaded (it says "Offline · showing the copy saved…").
  It refreshes when opened, on pull-down, and every 6 hours in the background.
- **Options**: what's next, today's schedule, date, seconds, 24-hour clock, minutes-only, keep the screen on,
  color and background (black, the site's dark blue, light).

## Install

The latest APK is on the `apk` branch:

```sh
gh api -H "Accept: application/vnd.github.raw" "repos/mhstoday/mhs-today-apps/contents/mhs-today-phone.apk?ref=apk" > mhs-today-phone.apk
adb install -r mhs-today-phone.apk
```

(or copy the APK to the phone and open it, allowing installs from that app.)

## Sign in

MHS Today signs in with Google only, which can't happen inside an app, so the phone borrows a session from a
browser:

1. In a private/incognito window on a computer, sign in at mhstoday.com.
2. DevTools (F12) → Application (Chrome) or Storage (Firefox) → Cookies → `https://mhstoday.com` → copy the
   value of `__Host-mhs_sid`.
3. Close the window (don't press Sign out; that would end the phone's session too).
4. Either paste it in the app (Sign in → Paste and sign in), or with the phone on adb run
   `phone/tools/link-phone.sh` and paste it there.

Use a fresh sign-in for each device: signing out on one device ends that session everywhere it's used.

## Build

From the repo root (needs JDK 21 and the Android SDK, platform 37.2):

```sh
./gradlew :phone:assembleRelease    # phone/build/outputs/apk/release/phone-release.apk
```
