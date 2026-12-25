package com.sumizuri.app.data.model

import com.sumizuri.app.data.model.stats.calendarDate

enum class GreetingKind { Holidays, NewYear }

// The greeting of these days. The year is the one it looks back on, and the mark tells it from the one of another year, so closing it holds only for this time.
data class Greeting(val kind: GreetingKind, val year: Int) {
    val mark: String get() = "${kind.name}-$year"
}

// A year to look back on, and whether it is still going on.
data class YearBack(val year: Int, val goingOn: Boolean)

// The year the library offers to look back on: this one all through December, and the last one in the first five days of January. Null in the rest of the year.
fun yearBackOn(epochDay: Long): YearBack? {
    val date = calendarDate(epochDay)
    return when {
        date.month == 12 -> YearBack(date.year, goingOn = true)
        date.month == 1 && date.day <= 5 -> YearBack(date.year - 1, goingOn = false)
        else -> null
    }
}

// The greeting of a day, or null on an ordinary one. Each stays a few days, so a person who does not open the app on the day itself still sees it.
fun greetingOn(epochDay: Long): Greeting? {
    val date = calendarDate(epochDay)
    return when {
        date.month == 12 && date.day in 24..26 -> Greeting(GreetingKind.Holidays, date.year)
        date.month == 1 && date.day in 1..7 -> Greeting(GreetingKind.NewYear, date.year - 1)
        else -> null
    }
}
