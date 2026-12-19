package app.mhstoday.phone.data

import android.content.Context
import app.mhstoday.phone.BuildConfig
import app.mhstoday.shared.Bell
import app.mhstoday.shared.SchoolClass
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * The preview build ("MHS Today (preview)", ./gradlew :phone:assemblePreview): signed in as a made-up student
 * with sample classes, friends, groups and so on (src/preview/assets/demo.json), to see the pages without an
 * account. Anything not in the sample (the calendar, lunch menu, notices, links) comes from mhstoday.com as
 * usual. Changes aren't sent anywhere. In every other build [on] is false and none of this runs.
 */
object Demo {
    val on: Boolean get() = BuildConfig.DEMO

    @Volatile private var data: JSONObject? = null

    private fun data(context: Context): JSONObject = data ?: synchronized(this) {
        data ?: JSONObject(fill(context.assets.open("demo.json").bufferedReader().readText())).also { data = it }
    }

    // "@+3" is the date 3 days from today; "@ms-1.5" is the time a day and a half ago, in milliseconds
    private fun fill(text: String): String {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        return text
            .replace(Regex("\"@ms([+-][0-9.]+)\"")) { (now + (it.groupValues[1].toDouble() * 86_400_000).toLong()).toString() }
            .replace(Regex("@([+-][0-9]+)")) { today.plusDays(it.groupValues[1].toLong()).toString() }
    }

    /** The sample answer for [path], or null to ask mhstoday.com. */
    fun get(context: Context, path: String): Any? {
        val d = data(context)
        val bare = path.substringBefore('?')
        d.opt(path)?.let { return it }
        d.opt(bare)?.let { return it }
        // a group without its own sample: its card from the list, and an empty board
        Regex("/api/groups/([^/?]+)(/board)?").matchEntire(bare)?.let { m ->
            if (m.groupValues[2].isNotEmpty()) return JSONObject().put("posts", JSONArray()).put("polls", JSONArray())
            val list = d.optJSONArray("/api/groups") ?: return null
            for (i in 0 until list.length()) {
                val g = list.optJSONObject(i)
                if (g?.optString("id") == m.groupValues[1]) {
                    return JSONObject(g.toString()).put("links", JSONArray()).put("canManage", false)
                        .put("members", if (g.optString("myRole") in listOf("member", "leader")) JSONArray() else JSONObject.NULL)
                }
            }
        }
        if (bare.startsWith("/api/events")) return JSONArray()
        return null
    }

    fun classes(context: Context): Map<String, SchoolClass> = Bell.classesFromJson(data(context).optJSONObject("/api/classes"))
    fun name(context: Context): String = data(context).optJSONObject("/api/me")?.optJSONObject("user")?.optString("name") ?: "Preview"
}
