package com.sumizuri.app.feature.reader.view

import com.sumizuri.app.data.model.controls.ReaderAction

// What a viewer is told about the reading in progress. It starts at a page, goes to a page when asked, and says which page it shows and how far the reader has got.
class ReaderView(
    // The page of the source to start at and how far into it.
    val startPage: Int,
    val startPart: Float,
    val jump: Int?,
    val onJumped: () -> Unit,
    val onPage: (Int) -> Unit,
    val onProgress: (ReaderSpot) -> Unit,
    // Says how many pages the viewer made of the chapter when that is not the number of pages the source gave.
    val onCount: (Int) -> Unit,
    val onToggleControls: () -> Unit,
    // Does what the viewer does not do itself, such as opening the next chapter or the options, with the value a key set for it. It says whether it did.
    val onCommon: (ReaderAction, value: Float?) -> Boolean,
    // Called when the pages in view are the last few that are loaded, so the next chapter can be added.
    val onNearEnd: () -> Unit,
    // Whether the long scroll moves by itself, how fast in dp each second, and what to call when it stops.
    val auto: Boolean,
    val autoSpeed: Int,
    val onAutoStopped: () -> Unit,
)
