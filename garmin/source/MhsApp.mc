import Toybox.Application;
import Toybox.Application.Properties;
import Toybox.Application.Storage;
import Toybox.Communications;
import Toybox.Graphics;
import Toybox.Lang;
import Toybox.System;
import Toybox.Time;
import Toybox.Time.Gregorian;
import Toybox.WatchUi;

// MHS Today for Garmin: a widget with a glance (shown in the glance loop) and a detail view. The school calendar
// (public) and your classes (with the session from the app's settings) are fetched through the phone and saved on
// the watch, so everything keeps working with no connection.
class MhsApp extends Application.AppBase {
    function initialize() { AppBase.initialize(); }

    function getInitialView() as [Views] or [Views, InputDelegates] { return [new MhsView(), new WatchUi.BehaviorDelegate()]; }

    function getGlanceView() as [GlanceView] or [GlanceView, GlanceViewDelegate] or Null { return [new MhsGlance()]; }

    function onStart(state as Dictionary?) as Void { refresh(); }

    function onSettingsChanged() as Void { Storage.deleteValue("classes"); refresh(); WatchUi.requestUpdate(); }

    // ask for fresh data when the saved copy is older than 6 hours
    function refresh() as Void {
        var at = Storage.getValue("calAt");
        var now = Time.now().value();
        if (at == null || now - at > 6 * 3600 || Storage.getValue("cal") == null) {
            Communications.makeWebRequest("https://mhstoday.com/api/calendar", null,
                {:method => Communications.HTTP_REQUEST_METHOD_GET, :headers => {"Accept" => "application/json", "X-Requested-With" => "mhs"},
                 :responseType => Communications.HTTP_RESPONSE_CONTENT_TYPE_JSON}, method(:onCalendar));
        }
        var session = Properties.getValue("session");
        if (session != null && !session.equals("") && Storage.getValue("classes") == null) {
            Communications.makeWebRequest("https://mhstoday.com/api/classes", null,
                {:method => Communications.HTTP_REQUEST_METHOD_GET,
                 :headers => {"Accept" => "application/json", "X-Requested-With" => "mhs", "Cookie" => "__Host-mhs_sid=" + session},
                 :responseType => Communications.HTTP_RESPONSE_CONTENT_TYPE_JSON}, method(:onClasses));
        }
    }

    function onCalendar(code as Number, data as Dictionary or String or Null) as Void {
        if (code == 200 && data instanceof Dictionary && data["calendar"] instanceof Dictionary) {
            Storage.setValue("cal", data["calendar"]);
            Storage.setValue("calAt", Time.now().value());
            WatchUi.requestUpdate();
        }
    }

    function onClasses(code as Number, data as Dictionary or String or Null) as Void {
        if (code == 200 && data instanceof Dictionary) {
            Storage.setValue("classes", data);
            WatchUi.requestUpdate();
        }
    }
}

// The current Simple-mode state from the saved copy, or null before the first sync.
// (:glance) because the glance uses it too: without it the glance crashed ("Illegal Access") on the watch.
(:glance)
function mhsState() as Dictionary? {
    var cal = Storage.getValue("cal");
    if (!(cal instanceof Dictionary)) { return null; }
    var classes = Storage.getValue("classes");
    var t = System.getClockTime();
    var now = Gregorian.info(Time.now(), Time.FORMAT_SHORT);
    var h24 = Properties.getValue("h24") == true;
    return Schedule.state(cal, (classes instanceof Dictionary) ? classes : null, Schedule.epochDay(now.year, now.month, now.day),
                          t.hour * 3600 + t.min * 60 + t.sec, h24);
}

// The detail view: the block you're in, a live countdown and what's next.
class MhsView extends WatchUi.View {
    function initialize() { View.initialize(); }

    function onShow() as Void { WatchUi.requestUpdate(); }

    function onUpdate(dc as Graphics.Dc) as Void {
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_BLACK);
        dc.clear();
        var w = dc.getWidth();
        var h = dc.getHeight();
        var st = mhsState();
        if (st == null) {
            dc.drawText(w / 2, h / 2, Graphics.FONT_SMALL, "Getting the school\ncalendar from your phone…", Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
            return;
        }
        if (st[:letter] != null) {
            dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w / 2, h * 0.14, Graphics.FONT_XTINY, "Day " + st[:letter], Graphics.TEXT_JUSTIFY_CENTER);
        }
        dc.setColor(Graphics.COLOR_YELLOW, Graphics.COLOR_TRANSPARENT);
        dc.drawText(w / 2, h * 0.26, Graphics.FONT_SMALL, st[:title], Graphics.TEXT_JUSTIFY_CENTER);
        if (st[:left] != null) {
            dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w / 2, h * 0.42, Graphics.FONT_NUMBER_HOT, Schedule.countdown(st[:left]), Graphics.TEXT_JUSTIFY_CENTER);
            dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w / 2, h * 0.70, Graphics.FONT_XTINY, st[:label], Graphics.TEXT_JUSTIFY_CENTER);
        }
        if (st[:left] == null && st[:first] != null) {
            // no more school today: when it's back, and your first class then
            dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w / 2, h * 0.46, Graphics.FONT_TINY, st[:next], Graphics.TEXT_JUSTIFY_CENTER);
            dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w / 2, h * 0.62, Graphics.FONT_XTINY, st[:first], Graphics.TEXT_JUSTIFY_CENTER);
            return;
        }
        dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
        dc.drawText(w / 2, h * 0.80, Graphics.FONT_XTINY, st[:next], Graphics.TEXT_JUSTIFY_CENTER);
    }
}

// The glance (the widget's small card in the glance loop): it names the block you are in and counts down to the bell,
// or says what the day is (weekend, day off) and what comes next.
(:glance)
class MhsGlance extends WatchUi.GlanceView {
    function initialize() { GlanceView.initialize(); }

    function onUpdate(dc as Graphics.Dc) as Void {
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        var st = mhsState();
        var line1 = "MHS Today";
        var line2 = "";
        if (st != null) {
            if (st[:left] != null) {
                line1 = st[:title];
                line2 = Schedule.countdown(st[:left]) + " " + st[:label];
            } else {
                line1 = st[:title];
                line2 = (st[:next] != null && !st[:next].equals("")) ? st[:next] : ((st[:letter] != null) ? "Day " + st[:letter] : "MHS Today");
            }
        } else {
            line2 = "Tap to load the calendar";
        }
        dc.drawText(0, dc.getHeight() * 0.25, Graphics.FONT_GLANCE, line1, Graphics.TEXT_JUSTIFY_LEFT | Graphics.TEXT_JUSTIFY_VCENTER);
        dc.drawText(0, dc.getHeight() * 0.7, Graphics.FONT_GLANCE, line2, Graphics.TEXT_JUSTIFY_LEFT | Graphics.TEXT_JUSTIFY_VCENTER);
    }
}
