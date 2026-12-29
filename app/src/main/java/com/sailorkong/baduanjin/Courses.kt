package com.sailorkong.baduanjin

enum class Mode(val label: String) {
    FULL("完整版"),
    SINGLE("单遍"),
    REPEAT("重复"),
}

data class Course(val id: Int, val form: Int, val mode: Mode, val start: Long, val duration: Long) {
    val title
        get() = Courses.names[form]

    val end
        get() = start + duration

    fun localMs(source: Long) = (source - start).coerceIn(0L, duration)

    fun sourceMs(local: Long) = start + local.coerceIn(0L, duration)
}

object Courses {
    val names =
        listOf(
            "八段锦完整跟练",
            "两手托天理三焦",
            "左右开弓似射雕",
            "调理脾胃须单举",
            "五劳七伤往后瞧",
            "摇头摆尾去心火",
            "两手攀足固肾腰",
            "攒拳怒目增气力",
            "背后七颠百病消",
        )
    val numbers = listOf("序", "一", "二", "三", "四", "五", "六", "七", "八")
    private val starts =
        listOf(0L, 42000, 135000, 225000, 296000, 369000, 472000, 593000, 655000, 728200)
    private val lengths = listOf(0L, 15000, 35000, 24000, 27000, 37880, 24000, 26000, 10880)
    val full = Course(0, 0, Mode.FULL, 0, 728280)

    fun single(i: Int) = Course(i, i, Mode.SINGLE, starts[i], lengths[i])

    fun repeated(i: Int) = Course(8 + i, i, Mode.REPEAT, starts[i], starts[i + 1] - starts[i])

    val all = listOf(full) + (1..8).map(::single) + (1..8).map(::repeated)

    fun currentForm(t: Long) = starts.indexOfLast { t >= it }.coerceIn(0, 8)

    fun phase(t: Long) =
        when {
            t < 42000 -> "预备势"
            t >= 706000 -> "收势"
            else -> names[currentForm(t)]
        }
}

fun String.flip(mirror: Boolean): String {
    if (!mirror) return this
    return replace('左', '~').replace('右', '左').replace('~', '右')
}

fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return (seconds / 60).toString().padStart(2, '0') +
        ":" +
        (seconds % 60).toString().padStart(2, '0')
}
