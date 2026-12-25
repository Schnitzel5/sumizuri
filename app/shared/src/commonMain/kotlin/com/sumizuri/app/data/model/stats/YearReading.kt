package com.sumizuri.app.data.model.stats

import com.sumizuri.app.data.blocks.BlockContext
import com.sumizuri.app.data.model.Title

// A date of the common calendar, worked out from the number of the day, so a device set to another calendar gives the same one.
data class CalendarDate(val year: Int, val month: Int, val day: Int)

// The date of a day counted from 1 January 1970.
fun calendarDate(epochDay: Long): CalendarDate {
    // Years are counted from March here, so the odd day of a leap year comes last.
    val days = epochDay + 719_468
    val era = days.floorDiv(146_097L)
    val inEra = days.mod(146_097L)
    val yearOfEra = (inEra - inEra / 1_460 + inEra / 36_524 - inEra / 146_096) / 365
    val inYear = inEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val shifted = (5 * inYear + 2) / 153
    val month = if (shifted < 10) shifted + 3 else shifted - 9
    val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0
    return CalendarDate(year.toInt(), month.toInt(), (inYear - (153 * shifted + 2) / 5 + 1).toInt())
}

// A day with reading: its date, how much was read, and a moment in it to write the date from.
class YearDay(val date: CalendarDate, val count: Int, val at: Long)

// What was read in one year.
class YearReading(
    val year: Int,
    val total: Int = 0,
    val activeDays: Int = 0,
    val longestStreak: Int = 0,
    // How many were read in each month, January first.
    val months: List<Int> = List(12) { 0 },
    // A moment in the month with the most read, to write its name from.
    val busiestAt: Long? = null,
    // The titles read most, with how many of each.
    val top: List<Pair<Title, Int>> = emptyList(),
    // The days with reading in order, and the first and last of the longest run of them.
    val days: List<YearDay> = emptyList(),
    val streak: Pair<YearDay, YearDay>? = null,
    // How many were read in each hour of the day, midnight first.
    val hours: List<Int> = List(24) { 0 },
) {
    val biggestDay: YearDay? get() = days.maxByOrNull { it.count }
}

// Adds up the reading of one year. Only titles that may be shown are named, while the numbers count everything that was read.
fun yearReadingOf(year: Int, reading: BlockContext, most: Int, mayShow: (Title) -> Boolean): YearReading {
    val months = IntArray(12)
    val busiest = LongArray(12)
    val hours = IntArray(24)
    val days = HashMap<Long, Int>()
    val moments = HashMap<Long, Long>()
    val counts = HashMap<Long, Int>()
    var total = 0
    val dates = HashMap<Long, CalendarDate>()
    for (read in reading.reads) {
        val day = reading.dayOf(read.at)
        val date = dates.getOrPut(day) { calendarDate(day) }
        if (date.year != year) continue
        total++
        months[date.month - 1]++
        busiest[date.month - 1] = read.at
        hours[reading.hourOf(read.at)]++
        days[day] = (days[day] ?: 0) + 1
        moments[day] = read.at
        counts[read.titleId] = (counts[read.titleId] ?: 0) + 1
    }
    var longest = 0
    var run = 0
    var before = Long.MIN_VALUE
    var streakEnd = 0L
    val sorted = days.keys.sorted()
    for (day in sorted) {
        run = if (day == before + 1) run + 1 else 1
        if (run > longest) {
            longest = run
            streakEnd = day
        }
        before = day
    }
    fun dayAt(day: Long) = YearDay(dates.getValue(day), days.getValue(day), moments.getValue(day))
    val streak = if (longest > 0) dayAt(streakEnd - longest + 1) to dayAt(streakEnd) else null
    val top = counts.entries
        .mapNotNull { (id, count) -> reading.titleById[id]?.takeIf(mayShow)?.let { it to count } }
        .sortedWith(compareByDescending<Pair<Title, Int>> { it.second }.thenBy { it.first.name })
        .take(most)
    val peak = months.indices.maxByOrNull { months[it] }?.takeIf { months[it] > 0 }
    return YearReading(
        year, total, days.size, longest, months.toList(), peak?.let { busiest[it] }, top,
        sorted.map(::dayAt), streak, hours.toList(),
    )
}
