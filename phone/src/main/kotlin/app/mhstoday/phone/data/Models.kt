package app.mhstoday.phone.data

import app.mhstoday.shared.Bell
import app.mhstoday.shared.SchoolClass
import org.json.JSONObject

// What the site's endpoints send, as the pages use it. Dates stay "yyyy-mm-dd" strings, as on the site
// (they compare in order), and times "hh:mm".

data class Avatar(val emoji: String, val color: String)

data class User(
    val id: String?,
    val name: String,
    val role: String?,
    val admin: Boolean,
    val teacherPending: Boolean,
    val semesterPrompt: Boolean,
    val unreadFeedback: Boolean,
    val mustAgree: Boolean,
    val grade: Int?,
    val pronouns: String,
    val bio: String,
    val interests: List<String>,
    val avatar: Avatar,
    val photo: String?,
    val pendingPhoto: String?,
    val profileLocked: Boolean,
    val shareSchedule: Boolean,
    val searchable: Boolean,
    val shareDefault: String,
    val suggestShow: Boolean,
    val suggestViaFriends: Boolean,
    val suggestViaClasses: Boolean,
    val hiddenSuggestions: Int,
    val canShare: Boolean,
    val canPostEvents: Boolean,
    val friendCode: String?,
    val owner: Boolean = false,
) {
    val teacher get() = role == "teacher"

    companion object {
        fun from(o: JSONObject?): User? {
            if (o == null) return null
            val a = o.optJSONObject("avatar")
            val s = o.optJSONObject("suggest")
            return User(
                id = o.str("id"), name = o.optString("name"), role = o.str("role"), admin = o.optBoolean("admin"),
                teacherPending = o.optBoolean("teacherPending"), semesterPrompt = o.optBoolean("semesterPrompt"),
                unreadFeedback = o.optInt("unreadFeedback") > 0 || o.optBoolean("unreadFeedback"), mustAgree = o.optBoolean("mustAgree"),
                grade = if (o.isNull("grade")) null else o.optInt("grade").takeIf { it > 0 },
                pronouns = o.optString("pronouns"), bio = o.optString("bio"), interests = o.optJSONArray("interests").strings(),
                avatar = Avatar(a?.optString("emoji") ?: "", a?.optString("color")?.ifEmpty { null } ?: "blue"),
                photo = o.str("photo"), pendingPhoto = o.str("pendingPhoto"), profileLocked = o.optBoolean("profileLocked"),
                shareSchedule = o.optBoolean("shareSchedule"), searchable = o.optBoolean("searchable"),
                shareDefault = o.optString("shareDefault", "full"),
                suggestShow = s?.optBoolean("show", true) ?: true, suggestViaFriends = s?.optBoolean("viaFriends", true) ?: true,
                suggestViaClasses = s?.optBoolean("viaClasses", true) ?: true, hiddenSuggestions = o.optInt("hiddenSuggestions"),
                canShare = o.optBoolean("canShare"), canPostEvents = o.optBoolean("canPostEvents"), friendCode = o.str("friendCode"), owner = o.optBoolean("owner"),
            )
        }
    }
}

data class Friend(
    val id: String,
    val name: String,
    val classes: Map<String, SchoolClass>?, // null: they don't share their schedule with you
    val lunches: Map<Char, String>?, // friends who share only their lunch
    val avatar: Avatar,
    val photo: String?,
    val pronouns: String,
    val grade: Int?,
    val bio: String,
    val interests: List<String>,
    val myLevel: String = "full", // what you share with them
) {
    fun lunchOn(letter: Char?): String? {
        if (letter == null) return null
        lunches?.let { return it[letter] }
        return classes?.let { Bell.lunchFor(it, letter) }
    }

    companion object {
        fun from(o: JSONObject): Friend {
            val a = o.optJSONObject("avatar")
            val l = o.optJSONObject("lunches")
            return Friend(
                id = o.optString("id"), name = o.optString("name"),
                classes = o.optJSONObject("classes")?.let { Bell.classesFromJson(it) },
                lunches = l?.let { j -> j.keys().asSequence().mapNotNull { k -> k.singleOrNull()?.let { it to j.optString(k) } }.toMap() },
                avatar = Avatar(a?.optString("emoji") ?: "", a?.optString("color")?.ifEmpty { null } ?: "blue"),
                photo = o.str("photo"), pronouns = o.optString("pronouns"),
                grade = if (o.isNull("grade")) null else o.optInt("grade").takeIf { it > 0 },
                bio = o.optString("bio"), interests = o.optJSONArray("interests").strings(),
                myLevel = o.optString("myLevel", "full"),
            )
        }
    }
}

/** Someone who isn't (yet) a friend: a request, a search result, a suggestion. */
data class Person(val id: String, val name: String, val grade: Int?, val avatar: Avatar, val status: String?, val mutual: Int, val sharedClasses: Int) {
    companion object {
        fun from(o: JSONObject): Person {
            val a = o.optJSONObject("avatar")
            return Person(
                o.optString("id"), o.optString("name"), if (o.isNull("grade")) null else o.optInt("grade").takeIf { it > 0 },
                Avatar(a?.optString("emoji") ?: "", a?.optString("color")?.ifEmpty { null } ?: "blue"),
                o.str("status"), o.optInt("mutual"), o.optInt("sharedClasses"),
            )
        }
    }
}

data class Signup(val count: Int, val limit: Int, val me: Boolean, val people: List<String>)
data class Repeat(val days: List<Int>, val until: String, val skipNoSchool: Boolean)

data class Event(
    val id: String,
    val title: String,
    val date: String,
    val endDate: String?,
    val time: String?,
    val endTime: String?,
    val location: String?,
    val category: String?,
    val description: String?,
    val visibility: String?,
    val groupId: String?,
    val groupName: String?,
    val by: String?, // null: signed out (no names)
    val signedIn: Boolean,
    val own: Boolean,
    val mine: Boolean,
    val hidden: Boolean,
    val repeat: Repeat?,
    val next: String?,
    val signup: Signup?,
    val invitees: List<String>,
) {
    /** Multi-day events end on endDate; repeating ones on their last week. */
    val end: String get() = repeat?.until ?: endDate ?: date

    companion object {
        fun from(o: JSONObject): Event {
            val g = o.optJSONObject("group")
            val r = o.optJSONObject("repeat")
            val s = o.optJSONObject("signup")
            return Event(
                id = o.optString("id"), title = o.optString("title"), date = o.optString("date"), endDate = o.str("endDate"),
                time = o.str("time"), endTime = o.str("endTime"), location = o.str("location"), category = o.str("category"),
                description = o.str("description"), visibility = o.str("visibility"), groupId = g?.str("id"), groupName = g?.str("name"),
                by = o.str("by"), signedIn = o.has("by"), own = o.optBoolean("own"), mine = o.optBoolean("mine"), hidden = o.optBoolean("hidden"),
                repeat = r?.let { Repeat((0 until (it.optJSONArray("days")?.length() ?: 0)).map { i -> it.getJSONArray("days").optInt(i) }, it.optString("until"), it.optBoolean("skipNoSchool", true)) },
                next = o.str("next"),
                signup = s?.let { Signup(it.optInt("count"), it.optInt("limit"), it.optBoolean("me"), it.optJSONArray("people")?.objects()?.map { p -> p.optString("name") } ?: emptyList()) },
                invitees = o.optJSONArray("invitees")?.objects()?.map { it.optString("name") } ?: emptyList(),
            )
        }
    }
}

data class Todo(val id: String, val title: String, val due: String?, val done: Boolean, val block: String?, val className: String?, val notes: String?) {
    companion object {
        fun from(o: JSONObject) = Todo(o.optString("id"), o.optString("title"), o.str("due"), o.optBoolean("done"), o.str("block"), o.str("className"), o.str("notes"))
    }
}

/** A test or assignment a classmate added for a class. */
data class ClassItem(
    val id: String, val block: String, val kind: String, val title: String, val due: String, val notes: String?,
    val className: String, val by: String, val mine: Boolean, val canDelete: Boolean, val hidden: Boolean,
) {
    companion object {
        fun from(o: JSONObject) = ClassItem(
            o.optString("id"), o.optString("block"), o.optString("kind"), o.optString("title"), o.optString("due"), o.str("notes"),
            o.optString("className"), o.optString("by"), o.optBoolean("mine"), o.optBoolean("canDelete"), o.optBoolean("hidden"),
        )
    }
}

data class GTask(val id: String, val listId: String, val title: String, val due: String?, val notes: String?, val link: String?, val list: String?)
data class TaskList(val id: String, val title: String)
data class Tasks(val available: Boolean, val connected: Boolean, val error: String?, val tasks: List<GTask>, val lists: List<TaskList>) {
    companion object {
        fun from(o: JSONObject) = Tasks(
            available = o.optBoolean("available", true), connected = o.optBoolean("connected"), error = o.str("error"),
            tasks = o.optJSONArray("tasks")?.objects()?.map { GTask(it.optString("id"), it.optString("listId"), it.optString("title"), it.str("due"), it.str("notes"), it.str("link"), it.str("list")) } ?: emptyList(),
            lists = o.optJSONArray("lists")?.objects()?.map { TaskList(it.optString("id"), it.optString("title")) } ?: emptyList(),
        )
    }
}

data class PlanLink(val url: String, val label: String?)
data class Plan(
    val id: String, val block: String, val date: String, val teacher: String, val title: String?, val text: String?,
    val objective: String?, val homework: String?, val agenda: List<String>, val links: List<PlanLink>, val assess: String?,
) {
    companion object {
        fun from(o: JSONObject) = Plan(
            o.optString("id"), o.optString("block"), o.optString("date"), o.optString("teacher"), o.str("title"), o.str("text"),
            o.str("objective"), o.str("homework"), o.optJSONArray("agenda").strings(),
            o.optJSONArray("links")?.objects()?.map { PlanLink(it.optString("url"), it.str("label")) }?.filter { it.url.startsWith("https://") } ?: emptyList(),
            o.str("assess"),
        )
    }
}

data class Study(
    val id: String, val block: String, val title: String, val date: String, val time: String?, val place: String?, val notes: String?,
    val className: String, val going: Int, val people: List<String>, val me: Boolean, val mine: Boolean, val canDelete: Boolean, val hidden: Boolean,
) {
    companion object {
        fun from(o: JSONObject) = Study(
            o.optString("id"), o.optString("block"), o.optString("title"), o.optString("date"), o.str("time"), o.str("place"), o.str("notes"),
            o.optString("className"), o.optInt("going"), o.optJSONArray("people").strings(), o.optBoolean("me"), o.optBoolean("mine"),
            o.optBoolean("canDelete"), o.optBoolean("hidden"),
        )
    }
}

data class MenuItem(val name: String, val kind: String)
data class MenuSection(val title: String?, val items: List<MenuItem>)
data class Lunch(val available: Boolean, val error: String?, val sections: List<MenuSection>, val source: String?) {
    companion object {
        fun from(o: JSONObject) = Lunch(
            o.optBoolean("available"), o.str("error"),
            o.optJSONArray("sections")?.objects()?.map { s -> MenuSection(s.str("title"), s.optJSONArray("items")?.objects()?.map { MenuItem(it.optString("name"), it.optString("kind")) } ?: emptyList()) } ?: emptyList(),
            o.str("source"),
        )
    }
}

data class Countdown(val title: String, val date: String)
data class Announcement(val id: String, val text: String, val urgent: Boolean)
data class Notices(val announcements: List<Announcement>, val countdowns: List<Countdown>) {
    companion object {
        fun from(o: JSONObject) = Notices(
            o.optJSONArray("announcements")?.objects()?.map { Announcement(it.optString("id"), it.optString("text"), it.optBoolean("urgent")) } ?: emptyList(),
            o.optJSONArray("countdowns")?.objects()?.map { Countdown(it.optString("title"), it.optString("date")) } ?: emptyList(),
        )
    }
}

/** One thing on the Calendar page (or a school calendar's event on Today). */
data class CalItem(
    val kind: String, val cal: String?, val calendar: String?, val title: String, val date: String, val endDate: String?,
    val time: String?, val endTime: String?, val group: String?, val location: String?, val details: String?,
) {
    companion object {
        fun from(o: JSONObject) = CalItem(
            o.optString("kind", "cal"), o.str("cal"), o.str("calendar"), o.optString("title"), o.optString("date"), o.str("endDate"),
            o.str("time"), o.str("endTime"), o.str("group"), o.str("location"), if (o.has("details")) o.str("details") else o.str("description"),
        )
    }
}

data class SchoolCal(val id: String, val label: String, val name: String, val on: Boolean, val events: Int, val updated: Boolean)
