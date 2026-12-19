package app.mhstoday.shared

import java.text.Normalizer

/**
 * More of public/js/bellSchedule.js, for the phone app's pages (Today, My classes, Friends): the blocks'
 * names, where each block meets, and whether two people are in the same class.
 */
object Classes {
    data class Block(val key: String, val label: String, val color: Long, val ink: Long)

    val BLOCKS = listOf(
        Block("yellow", "Yellow", 0xFFFFE14D, 0xFF1F1F1F),
        Block("red", "Red", 0xFFC62828, 0xFFFFFFFF),
        Block("pink", "Pink", 0xFFC2189B, 0xFFFFFFFF),
        Block("green", "Green", 0xFF15803D, 0xFFFFFFFF),
        Block("orange", "Orange", 0xFFC2410C, 0xFFFFFFFF),
        Block("purple", "Purple", 0xFFC7A6FF, 0xFF1F1F1F),
        Block("silver", "Silver", 0xFF6B7280, 0xFFFFFFFF),
        Block("blue", "Blue", 0xFF2F6FBF, 0xFFFFFFFF),
    )

    fun blockInfo(key: String?): Block? = BLOCKS.firstOrNull { it.key == key }

    /** The blocks that have Hour 4 on some day, so carry a lunch. */
    val LUNCH_BLOCKS: List<String> = Bell.ROTATION.values.map { it[Bell.LUNCH_HOUR - 1] }.distinct()

    data class Meeting(val letter: Char, val hour: Int)

    /** Where a block meets: A1, C1, D1… */
    fun meetings(key: String): List<Meeting> =
        Bell.ROTATION.flatMap { (letter, row) -> row.mapIndexedNotNull { i, k -> if (k == key) Meeting(letter, i + 1) else null } }

    fun isClassPeriod(p: Period?): Boolean = p != null && (p.hour != null || p.advisory || (p.block != null && p.block in Bell.BLOCK_KEYS))

    /** Someone's class in [hour] on day [letter] (hour null with advisory = true: Advisory). */
    fun classAt(classes: Map<String, SchoolClass>?, letter: Char?, hour: Int?, advisory: Boolean = false): SchoolClass? {
        val key = if (advisory) Bell.ADVISORY else Bell.blockFor(letter, hour)
        return key?.let { classes?.get(it) }
    }

    private fun normClass(s: String?) = (s ?: "").lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private val TITLES = setOf("mr", "mrs", "ms", "miss", "mx", "dr", "coach", "prof", "sr", "jr")

    /** A teacher's last name: "Mr. Smith", "Smith", "Smith, John" and "John Smith" are all "smith". */
    fun teacherKey(t: String?): String {
        var s = Normalizer.normalize(t ?: "", Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").replace(Regex("['’]"), "")
            .replace(Regex("([A-Za-z0-9])\\s*[-‐‑–]\\s*(?=[A-Za-z0-9])"), "$1").lowercase()
        if (s.contains(',')) s = s.substringBefore(',')
        val words = s.replace(Regex("[^a-z0-9]+"), " ").split(' ').filter { it.length > 1 && it !in TITLES }
        return words.lastOrNull() ?: ""
    }

    /** Same class = same name, and the same teacher (by last name) when both have one. */
    fun sameClass(a: SchoolClass?, b: SchoolClass?): Boolean {
        if (a == null || b == null || Bell.outOfSchool(a) || Bell.outOfSchool(b) || normClass(a.name) != normClass(b.name)) return false
        val ta = teacherKey(a.teacher); val tb = teacherKey(b.teacher)
        return ta.isEmpty() || tb.isEmpty() || ta == tb
    }
}
