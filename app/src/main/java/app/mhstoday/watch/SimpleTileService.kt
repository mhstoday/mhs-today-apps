package app.mhstoday.watch

import android.content.Context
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
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.mhstoday.watch.data.Repo
import app.mhstoday.watch.data.Snapshot
import app.mhstoday.watch.logic.Bell
import app.mhstoday.watch.logic.SchoolNow
import app.mhstoday.watch.logic.SimpleMode
import app.mhstoday.watch.logic.SimpleState
import com.google.common.util.concurrent.ListenableFuture
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A tile (swipe from the watch face) with Simple mode at a glance: the block you're in, when it ends
 * and what's next. Tiles can't tick every second, so the tile carries a timeline: one entry for each
 * bell of the day, worked out ahead from the saved calendar, and the watch swaps them at the right
 * time with no connection. Tap it to open the full Simple mode.
 */
class SimpleTileService : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture { buildTile(Repo.get(this@SimpleTileService).state.value) }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture { ResourceBuilders.Resources.Builder().setVersion(RESOURCES).build() }

    private fun buildTile(snap: Snapshot): TileBuilders.Tile {
        val calendar = snap.calendar
        val timeline = TimelineBuilders.Timeline.Builder()
        var freshness = 60 * 60_000L
        if (calendar == null) {
            timeline.addTimelineEntry(entry(null, null, layout(listOf(line("MHS Today", 16f, ACCENT_GOLD, bold = true), line("Open the app once to get the calendar", 12f, WHITE_DIM))), snap))
        } else {
            val mode = SimpleMode(calendar, snap.classes, snap.options.h24)
            val zone = try { ZoneId.of(calendar.tz) } catch (_: Exception) { ZoneId.of("America/Chicago") }
            val now = SimpleMode.schoolNow(calendar.tz, snap.offsetMs)
            // every bell from now to midnight, school time
            val marks = sortedSetOf(Math.floor(now.minutes))
            val day = calendar.dayInfo(now.date)
            if (day.schoolDay) {
                for (r in mode.schedule(day, now, null)) {
                    marks += Bell.toMinutes(r.start).toDouble(); marks += Bell.toMinutes(r.end).toDouble()
                }
            }
            val times = marks.filter { it >= Math.floor(now.minutes) && it < 24 * 60 }.toList()
            val toMs = { m: Double -> epochMs(now.date, m, zone) - snap.offsetMs }
            for ((i, m) in times.withIndex()) {
                val st = mode.state(SchoolNow(now.date, m))
                val end = times.getOrNull(i + 1)
                timeline.addTimelineEntry(entry(if (i == 0) null else toMs(m), end?.let(toMs), stateLayout(st, mode, snap), snap))
            }
            // ask again just after midnight for the next day
            freshness = (toMs(24 * 60.0) - System.currentTimeMillis()).coerceAtLeast(60_000L) + 30_000L
        }
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES)
            .setFreshnessIntervalMillis(freshness)
            .setTileTimeline(timeline.build())
            .build()
    }

    private fun epochMs(date: LocalDate, minutes: Double, zone: ZoneId): Long =
        date.atStartOfDay(zone).plusSeconds(Math.round(minutes * 60)).toInstant().toEpochMilli()

    private fun entry(start: Long?, end: Long?, root: LayoutElementBuilders.LayoutElement, snap: Snapshot): TimelineBuilders.TimelineEntry {
        val b = TimelineBuilders.TimelineEntry.Builder().setLayout(LayoutElementBuilders.Layout.Builder().setRoot(root).build())
        if (start != null || end != null) {
            val v = TimelineBuilders.TimeInterval.Builder()
            if (start != null) v.setStartMillis(start)
            if (end != null) v.setEndMillis(end)
            b.setValidity(v.build())
        }
        return b.build()
    }

    private fun stateLayout(st: SimpleState, mode: SimpleMode, snap: Snapshot): LayoutElementBuilders.LayoutElement {
        val accent = accentArgb(snap.options.accent)
        val lines = mutableListOf<LayoutElementBuilders.LayoutElement>()
        lines += line(st.now.date.format(DATE) + (st.day.dayLetter?.let { " · Day $it" } ?: ""), 12f, WHITE_DIM)
        lines += line(st.title, 17f, accent, bold = true, maxLines = 3)
        if (st.left != null) {
            val endsAt = Bell.fromMinutes(st.now.minutes + st.left)
            val at = mode.fmtTime(endsAt)
            lines += line(when (st.leftLabel) { "until the bell" -> "Bell at $at"; "until school starts" -> "School starts at $at"; else -> "until $at" }, 14f, WHITE)
        }
        if (st.next != null && (snap.options.next || !st.day.schoolDay)) lines += line(st.next, 12f, WHITE_DIM, maxLines = 2)
        return layout(lines)
    }

    private fun layout(lines: List<LayoutElementBuilders.LayoutElement>): LayoutElementBuilders.LayoutElement {
        val col = LayoutElementBuilders.Column.Builder().setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        lines.forEachIndexed { i, l ->
            if (i > 0) col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())
            col.addContent(l)
        }
        val open = ModifiersBuilders.Clickable.Builder()
            .setId("open")
            .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(MainActivity::class.java.name).build(),
            ).build())
            .build()
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand()).setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(open)
                .setPadding(ModifiersBuilders.Padding.Builder().setAll(dp(18f)).build()).build())
            .addContent(col.build())
            .build()
    }

    private fun line(text: String, size: Float, color: Int, bold: Boolean = false, maxLines: Int = 1): LayoutElementBuilders.LayoutElement =
        LayoutElementBuilders.Text.Builder()
            .setText(text)
            .setMaxLines(maxLines)
            .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder()
                    .setSize(sp(size))
                    .setColor(argb(color))
                    .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                    .build(),
            )
            .build()

    companion object {
        private const val RESOURCES = "1"
        private val DATE = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val WHITE_DIM = 0xBFFFFFFF.toInt()
        private const val ACCENT_GOLD = 0xFFFFD84D.toInt()

        private fun accentArgb(accent: String): Int = when (accent) {
            "blue" -> 0xFF7CB7FF; "green" -> 0xFF6EE7A0; "pink" -> 0xFFFF8FC7; "plain" -> 0xFFFFFFFF
            else -> 0xFFFFD84D
        }.toInt()

        /** Rebuild the tile (new data, new options, signed in or out). */
        fun refresh(context: Context) {
            try { getUpdater(context).requestUpdate(SimpleTileService::class.java) } catch (_: Exception) { }
        }
    }
}
