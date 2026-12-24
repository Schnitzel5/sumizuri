package com.sumizuri.app.data.account

import com.sumizuri.app.data.db.repo.RepoEntity
import com.sumizuri.app.data.sources.isOfficialRepo
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

// The part of the entry with no address that says which repos were removed and when.
private const val Removed = "removed"

private fun JsonObject.text(name: String): String = (this[name] as? JsonPrimitive)?.content.orEmpty()

private fun JsonObject.number(name: String): Long = (this[name] as? JsonPrimitive)?.longOrNull ?: 0L

private fun itemOf(repo: RepoEntity) = JsonObject(
    mapOf(
        "url" to JsonPrimitive(repo.url),
        "name" to JsonPrimitive(repo.name),
        "addedAt" to JsonPrimitive(repo.addedAt),
    ),
)

// The repos the server holds, by address, and when each removed one was removed. The removals sit in one entry with no address, which an older version of the app passes on as it is and never takes for a repo.
internal class ServerRepos(val items: Map<String, JsonObject>, val removed: Map<String, Long>) {
    // Whether the server has the repo. A device with an older version may send a removed one again, which counts only when it was added after the removal.
    fun has(url: String): Boolean {
        val item = items[url] ?: return false
        return item.number("addedAt") > (removed[url] ?: return true)
    }

    fun repo(url: String): RepoEntity? =
        items[url]?.let { RepoEntity(url, it.text("name").ifBlank { url }, it.number("addedAt")) }

    fun list(): JsonArray {
        val gone = JsonObject(removed.entries.sortedBy { it.key }.associate { it.key to JsonPrimitive(it.value) })
        val holder =
            if (gone.isEmpty()) {
                null
            } else {
                JsonObject(
                    mapOf(
                        "url" to JsonPrimitive(""),
                        "name" to JsonPrimitive(""),
                        Removed to gone,
                    ),
                )
            }
        return JsonArray(listOfNotNull(holder) + items.entries.sortedBy { it.key }.map { it.value })
    }

    companion object {
        fun of(extras: JsonObject?): ServerRepos {
            val all = (extras?.get("repos") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val removed = all.firstOrNull { it.text("url").isEmpty() }?.get(Removed) as? JsonObject
            return ServerRepos(
                all.filter { it.text("url").isNotEmpty() }.associateBy { it.text("url") },
                removed
                    .orEmpty()
                    .mapNotNull { (url, at) -> (at as? JsonPrimitive)?.longOrNull?.let { url to it } }
                    .toMap(),
            )
        }

        fun of(repos: List<RepoEntity>): ServerRepos = ServerRepos(repos.associate { it.url to itemOf(it) }, emptyMap())
    }
}

// What a sync does with the repos: the ones to add and to remove here, the addresses this device has then, and the list the server is to hold.
internal class RepoMerge(
    val add: List<RepoEntity>,
    val remove: List<String>,
    val here: Set<String>,
    val server: JsonArray,
) {
    val changesHere: Boolean get() = add.isNotEmpty() || remove.isNotEmpty()
}

// Joins the repos of this device and the server by what each had when they last agreed. One that is gone from a side since then was removed there, and so it goes from the other. With nothing agreed on yet both are joined and nothing is taken as removed, but for the official repo, which the app adds to every new profile by itself.
internal fun mergeRepos(local: List<RepoEntity>, server: ServerRepos, agreed: Set<String>?, now: Long): RepoMerge {
    val mine = local.associateBy { it.url }
    val items = server.items.toMutableMap()
    val removed = server.removed.toMutableMap()
    val add = ArrayList<RepoEntity>()
    val remove = ArrayList<String>()
    for (url in mine.keys + server.items.keys) {
        val own = mine[url]
        val there = server.has(url)
        val goneAt = server.removed[url]
        val before = agreed != null && url in agreed
        when {
            own != null && there -> removed.remove(url)

            own != null && goneAt == null -> items[url] = itemOf(own)

            own != null && goneAt != null -> {
                val follows = if (agreed == null) isOfficialRepo(url) else before && own.addedAt <= goneAt
                if (follows) {
                    remove += url
                } else {
                    // It was added here again, so it counts as added after the removal, whatever the clocks say.
                    items[url] = itemOf(own.copy(addedAt = maxOf(own.addedAt, goneAt + 1)))
                    removed.remove(url)
                }
            }

            there && before -> {
                items.remove(url)
                removed[url] = maxOf(now, server.repo(url)?.addedAt ?: 0L)
            }

            there -> server.repo(url)?.let { add += it }
        }
    }
    val here = mine.keys - remove.toSet() + add.map { it.url }
    return RepoMerge(add, remove, here, ServerRepos(items, removed).list())
}

// The repos this device and the server last agreed on, or null when they never did. An older version of the app kept no list of its own, but it had put in every repo the server held then as long as the sources were synced.
internal fun RowBase.agreedRepos(): Set<String>? =
    repos ?: if (state.sources.isEmpty()) null else extras?.let { ServerRepos.of(it).items.keys }
