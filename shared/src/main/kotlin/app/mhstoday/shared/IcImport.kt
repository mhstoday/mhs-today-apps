package app.mhstoday.shared

/**
 * A port of the site's public/js/icimport.js `parse`: a schedule copied from Infinite Campus (Schedule
 * page, all days) turned into color blocks. Read on the phone; nothing is sent until My classes is saved.
 */
object IcImport {
    private val BLOCKS = listOf("yellow", "red", "pink", "green", "orange", "purple", "silver", "blue", "advisory")
    private val LUNCHES = listOf("A", "B", "C")

    data class Result(val classes: Map<String, SchoolClass>, val days: Int, val warnings: List<String>)

    /** "Smith, John A" -> "John A Smith" */
    fun teacherName(s: String): String {
        val t = s.replace(Regex("\\s+"), " ").trim()
        val i = t.indexOf(',')
        return if (i > 0) "${t.substring(i + 1).trim()} ${t.substring(0, i).trim()}".trim() else t
    }

    private fun tidy(line: String) = line.replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1").replace(Regex("^[\\s*\\-•·◦▪]+"), "").replace(Regex("\\s+"), " ").trim()
    private val TIME = Regex("^\\d{1,2}:\\d{2}\\s*[AP]\\.?M\\.?\\s*[-–]\\s*\\d{1,2}:\\d{2}", RegexOption.IGNORE_CASE)
    private val FIELD = Regex("^([A-Za-z ]{2,20}):\\s*(.*)$")

    private class Cur(val block: String, var name: String = "", var teacher: String = "", var room: String = "", var lunch: String = "", val existing: Cur? = null, var checked: Boolean = false)

    fun parse(text: String): Result {
        val classes = LinkedHashMap<String, Cur>()
        val warnings = mutableListOf<String>()
        var days = 0
        var cur: Cur? = null
        for (raw in text.split(Regex("\\r?\\n"))) {
            val line = tidy(raw)
            if (line.isEmpty()) continue
            if (Regex("^Day\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(line)) { days++; cur = null; continue }
            val period = Regex("^Period\\s+(.+)$", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)
                ?: if (line.equals("ADV", ignoreCase = true)) line else null
            if (period != null) {
                var key = period.lowercase().replace(Regex("[^a-z]"), "")
                if (key == "adv") key = "advisory"
                cur = if (key in BLOCKS) {
                    val existing = classes[key]
                    if (existing == null) Cur(key).also { classes[key] = it } else Cur(key, existing = existing)
                } else null
                continue
            }
            val c = cur ?: continue
            if (TIME.containsMatchIn(line)) continue
            val target = c.existing ?: c
            val f = FIELD.find(line)
            if (f != null) {
                val k = f.groupValues[1].trim().lowercase()
                val v = f.groupValues[2].trim()
                when {
                    k == "teacher" && target.teacher.isEmpty() -> target.teacher = teacherName(v).take(60)
                    k == "room" && target.room.isEmpty() -> target.room = v.take(20)
                    k == "lunch" -> {
                        val l = Regex("^([A-Z])\\b", RegexOption.IGNORE_CASE).find(v)?.groupValues?.get(1)?.uppercase()
                        if (l != null && l in LUNCHES && target.lunch.isEmpty()) target.lunch = l
                    }
                }
                continue
            }
            // the first plain line after "Period …" is the class name
            if (c.existing != null) {
                if (!c.checked) {
                    c.checked = true
                    if (c.existing.name.isNotEmpty() && !c.existing.name.equals(line, ignoreCase = true) && c.block != "advisory") {
                        warnings += "${c.block.replaceFirstChar { it.uppercase() }} has two classes (\"${c.existing.name}\" and \"$line\"). Kept the first one."
                    }
                }
            } else if (c.name.isEmpty()) c.name = line.take(60)
        }
        val out = LinkedHashMap<String, SchoolClass>()
        for ((k, c) in classes) if (c.name.isNotEmpty()) out[k] = SchoolClass(c.name, c.teacher, c.room, c.lunch.ifEmpty { null })
        return Result(out, days, warnings)
    }
}
