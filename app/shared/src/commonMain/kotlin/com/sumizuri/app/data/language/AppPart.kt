package com.sumizuri.app.data.language

// A part of the app its lines belong to, told by the first word of their keys, so a translator can take one part after the other.
enum class AppPart(words: String) {
    Library(
        "library updates update history shelf shelves lists list stats calendar feed folder selection display sort local",
    ),
    Titles("title chapter chapters episode episodes season comments cover view alt edit duplicate face"),
    Browse("browse source sources global search discover show lookup listing take page"),
    Reader("reader novel bookmark tap manga handoff focus incognito"),
    Player("player volume"),
    Downloads("download storage place"),
    Sync("sync nearby pair"),
    Trackers("tracker trackers"),
    Moving("mig migrate import backup rescue safe share file"),
    Profile("profile profiles block blocks simple script cond preset lock security privacy"),
    Look("theme markdown nav home layout widget corner badge style choice"),
    Keys("bind keys shortcut gesture mouse controls"),
    Extensions("ext extensions editor repo repos guide missing"),
    Tv("tv"),
    Setup("setup onboarding"),
    System(
        "settings network connection advanced logs perf diagnostics appupdate about legal experimental notice busy lang words",
    ),
    Shared(""),
    ;

    private val words = words.split(' ').toSet()

    companion object {
        private val byWord = entries.flatMap { part -> part.words.map { it to part } }.toMap()

        fun of(key: String): AppPart = byWord[key.substringBefore('_')] ?: Shared
    }
}
