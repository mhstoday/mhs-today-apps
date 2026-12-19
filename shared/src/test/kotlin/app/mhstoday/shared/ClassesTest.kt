package app.mhstoday.shared

import org.junit.Assert.assertEquals
import org.junit.Test

/** The phone app's ports of icimport.js and sameClass, checked against what the site's JavaScript answers. */
class ClassesTest {
    @Test fun importsAnInfiniteCampusSchedule() {
        val text = javaClass.getResource("/ic-sample.txt")!!.readText()
        val r = IcImport.parse(text)
        assertEquals(2, r.days)
        assertEquals(listOf("yellow", "red", "pink", "green", "advisory", "blue"), r.classes.keys.toList())
        assertEquals(SchoolClass("Criminal Justice", "John Smith", "227", null), r.classes["yellow"])
        assertEquals(SchoolClass("English 10 Honors", "Kate O'Brien", "101", null), r.classes["red"])
        assertEquals(SchoolClass("US History", "Sam Lopez-Wienke", "12", "B"), r.classes["green"])
        assertEquals(SchoolClass("Advisory", "Jane Doe", "5", null), r.classes["advisory"])
        assertEquals(SchoolClass("Spanish 2", "Garcia", "", "C"), r.classes["blue"])
        assertEquals(listOf("Yellow has two classes (\"Criminal Justice\" and \"Something Else\"). Kept the first one."), r.warnings)
    }

    @Test fun sameClassGoesByTeachersLastName() {
        val cases = listOf(
            Triple("Mr. Smith", "Smith, John", "smith" to true), Triple("John Smith", "smith", "smith" to true),
            Triple("Pérez", "Juárez", "perez" to false), Triple("Lopez-Wienke", "Wienke", "lopezwienke" to false),
            Triple("O’Brien", "OBrien", "obrien" to true), Triple("Dr. Mary-Ann Lee", "", "lee" to true),
        )
        for ((a, b, want) in cases) {
            assertEquals(a, want.first, Classes.teacherKey(a))
            assertEquals(a, want.second, Classes.sameClass(SchoolClass("English 10", a), SchoolClass("english 10!", b)))
        }
    }
}
