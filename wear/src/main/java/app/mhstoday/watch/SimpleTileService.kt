package app.mhstoday.watch

import android.content.Context
import android.util.Log
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInt32
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.mhstoday.shared.DayTimeline
import app.mhstoday.common.Options
import app.mhstoday.common.Repo
import app.mhstoday.common.Snapshot
import app.mhstoday.shared.Bell
import app.mhstoday.shared.SimpleMode
import app.mhstoday.shared.SimpleState
import com.google.common.util.concurrent.ListenableFuture
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Simple mode as a tile (swipe from the watch face), following the app's Options: the date and day
 * letter, a live clock (seconds, 24-hour), the block you're in, a live countdown (or minutes left),
 * what's next, the color and the background. The clock and countdown tick on the watch by themselves;
 * the rest changes at each bell from a timeline worked out ahead from the saved calendar, so the tile
 * keeps going offline. Tap it to open the full Simple mode.
 */
class SimpleTileService : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val repo = Repo.get(this@SimpleTileService)
            // nothing saved yet: get the (public) calendar here instead of asking for the app to be opened
            if (repo.state.value.timeline(repo.state.value.widgetOptions) == null)
                try { kotlinx.coroutines.withTimeoutOrNull(8_000) { repo.sync() } } catch (_: Exception) {}
            val snap = repo.state.value
            try {
                buildTile(snap, supportsLiveText(requestParams))
            } catch (e: Exception) {
                // never a blank tile: say what's wrong, and tapping opens the app
                Log.w(TAG, "Couldn't build the tile", e)
                messageTile(snap.widgetOptions, "Tap to open MHS Today")
            }
        }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture { ResourceBuilders.Resources.Builder().setVersion(RESOURCES).build() }

    /**
     * Can the watch draw text that changes by itself (the live clock and countdown)? That needs tile
     * renderer 1.300 or newer; an older one would draw nothing at all, so it gets fixed text instead.
     */
    private fun supportsLiveText(request: RequestBuilders.TileRequest): Boolean = try {
        val v = request.deviceConfiguration.rendererSchemaVersion
        v.major == 0 || v.major > 1 || v.minor >= 300 // 0.0: not reported, assume a current watch
    } catch (_: Exception) { true }

    private fun buildTile(snap: Snapshot, live: Boolean): TileBuilders.Tile {
        val o = snap.widgetOptions
        val day = snap.timeline(o) ?: return messageTile(o, "Getting the school calendar…")
        val timeline = TimelineBuilders.Timeline.Builder()
        for (e in day.entries) timeline.addTimelineEntry(entry(e.startMs, e.endMs, stateLayout(e, day.mode, o, day.zone, live)))
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES)
            // ask again after midnight (the timeline already covers the next days, if the watch doesn't)
            .setFreshnessIntervalMillis((day.midnightMs - System.currentTimeMillis()).coerceAtLeast(60_000L) + 30_000L)
            .setTileTimeline(timeline.build())
            .build()
    }

    private fun messageTile(o: Options, message: String): TileBuilders.Tile =
        TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES)
            .setFreshnessIntervalMillis(30 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.Builder().addTimelineEntry(entry(null, null, frame(o, listOf(
                text("MHS Today", 16f, accentArgb(o.accent), bold = true),
                text(message, 12f, WHITE_DIM, maxLines = 2),
            )))).build())
            .build()

    private fun entry(start: Long?, end: Long?, root: LayoutElementBuilders.LayoutElement): TimelineBuilders.TimelineEntry {
        val b = TimelineBuilders.TimelineEntry.Builder().setLayout(LayoutElementBuilders.Layout.Builder().setRoot(root).build())
        if (start != null || end != null) {
            val v = TimelineBuilders.TimeInterval.Builder()
            if (start != null) v.setStartMillis(start)
            if (end != null) v.setEndMillis(end)
            b.setValidity(v.build())
        }
        return b.build()
    }

    // Sized for a round screen: every line ends in "…" instead of running past the edge, and the long
    // texts have short forms ("Next: Spanish 2 · 10:56 AM").
    private fun stateLayout(e: DayTimeline.Entry, mode: SimpleMode, o: Options, zone: ZoneId, live: Boolean): LayoutElementBuilders.LayoutElement {
        val st = e.state
        val accent = accentArgb(o.accent)
        val lines = mutableListOf<LayoutElementBuilders.LayoutElement>()
        if (o.date) lines += text(st.now.date.format(DATE) + (st.day.dayLetter?.let { " · Day $it" } ?: ""), 11f, WHITE_DIM)
        if (live) lines += clock(o, zone)
        lines += text(st.title, if (st.title.length > 24) 13f else 15f, accent, bold = true, maxLines = 2)
        val until = e.untilMs
        if (st.left != null && until != null) {
            lines += if (live) countdown(st, until, o, mode) else text(untilText(st, mode), 14f, WHITE, bold = true)
        }
        // no more school today: when it's back and your first class then
        val back = mode.backLines(st)
        if (back != null) {
            lines += text(back.first, 12f, WHITE, bold = true)
            back.second?.let { lines += text(it, 11f, WHITE_DIM) }
        } else {
            val next = st.nextShort
            if (next != null && (o.next || !st.day.schoolDay)) lines += text(next, 11f, WHITE_DIM)
        }
        lines += optionsButton(accent)
        return frame(o, lines)
    }

    /** "until 10:51 AM", "Bell at 10:56 AM": for watches that can't draw a live countdown. */
    private fun untilText(st: SimpleState, mode: SimpleMode): String {
        val at = mode.fmtTime(Bell.fromMinutes(st.now.minutes + (st.left ?: 0.0)))
        return when (st.leftLabel) { "until the bell" -> "Bell at $at"; "until school starts" -> "School starts at $at"; else -> "until $at" }
    }

    /** The clock, ticking on the watch: "10:05 AM", "10:05:27 AM" or "14:30". */
    private fun clock(o: Options, zone: ZoneId): LayoutElementBuilders.LayoutElement {
        val now = DynamicInstant.platformTimeWithSecondsPrecision()
        val h = now.getHour(zone)
        val two = DynamicInt32.IntFormatter.Builder().setMinIntegerDigits(2).build()
        val hour = if (o.h24) h else DynamicInt32.onCondition(h.rem(12).eq(0)).use(12).elseUse(h.rem(12))
        var dyn = hour.format().concat(DynamicString.constant(":")).concat(now.getMinute(zone).format(two))
        if (o.seconds) dyn = dyn.concat(DynamicString.constant(":")).concat(now.getSecond(zone).format(two))
        if (!o.h24) dyn = dyn.concat(DynamicString.onCondition(h.lt(12)).use(" AM").elseUse(" PM"))
        // Until the watch fills in the live time it shows this, never a time that could be wrong
        // (a fixed time from when the tile was made would look like the clock is off).
        val fallback = "--:--" + (if (o.seconds) ":--" else "")
        val widest = (if (o.h24) "00:00" else "12:00") + (if (o.seconds) ":00" else "") + (if (o.h24) "" else " AM")
        return dynamicText(fallback, dyn, widest, if (o.seconds) 24f else 28f, WHITE, bold = true)
    }

    /** The time left, counting down on the watch: "50:27 left", or "51 min left" with minutes only. */
    private fun countdown(st: SimpleState, untilMs: Long, o: Options, mode: SimpleMode): LayoutElementBuilders.LayoutElement {
        val left = DynamicInstant.platformTimeWithSecondsPrecision().durationUntil(DynamicInstant.withSecondsPrecision(Instant.ofEpochMilli(untilMs)))
        val label = " ${st.leftLabel}"
        val two = DynamicInt32.IntFormatter.Builder().setMinIntegerDigits(2).build()
        val dyn: DynamicString
        val fallback: String
        val widest: String
        if (o.minutes) {
            // "1 min" until the bell, never "0 min" (as simple.js does)
            val n = left.toIntSeconds().plus(59).div(60)
            val mins = DynamicInt32.onCondition(n.lt(1)).use(1).elseUse(n)
            dyn = DynamicString.onCondition(mins.gte(60))
                .use(mins.div(60).format().concat(DynamicString.constant(" h ")).concat(mins.rem(60).format()).concat(DynamicString.constant(" min")))
                .elseUse(mins.format().concat(DynamicString.constant(" min")))
                .concat(DynamicString.constant(label))
            fallback = untilText(st, mode) // always right, unlike a frozen countdown
            widest = "10 h 59 min$label"
        } else {
            val ms = left.getMinutesPart().format(two).concat(DynamicString.constant(":")).concat(left.getSecondsPart().format(two))
            dyn = DynamicString.onCondition(left.getHoursPart().gt(0))
                .use(left.getHoursPart().format().concat(DynamicString.constant(":")).concat(ms))
                .elseUse(left.getMinutesPart().format().concat(DynamicString.constant(":")).concat(left.getSecondsPart().format(two)))
                .concat(DynamicString.constant(label))
            fallback = untilText(st, mode)
            widest = "0:00:00$label"
        }
        return dynamicText(fallback, dyn, widest, 17f, WHITE, bold = true)
    }

    /** Tiles have no edit button on Wear OS, so the tile carries its own: it opens the app's Options. */
    private fun optionsButton(accent: Int): LayoutElementBuilders.LayoutElement =
        LayoutElementBuilders.Box.Builder()
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setClickable(launch("options", MainActivity.SCREEN_TILE_OPTIONS))
                .setPadding(ModifiersBuilders.Padding.Builder().setStart(dp(10f)).setEnd(dp(10f)).setTop(dp(3f)).setBottom(dp(3f)).build())
                .setBorder(ModifiersBuilders.Border.Builder().setWidth(dp(1f)).setColor(argb(accent and 0x00FFFFFF or 0x99000000.toInt())).build())
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(0x00000000))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(12f)).build()).build())
                .build())
            .addContent(text("Options", 11f, accent, bold = true))
            .build()

    private fun launch(id: String, screen: String?): ModifiersBuilders.Clickable {
        val activity = ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(MainActivity::class.java.name)
        if (screen != null) activity.addKeyToExtraMapping(MainActivity.EXTRA_SCREEN, ActionBuilders.AndroidStringExtra.Builder().setValue(screen).build())
        return ModifiersBuilders.Clickable.Builder()
            .setId(id)
            .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity.build()).build())
            .build()
    }

    private fun frame(o: Options, lines: List<LayoutElementBuilders.LayoutElement>): LayoutElementBuilders.LayoutElement {
        val col = LayoutElementBuilders.Column.Builder().setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        lines.forEachIndexed { i, l ->
            if (i > 0) col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(2f)).build())
            col.addContent(l)
        }
        val open = launch("open", null)
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand()).setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setClickable(open)
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(if (o.theme == "dark") DARK_BLUE else BLACK)).build())
                .setPadding(ModifiersBuilders.Padding.Builder().setStart(dp(14f)).setEnd(dp(14f)).setTop(dp(12f)).setBottom(dp(12f)).build())
                .build())
            .addContent(col.build())
            .build()
    }

    private fun style(size: Float, color: Int, bold: Boolean) = LayoutElementBuilders.FontStyle.Builder()
        .setSize(sp(size))
        .setColor(argb(color))
        .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
        .build()

    private fun text(text: String, size: Float, color: Int, bold: Boolean = false, maxLines: Int = 1): LayoutElementBuilders.LayoutElement =
        LayoutElementBuilders.Text.Builder()
            .setText(text)
            .setMaxLines(maxLines)
            .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
            .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
            .setFontStyle(style(size, color, bold))
            .build()

    private fun dynamicText(fallback: String, dyn: DynamicString, widest: String, size: Float, color: Int, bold: Boolean): LayoutElementBuilders.LayoutElement =
        LayoutElementBuilders.Text.Builder()
            .setText(TypeBuilders.StringProp.Builder(fallback).setDynamicValue(dyn).build())
            .setLayoutConstraintsForDynamicText(TypeBuilders.StringLayoutConstraint.Builder(widest).build())
            .setMaxLines(1)
            .setFontStyle(style(size, color, bold))
            .build()

    companion object {
        private const val RESOURCES = "1"
        private const val TAG = "MhsTile"
        private val DATE = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val WHITE_DIM = 0xBFFFFFFF.toInt()
        private const val BLACK = 0xFF000000.toInt()
        private const val DARK_BLUE = 0xFF0B1636.toInt()

        /** The site's Simple mode colors (style.css, sm-accent-*). */
        private fun accentArgb(accent: String): Int = when (accent) {
            "blue" -> 0xFF7CB7FF; "green" -> 0xFF6EE7A0; "pink" -> 0xFFFF8FC7; "plain" -> 0xFFFFFFFF
            else -> 0xFFFFD84D
        }.toInt()

        /** Rebuild the tile and the complication (new data, new options, signed in or out). */
        fun refresh(context: Context) {
            try { getUpdater(context).requestUpdate(SimpleTileService::class.java) } catch (_: Exception) { }
            SimpleComplicationService.refresh(context)
        }
    }
}
