package com.sumizuri.app.ui.kit.image

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.request.CachePolicy
import coil3.request.SuccessResult
import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.data.AppContainer
import com.sumizuri.app.data.db.title.CoverRow
import com.sumizuri.app.data.download.hasConnection
import com.sumizuri.app.data.download.onUnmeteredNetwork
import com.sumizuri.app.data.library.KeptCovers
import com.sumizuri.app.data.net.SiteKinds
import com.sumizuri.app.data.settings.SettingKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

// How long the library must rest before its covers are kept, and how often they are looked at again.
private const val RestMs = 5_000L
private const val AgainMs = 2 * 60 * 1000L

// How often a device with no connection is looked at, to go on once it is back.
private const val BackLookMs = 5_000L

// How many covers never seen yet are fetched in one round, and the pause between two, so a large library does not press on its sites.
private const val FetchMost = 300
private const val FetchGapMs = 250L

// Keeps the covers of the library beside it while the app is open. A cover that was seen is copied from the cache, and on a connection that is not metered the ones never seen are fetched too.
internal suspend fun keepLibraryCovers(container: AppContainer, context: PlatformContext, loader: ImageLoader) {
    val covers = container.database.titles().observeLibraryCovers()
    combine(covers, container.settings.flag(SettingKey.KeepCovers, true), ::Pair)
        .distinctUntilChanged()
        .collectLatest { (rows, on) ->
            delay(RestMs.milliseconds)
            withContext(Dispatchers.IO) {
                while (true) {
                    try {
                        if (on) keepRound(container, context, loader, rows) else container.keptCovers.clear()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        AppLog.warn("covers", "the covers of the library could not be kept, ${error.message}")
                    }
                    if (hasConnection()) {
                        delay(AgainMs.milliseconds)
                    } else {
                        while (!hasConnection()) delay(BackLookMs.milliseconds)
                        delay(RestMs.milliseconds)
                    }
                }
            }
        }
}

private suspend fun keepRound(
    container: AppContainer,
    context: PlatformContext,
    loader: ImageLoader,
    rows: List<CoverRow>,
) {
    val kept = container.keptCovers
    kept.trimTo(rows.map { it.coverUrl })
    var fetched = 0
    var added = 0
    for (row in rows.distinctBy { it.coverUrl }) {
        val url = row.coverUrl
        if (kept.find(url) != null) continue
        if (added % 50 == 0 && kept.isFull()) break
        if (!loader.copyTo(kept, url)) {
            // A site behind a bot check is left alone here, since each cover would open the hidden browser.
            val may = fetched < FetchMost && hasConnection() && onUnmeteredNetwork()
            if (!may || container.manager.images.isGuarded(url)) continue
            fetched++
            delay(FetchGapMs.milliseconds)
            SiteKinds.markFor(url, row.sourceId)
            val referer = SourceReferers.of(row.sourceId)?.let { mapOf("Referer" to it) }.orEmpty()
            val asked = referer + SourceReferers.headersOf(row.sourceId) + SourceReferers.filledOf(row.sourceId, url)
            val request = buildImageRequest(context, url, asked)
                .newBuilder()
                .memoryCachePolicy(CachePolicy.DISABLED)
                .size(32)
                .build()
            if (loader.execute(request) !is SuccessResult || !loader.copyTo(kept, url)) continue
        }
        added++
    }
    if (added > 0) AppLog.info("covers", "kept $added covers of the library, $fetched of them asked for")
}

private fun ImageLoader.copyTo(kept: KeptCovers, url: String): Boolean =
    diskCache?.openSnapshot(url)?.use { kept.keep(url, it.data) } ?: false
