package com.sumizuri.app.feature.reader.view

// Where the reader is in the pages the source gave, whatever the viewer made of them. The place kept is the page in view and how far into it, and the furthest page on the screen counts toward reading the chapter.
data class ReaderSpot(
    val page: Int,
    // How far the page in view is scrolled past, from 0 at its top to 1.
    val part: Float,
    val reached: Int,
    // How much of the furthest page was seen, from 0 to 1. A page that fits the screen is seen whole at once.
    val seen: Float,
    val count: Int,
    // How many screens or pages are left after this one.
    val left: Int = count - 1 - reached,
)
