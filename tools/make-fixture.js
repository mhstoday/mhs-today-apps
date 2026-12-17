// Writes the answers MHS Today's own JavaScript gives (calendar.js, bellSchedule.js and the state()
// of pages/simple.js) for many dates and times, so SchoolLogicTest can check the watch's Kotlin port
// against them. Run: node tools/make-fixture.js <mhs-today checkout> <calendar.json> <out.json>
'use strict';
const path = require('node:path');
const fs = require('node:fs');
const [repo, calFile, outFile] = process.argv.slice(2);
const MHSCalendar = require(path.resolve(repo, 'public/js/calendar.js'));
const MHSBell = require(path.resolve(repo, 'public/js/bellSchedule.js'));
const data = JSON.parse(fs.readFileSync(calFile, 'utf8'));
MHSBell.useCustom(data.calendar.customTypes);
const { SCHEDULES, getCurrentPeriod, formatTime, lunchFor, lunchTimes, atLunch } = MHSBell;

// copied from simple.js (fmtTime with a 12-hour clock; S.classes -> classes)
function stateAt(calendar, classes, date, minutes) {
  const fmtTime = formatTime;
  const day = MHSCalendar.dayInfo(calendar, date);
  const noSchoolText = (d) => (d.reason === 'weekend' ? 'Weekend' : 'No school') + (d.label ? ` – ${d.label}` : '');
  function periodName(p) {
    const c = MHSBell.classFor(classes, day.dayLetter, p);
    if (MHSBell.outOfSchool(c)) return `${p.label} – out of school`;
    return c && !(p.hour === 'advisory' && c.name === 'Advisory') ? `${p.label} – ${c.name}` : p.label;
  }
  const out = { date, dayLetter: day.dayLetter, scheduleType: day.scheduleType, schoolDay: day.schoolDay, title: '', left: null, leftLabel: 'left', next: null, rows: [] };
  if (!day.schoolDay) { out.title = noSchoolText(day); return out; }
  const cur = getCurrentPeriod(day.scheduleType, minutes);
  const lunch = cur.status === 'in-class' && MHSBell.isLunchPeriod(day.scheduleType, cur.period) ? lunchFor(classes, day.dayLetter) : null;
  const eating = lunch && atLunch(day.scheduleType, lunch, minutes);
  if (eating) Object.assign(out, { title: `${lunch} Lunch`, left: eating.minutesLeft });
  else if (cur.status === 'in-class') Object.assign(out, { title: periodName(cur.period), left: cur.minutesLeft });
  else if (cur.status === 'passing') Object.assign(out, { title: 'Passing period', left: cur.minutesUntil, leftLabel: 'until the bell' });
  else if (cur.status === 'before-school') Object.assign(out, { title: 'Before school', left: cur.minutesUntil, leftLabel: 'until school starts' });
  else out.title = "School's out";
  const next = cur.next || null;
  if (eating && eating.minutesLeft < cur.minutesLeft) out.next = `Then: back to ${periodName(cur.period)} until ${fmtTime(cur.period.end)}`;
  else if (next) out.next = `Next: ${periodName(next)} at ${fmtTime(next.start)}`;
  else if (cur.status === 'in-class') out.next = 'Last block of the day';
  // the schedule rows (paintSchedule): names in order
  const mine = lunchFor(classes, day.dayLetter);
  for (const p of (SCHEDULES[day.scheduleType] || SCHEDULES.daily).periods) {
    out.rows.push(periodName(p));
    if (MHSBell.isLunchPeriod(day.scheduleType, p)) {
      for (const l of mine ? [mine] : MHSBell.LUNCH_NAMES) if (lunchTimes(day.scheduleType, l)) out.rows.push(mine ? `${l} Lunch` : `${l} Lunch · if it's yours`);
    }
  }
  return out;
}

const classSets = {
  signedOut: {},
  student: {
    yellow: { name: 'English 10', teacher: 'Lee' }, red: { name: 'Chemistry', teacher: 'Smith' }, pink: { name: 'Algebra II' },
    green: { name: 'US History', lunch: 'B' }, orange: { name: 'Spanish 2', lunch: 'A' }, purple: { name: 'Early Release' },
    silver: { name: 'Gym' }, blue: { name: 'Art 1' }, advisory: { name: 'Advisory' }
  },
  lunchC: { green: { name: 'Band', lunch: 'C' }, orange: { name: 'Choir', lunch: 'C' }, advisory: { name: 'Room 214' } }
};
const minutes = [0, 420, 449.5, 450, 451.25, 500, 512, 557, 590, 600, 640, 657, 662.25, 667, 680, 690, 700, 705, 712, 720, 730, 740, 745, 755, 760, 800, 840, 880, 884.983, 885, 900, 1200];
const cases = [];
let d = '2026-08-20';
while (d <= '2027-06-15') {
  for (const [set, classes] of Object.entries(classSets)) {
    for (const m of minutes) {
      const c = { set, minutes: m, ...stateAt(data.calendar, classes, d, m) };
      if (m !== 0) delete c.rows; // the rows don't depend on the time: once a day is enough
      cases.push(c);
    }
  }
  d = MHSCalendar.addDays(d, 1);
}
fs.writeFileSync(outFile, JSON.stringify({ tz: data.tz, calendar: data.calendar, classSets, cases }));
console.log(`${cases.length} cases`);
