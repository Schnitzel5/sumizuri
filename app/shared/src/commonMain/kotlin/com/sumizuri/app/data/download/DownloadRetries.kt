package com.sumizuri.app.data.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

private const val MinuteMs = 60_000L

// How long a chapter that failed rests before each new try. After the last one it waits for the person.
private val Rests = listOf(1 * MinuteMs, 5 * MinuteMs, 15 * MinuteMs)

// A chapter that failed: how often it was tried again by itself, and when it is next, or null when it is being tried now or no try is left.
class Retry(val tries: Int, val at: Long?)

// Which chapters that failed are tried again by themselves, and when. It is kept only while the app is open.
internal class DownloadRetries {
    private val mutable = MutableStateFlow<Map<Long, Retry>>(emptyMap())
    val all: StateFlow<Map<Long, Retry>> = mutable

    // Plans the next try of a chapter that just failed.
    fun failed(chapterId: Long, now: Long) = mutable.update { all ->
        val tries = all[chapterId]?.tries ?: 0
        all + (chapterId to Retry(tries + 1, Rests.getOrNull(tries)?.let { now + it }))
    }

    // The chapters whose rest is over, which then count as being tried.
    fun takeDue(now: Long): List<Long> {
        val due = mutable.value.filterValues { it.at != null && it.at <= now }.keys
        if (due.isNotEmpty()) {
            mutable.update { all ->
                all.mapValues { (id, retry) ->
                    if (id in
                        due
                    ) {
                        Retry(retry.tries, null)
                    } else {
                        retry
                    }
                }
            }
        }
        return due.toList()
    }

    // How long until the next try, or null when none is planned.
    fun nextIn(now: Long): Long? = mutable.value.values
        .mapNotNull { it.at }
        .minOrNull()
        ?.let { (it - now).coerceAtLeast(1L) }

    fun forget(chapterIds: Collection<Long>) = mutable.update { it - chapterIds.toSet() }

    fun forgetAll() = mutable.update { emptyMap() }
}
