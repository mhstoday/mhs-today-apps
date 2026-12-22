import Toybox.Lang;
import Toybox.Time;
import Toybox.Time.Gregorian;

// The schedule logic: a port of MHS Today's calendar.js and bellSchedule.js (see ../shared and ../apple/MhsCore, which
// are tested against 28,800 answers from the site's own JavaScript). Everything is worked out on the watch from the
// saved calendar, so it keeps working with no connection. Times are minutes since midnight (the watch's clock; it
// is assumed to be in the school's time zone, Central).
(:glance)
module Schedule {
    const LETTERS = ["A", "B", "C", "D"];
    const LUNCH_HOUR = 4;

    // rotation[letter][hour - 1] = block
    const ROTATION = {
        "A" => ["yellow", "red", "pink", "green", "purple", "silver"],
        "B" => ["blue", "red", "pink", "orange", "green", "silver"],
        "C" => ["yellow", "blue", "pink", "orange", "purple", "green"],
        "D" => ["yellow", "red", "blue", "orange", "purple", "silver"]
    };

    // a period: [label, startMin, endMin, hour (0 = none), advisory (true/false)]
    function p(label as String, s as String, e as String, hour as Number, adv as Boolean) as Array {
        return [label, toMin(s), toMin(e), hour, adv];
    }

    function toMin(hhmm as String) as Number {
        var c = hhmm.find(":");
        return hhmm.substring(0, c).toNumber() * 60 + hhmm.substring(c + 1, c + 3).toNumber();
    }

    function builtIn(key as String) as Array {
        if (key.equals("advisory")) {
            return [p("Hour 1", "07:30", "08:27", 1, false), p("Hour 2", "08:32", "09:29", 2, false), p("Hour 3", "09:34", "10:31", 3, false),
                    p("Advisory", "10:36", "11:06", 0, true), p("Hour 4", "11:11", "12:41", 4, false), p("Hour 5", "12:46", "13:43", 5, false),
                    p("Hour 6", "13:48", "14:45", 6, false)];
        }
        if (key.equals("early_release")) {
            return [p("Hour 1", "07:30", "08:13", 1, false), p("Hour 2", "08:18", "09:01", 2, false), p("Hour 3", "09:06", "09:49", 3, false),
                    p("Hour 4", "09:54", "11:09", 4, false), p("Hour 5", "11:14", "11:57", 5, false), p("Hour 6", "12:02", "12:45", 6, false)];
        }
        return [p("Hour 1", "07:30", "08:32", 1, false), p("Hour 2", "08:37", "09:39", 2, false), p("Hour 3", "09:44", "10:51", 3, false),
                p("Hour 4", "10:56", "12:31", 4, false), p("Hour 5", "12:36", "13:38", 5, false), p("Hour 6", "13:43", "14:45", 6, false)];
    }

    // the day's periods: the calendar's custom schedule when it has one under that key, else a built-in one
    function periods(cal as Dictionary, key as String) as Array {
        var custom = cal["customTypes"];
        if (custom instanceof Dictionary && custom[key] instanceof Dictionary) {
            var arr = custom[key]["periods"];
            if (arr instanceof Array && arr.size() > 0) {
                var out = [];
                for (var i = 0; i < arr.size(); i++) {
                    var q = arr[i];
                    if (!(q instanceof Dictionary) || q["start"] == null || q["end"] == null) { continue; }
                    var h = q["hour"];
                    out.add([q["label"] == null ? "" : q["label"], toMin(q["start"]), toMin(q["end"]),
                             (h instanceof Number) ? h : 0, "advisory".equals(h)]);
                }
                if (out.size() > 0) { return out; }
            }
        }
        return builtIn(key);
    }

    // days since 1970-01-01 of a calendar date (Howard Hinnant's algorithm)
    function epochDay(y as Number, m as Number, d as Number) as Number {
        var yy = (m <= 2) ? y - 1 : y;
        var era = (yy >= 0 ? yy : yy - 399) / 400;
        var yoe = yy - era * 400;
        var mp = (m + 9) % 12;
        var doy = (153 * mp + 2) / 5 + d - 1;
        var doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }

    function dateKey(y as Number, m as Number, d as Number) as String {
        return y.format("%04d") + "-" + m.format("%02d") + "-" + d.format("%02d");
    }

    // 1 = Monday ... 7 = Sunday
    function weekday(ed as Number) as Number {
        return (((ed + 3) % 7 + 7) % 7) + 1;
    }

    function ymdOf(ed as Number) as Array {
        var z = ed + 719468;
        var era = (z >= 0 ? z : z - 146096) / 146097;
        var doe = z - era * 146097;
        var yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        var doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        var mp = (5 * doy + 2) / 153;
        var d = doy - (153 * mp + 2) / 5 + 1;
        var m = (mp < 10) ? mp + 3 : mp - 9;
        return [yoe + era * 400 + ((m <= 2) ? 1 : 0), m, d];
    }

    function isSchoolDay(cal as Dictionary, ed as Number) as Boolean {
        if (weekday(ed) >= 6) { return false; }
        var ymd = ymdOf(ed);
        var ns = cal["noSchool"];
        return !(ns instanceof Dictionary && ns[dateKey(ymd[0], ymd[1], ymd[2])] != null);
    }

    function dateToEd(s as String) as Number {
        return epochDay(s.substring(0, 4).toNumber(), s.substring(5, 7).toNumber(), s.substring(8, 10).toNumber());
    }

    // the letter fixes, as [epochDay, letterIndex] pairs, oldest first
    function fixes(cal as Dictionary) as Array {
        var out = [];
        var f = cal["letterFixes"];
        if (f instanceof Array) {
            for (var i = 0; i < f.size(); i++) {
                var e = f[i];
                if (e instanceof Dictionary && e["date"] != null && e["letter"] != null) {
                    var li = LETTERS.indexOf(e["letter"]);
                    if (li >= 0) { out.add([dateToEd(e["date"]), li]); }
                }
            }
        }
        if (out.size() == 0 && cal["anchorDate"] != null) {
            var li2 = LETTERS.indexOf(cal["anchorLetter"] == null ? "A" : cal["anchorLetter"]);
            if (li2 >= 0) { out.add([dateToEd(cal["anchorDate"]), li2]); }
        }
        return out;
    }

    // the day letter ("A".."D") of a school day: count school days from the nearest earlier fix
    function letterFor(cal as Dictionary, ed as Number) as String? {
        var fx = fixes(cal);
        if (fx.size() == 0) { return null; }
        var fix = fx[0];
        for (var i = 0; i < fx.size(); i++) { if (fx[i][0] <= ed) { fix = fx[i]; } }
        var anchor = fix[0];
        var d = ed - anchor;
        if (d > 1500 || d < -1500) { return null; }
        var n = 0;
        if (ed >= anchor) { for (var t = anchor; t < ed; t++) { if (isSchoolDay(cal, t)) { n++; } } }
        else { for (var t2 = ed; t2 < anchor; t2++) { if (isSchoolDay(cal, t2)) { n--; } } }
        return LETTERS[(((fix[1] + n) % 4) + 4) % 4];
    }

    // which bell schedule a school day uses
    function scheduleType(cal as Dictionary, ed as Number) as String {
        var ymd = ymdOf(ed);
        var types = cal["types"];
        var k = dateKey(ymd[0], ymd[1], ymd[2]);
        if (types instanceof Dictionary && types[k] != null) { return types[k]; }
        var wt = cal["weekdayTypes"];
        if (wt instanceof Dictionary && wt[weekday(ed).toString()] != null) { return wt[weekday(ed).toString()]; }
        return "daily";
    }

    function blockFor(letter as String?, hour as Number) as String? {
        if (letter == null || hour < 1 || hour > 6) { return null; }
        return ROTATION[letter][hour - 1];
    }

    function formatTime(mins as Number, h24 as Boolean) as String {
        var h = mins / 60;
        var m = mins % 60;
        if (h24) { return h.format("%d") + ":" + m.format("%02d"); }
        return ((h % 12 == 0) ? 12 : h % 12).format("%d") + ":" + m.format("%02d") + (h < 12 ? " AM" : " PM");
    }

    // What now looks like: a Dictionary with
    //   :schoolDay, :letter, :title (class or "Passing"...), :left (seconds to the bell), :label, :next, :inClass
    // `classes` is /api/classes ({block => {name,...}}) or null (signed out: just "Hour 3").
    function state(cal as Dictionary, classes as Dictionary?, nowEd as Number, nowSec as Number, h24 as Boolean) as Dictionary {
        var out = {:schoolDay => false, :letter => null, :title => "No school", :left => null, :label => "", :next => "", :inClass => false};
        if (!isSchoolDay(cal, nowEd)) {
            out[:title] = (weekday(nowEd) >= 6) ? "Weekend" : "No school";
            back(cal, classes, nowEd, h24, out);
            return out;
        }
        var letter = letterFor(cal, nowEd);
        out[:schoolDay] = true;
        out[:letter] = letter;
        var ps = periods(cal, scheduleType(cal, nowEd));
        var nowMin = nowSec / 60.0;
        var cur = null;
        var next = null;
        for (var i = 0; i < ps.size(); i++) {
            if (nowMin >= ps[i][1] && nowMin < ps[i][2]) { cur = ps[i]; next = (i + 1 < ps.size()) ? ps[i + 1] : null; break; }
            if (nowMin < ps[i][1]) { next = ps[i]; break; }
        }
        if (cur != null) {
            out[:inClass] = true;
            out[:title] = name(cur, letter, classes);
            out[:left] = cur[2] * 60 - nowSec;
            out[:label] = "left";
        } else if (next != null) {
            var first = (nowMin < ps[0][1]);
            out[:title] = first ? "Before school" : "Passing period";
            out[:left] = next[1] * 60 - nowSec;
            out[:label] = first ? "until school starts" : "until the bell";
        } else {
            out[:title] = "School's out";
            back(cal, classes, nowEd, h24, out);
            return out;
        }
        if (next != null) { out[:next] = "Next: " + name(next, letter, classes) + " " + formatTime(next[1], h24); }
        else if (cur != null) { out[:next] = "Last block of the day"; }
        return out;
    }

    // When school is back, like the other apps: :next = "Back tomorrow · Day C", :first = "First: Chemistry 7:45 AM".
    function back(cal as Dictionary, classes as Dictionary?, nowEd as Number, h24 as Boolean, out as Dictionary) as Void {
        for (var d = 1; d <= 21; d++) {
            var ed = nowEd + d;
            if (isSchoolDay(cal, ed)) {
                var l = letterFor(cal, ed);
                out[:next] = ((d == 1) ? "Back tomorrow" : "Back in " + d.format("%d") + " days") + ((l != null) ? " · Day " + l : "");
                var ps = periods(cal, scheduleType(cal, ed));
                if (ps.size() > 0) { out[:first] = "First: " + name(ps[0], l, classes) + " " + formatTime(ps[0][1], h24); }
                return;
            }
        }
    }

    // your class's name for a period ("Chemistry"), else its label ("Hour 3")
    function name(per as Array, letter as String?, classes as Dictionary?) as String {
        var key = per[4] ? "advisory" : blockFor(letter, per[3]);
        if (classes != null && key != null && classes[key] instanceof Dictionary && classes[key]["name"] != null) {
            return classes[key]["name"];
        }
        return per[0];
    }

    function countdown(sec as Number) as String {
        var s = (sec < 0) ? 0 : sec;
        var h = s / 3600;
        var m = (s % 3600) / 60;
        var ss = s % 60;
        return (h > 0) ? (h.format("%d") + ":" + m.format("%02d") + ":" + ss.format("%02d")) : (m.format("%d") + ":" + ss.format("%02d"));
    }
}
