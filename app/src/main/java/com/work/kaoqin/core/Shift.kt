package com.work.kaoqin.core

enum class ShiftType(val key: String, val label: String, val slots: List<String>) {
    ADMIN("ADMIN", "行政班", listOf("上午上班", "上午下班", "下午上班", "下午下班")),
    DAY("DAY", "长白班", listOf("上班", "下班")),
    NIGHT("NIGHT", "长夜班", listOf("上班", "次日下班")),
    CUSTOM("CUSTOM", "自定义班次", listOf("上班", "下班"));

    val slotCount: Int get() = slots.size
    val segmentCount: Int get() = if (this == ADMIN || slots.size == 4) 2 else 1

    fun slotName(index: Int): String = slots.getOrElse(index) { "打卡" }

    fun segmentName(seg: Int): String = when (this) {
        ADMIN -> if (seg == 0) "上午段" else "下午段"
        DAY -> "全天"
        NIGHT -> "夜班"
        CUSTOM -> if (seg == 0) "上午段" else "下午段"
    }

    companion object {
        /** 全部班次，包含自定义班次（是否启用由设置决定） */
        val all: List<ShiftType> = listOf(ADMIN, DAY, NIGHT, CUSTOM)
        /** 三个内置班次 */
        val builtIn: List<ShiftType> = listOf(ADMIN, DAY, NIGHT)
        fun of(key: String?): ShiftType = all.firstOrNull { it.key == key } ?: ADMIN
    }
}

enum class Season(val key: String, val label: String) {
    SUMMER("SUMMER", "夏季班"),
    WINTER("WINTER", "冬季班");

    companion object {
        val all: List<Season> = listOf(SUMMER, WINTER)
        fun of(key: String?): Season = all.firstOrNull { it.key == key } ?: SUMMER
    }
}