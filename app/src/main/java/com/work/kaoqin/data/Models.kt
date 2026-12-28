package com.work.kaoqin.data

import com.work.kaoqin.core.Season
import com.work.kaoqin.core.ShiftType

data class Punch(
    val id: Long,
    val date: String,
    val slot: Int,
    val time: Long,
    val photo: String?,
    val source: String
)

data class DayMeta(
    val date: String,
    val shift: ShiftType,
    val season: Season,
    val times: List<Int>
)

data class Absence(
    val date: String,
    val segment: Int,
    val reason: String,
    val note: String
)

data class Holiday(
    val date: String,
    val name: String,
    val isOff: Boolean
)

data class DayOverride(
    val date: String,
    val isWorkday: Boolean
)