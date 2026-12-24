package com.sumizuri.app.feature.title

import com.sumizuri.app.data.library.TitlePictures
import com.sumizuri.app.data.model.Chapter
import com.sumizuri.app.data.model.Title
import com.sumizuri.app.source.model.CastMember
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

// Notes the pictures the page of a title in the library shows of its people and those its source gives with the chapters, so they are kept for when there is no connection.
internal suspend fun TitlePictures.follow(
    titleId: Long,
    title: Flow<Title?>,
    chapters: Flow<List<Chapter>>,
    cast: Flow<List<CastMember>>,
) = combine(title, chapters, cast) { now, list, people ->
    now?.takeIf { it.inLibrary }?.let {
        Triple(
            it.sourceId,
            people.mapNotNull { person -> person.imageUrl }.filter(::isWeb),
            list.flatMap { one -> listOfNotNull(one.seasonCoverUrl, one.thumbnailUrl) }.filter(::isWeb).distinct(),
        )
    }
}.distinctUntilChanged().collect { found ->
    val (source, people, others) = found ?: return@collect
    note(titleId) { it.copy(sourceId = source, people = people, others = others) }
}

private fun isWeb(url: String) = url.startsWith("http://") || url.startsWith("https://")
