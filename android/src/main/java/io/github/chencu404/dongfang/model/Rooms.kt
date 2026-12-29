package io.github.chencu404.dongfang.model

internal data class Campus(val id: String, val name: String)

internal data class RoomQuery(
    val term: StudyTerm, val week: Int, val day: Int, val first: Int, val last: Int, val campus: String = ""
) {
    init { require(week in 1..30 && day in 1..7 && first in 1..10 && last in first..10) }
    // The school page encodes chosen weeks and sections as one bit each.
    val weekMask get() = 1L shl (week - 1)
    val sectionMask get() = (first..last).sumOf { 1L shl (it - 1) }
}

internal data class Room(
    val name: String, val building: String = "", val floor: String = "", val seats: Int? = null, val type: String = ""
)

internal data class RoomResult(val rooms: List<Room>, val campuses: List<Campus>)
