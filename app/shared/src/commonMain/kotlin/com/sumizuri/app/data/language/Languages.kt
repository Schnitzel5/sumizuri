package com.sumizuri.app.data.language

import androidx.compose.ui.text.intl.Locale
import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.ui.language.AppLanguage
import com.sumizuri.app.ui.language.TranslatedLanguages
import com.sumizuri.app.ui.language.WordLayer
import com.sumizuri.app.ui.language.Words
import com.sumizuri.app.ui.language.applyAppLanguage
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds

private const val Tag = "languages"

// How long the app waits before it looks for newer words on its own again.
private const val LookEveryMs = 12 * 60 * 60 * 1000L

// The longest a notice waits for the words while the app is still starting.
private val StartWait = 3.seconds

// A language on this device: how many lines its file has, the hash of the file and when it came.
@Serializable
data class SavedLanguage(val code: String, val name: String, val lines: Int, val hash: String, val savedAt: Long)

// A language that can be fetched, as the last look at the list found it.
@Serializable
data class OfferedLanguage(
    val code: String,
    val name: String,
    val lines: Int,
    val hash: String,
    val updatedAt: Long? = null,
)

// What is known about the languages, kept in a small file so it is there with no connection.
@Serializable
data class LanguageBook(
    val saved: List<SavedLanguage> = emptyList(),
    val offered: List<OfferedLanguage> = emptyList(),
    val lookedAt: Long = 0,
    // Whether newer words are fetched without asking.
    val auto: Boolean = true,
    // Whether the lines a person translated show in the app before they are part of it.
    val tryOut: Boolean = false,
    // The languages a person has lines of their own in, by code and name.
    val drafts: Map<String, String> = emptyMap(),
    // How many of those lines somebody else changed as well, by language, and what an update does with them.
    val clashes: Map<String, Int> = emptyMap(),
    val onClash: ClashChoice = ClashChoice.Ask,
    // A made up name of this device for the translation service, so sending again changes the same lines, and the name the person signs with.
    val sender: String = "",
    val by: String = "",
) {
    fun savedIn(code: String): SavedLanguage? = saved.firstOrNull { it.code == code }

    fun offer(code: String): OfferedLanguage? = offered.firstOrNull { it.code == code }

    // Whether there are newer words than the ones here.
    fun hasNewer(code: String): Boolean {
        val offer = offer(code) ?: return false
        return offer.hash.isNotEmpty() && savedIn(code)?.hash != offer.hash
    }

    // The languages the app can be set to now besides the built in ones, by code and name.
    val extra: Map<String, String> get() = (if (tryOut) drafts else emptyMap()) + saved.associate { it.code to it.name }
}

// The languages of the app that are not built in, and newer words for the ones that are. They come from the repo of the translations and are kept in a folder of the whole app, so every profile has them.
object Languages {
    private val files = FileSystem.SYSTEM
    private val json = Json { ignoreUnknownKeys = true }
    private var folder: Path? = null
    private val lock = Mutex()

    private val mutable = MutableStateFlow(LanguageBook())
    val book: StateFlow<LanguageBook> = mutable

    // The languages being fetched now.
    private val fetching = MutableStateFlow(emptySet<String>())
    val busy: StateFlow<Set<String>> = fetching

    // The language the settings ask for, which may not be on this device yet.
    @Volatile
    private var chosen: String? = null

    @Volatile
    private var starting: CompletableDeferred<Unit>? = null

    // Called once when the app starts, before any screen asks for a text.
    fun open(folder: Path) {
        this.folder = folder
        val file = folder / "languages.json"
        mutable.value = runCatching {
            if (files.exists(
                    file,
                )
            ) {
                json.decodeFromString<LanguageBook>(files.read(file) { readUtf8() })
            } else {
                LanguageBook()
            }
        }.getOrElse {
            AppLog.warn(Tag, "the list of languages could not be read, ${it.message}")
            LanguageBook()
        }
    }

    // Says that the words are about to be read, so a notice made meanwhile waits for them.
    fun expect() {
        if (starting == null) starting = CompletableDeferred()
    }

    suspend fun settled() {
        val start = starting ?: return
        if (!start.isCompleted) withTimeoutOrNull(StartWait) { start.await() }
    }

    // The language of the app as the settings have it, given only once its words are ready to show.
    fun followed(saved: Flow<String?>): Flow<AppLanguage> =
        combine(saved.distinctUntilChanged(), book.map { it.extra }.distinctUntilChanged()) { choice, _ -> choice }
            .map { choice -> choice to AppLanguage.fromSaved(choice) }
            .onEach { (choice, language) -> use(choice, language) }
            .map { it.second }
            .flowOn(Dispatchers.Default)

    private suspend fun use(choice: String?, language: AppLanguage) {
        val wanted = choice?.takeIf(::isLanguageCode)
        // Every page of the settings follows the language too, and the words are only read when it changed.
        if (read && wanted == chosen && language.code == shown) return
        chosen = wanted
        applyAppLanguage(language.code)
        reload(language.code)
        read = true
        starting?.complete(Unit)
    }

    // Whether the words were read once since the app started.
    @Volatile
    private var read = false

    // The language the app shows now, by its code.
    @Volatile
    private var shown: String? = null

    private suspend fun reload(code: String? = shown) = lock.withLock {
        shown = code
        val book = mutable.value
        val wanted = code ?: Locale.current.toLanguageTag()
        val here = book.extra.keys + TranslatedLanguages.map { it.first }
        val found = listOf(wanted, wanted.substringBefore('-')).firstOrNull { it in here }
        Words.layer = found?.let { layerOf(it, book) }
    }

    private suspend fun layerOf(code: String, book: LanguageBook): WordLayer? {
        val words = if (book.savedIn(code) != null) read(code)?.words.orEmpty() else emptyMap()
        val own = if (book.tryOut && code in book.drafts) Drafts.read(code)?.words.orEmpty() else emptyMap()
        return (words + own.mapValues { it.value.phrase }).takeIf { it.isNotEmpty() }?.let { WordLayer(code, it) }
    }

    // Reads the words again, after a line of the person changed.
    suspend fun refresh() = reload()

    // The file of a language on this device, or null when there is none.
    suspend fun read(code: String): LanguageFile? = withContext(Dispatchers.Default) {
        val file = fileOf(code) ?: return@withContext null
        runCatching { if (files.exists(file)) readLanguageFile(files.read(file) { readUtf8() }) else null }.getOrNull()
    }

    private fun fileOf(code: String): Path? = folder?.takeIf { isLanguageCode(code) }?.let { it / "$code.json" }

    internal fun draftFolder(): Path? = folder?.let { it / "drafts" }

    internal suspend fun change(edit: (LanguageBook) -> LanguageBook) = lock.withLock {
        val next = edit(mutable.value)
        if (next == mutable.value) return@withLock
        mutable.value = next
        write("languages.json", json.encodeToString(next))
    }

    // Written beside the old file and then put in its place, so a stop in the middle leaves the old one whole.
    internal suspend fun write(name: String, text: String) = withContext(Dispatchers.Default) {
        val file = folder?.div(name.toPath()) ?: return@withContext
        runCatching {
            file.parent?.let(files::createDirectories)
            val part = file.parent!! / "${file.name}.part"
            files.write(part) { writeUtf8(text) }
            files.atomicMove(part, file)
        }.onFailure { AppLog.warn(Tag, "$name could not be written, ${it.message}") }
    }

    suspend fun setAuto(on: Boolean) = change { it.copy(auto = on) }

    // Applies to the lines that already wait too, as a person who picks one side means those as well.
    suspend fun setOnClash(choice: ClashChoice) {
        change { it.copy(onClash = choice) }
        if (choice == ClashChoice.Ask) return
        for (code in mutable.value.clashes.keys) read(code)?.let { Drafts.settle(code, it) }
    }

    // The language the translate page opens with next, when another page asked for one.
    var openNext: String? = null

    suspend fun setTryOut(on: Boolean) {
        change { it.copy(tryOut = on) }
        reload()
    }

    // The name of this device for the service, made the first time lines are sent.
    suspend fun sender(by: String): String {
        change {
            it.copy(
                sender = it.sender.ifEmpty { CryptographyRandom.nextBytes(16).toHexString() },
                by = by.trim(),
            )
        }
        return mutable.value.sender
    }

    // Reads the list of the languages again. False when it could not be reached.
    suspend fun look(): Boolean = guarded("the list of languages could not be read") {
        val list = TranslationSite.list()
        change { book ->
            book.copy(
                offered = list.map { OfferedLanguage(it.code, it.name, it.lines, it.hash, it.updatedAt) },
                lookedAt = nowMillis(),
            )
        }
    }

    // Fetches the words of a language and puts them to use at once when it is the one the app shows.
    suspend fun fetch(code: String): Boolean {
        if (!isLanguageCode(code) || code in fetching.value) return false
        fetching.update { it + code }
        return try {
            guarded("the words of $code could not be fetched") {
                val got = TranslationSite.words(code)
                val file =
                    readLanguageFile(got.text)?.takeIf { it.code == code } ?: error("not a file of this language")
                write("$code.json", got.text)
                change { book ->
                    val now = SavedLanguage(code, file.name, file.words.size, got.hash, nowMillis())
                    book.copy(saved = book.saved.filter { it.code != code } + now)
                }
                Drafts.settle(code, file)
                reload()
            }
        } finally {
            fetching.update { it - code }
        }
    }

    // Takes the words of a language off the device. A built in language goes back to the words the app came with.
    suspend fun remove(code: String) {
        change { book -> book.copy(saved = book.saved.filter { it.code != code }) }
        withContext(Dispatchers.Default) { runCatching { fileOf(code)?.let { files.delete(it, mustExist = false) } } }
        reload()
    }

    // Looks for newer words now and then, and fetches those of the languages in use: the ones on this device, and the one the settings ask for.
    suspend fun updateIfDue() {
        val book = mutable.value
        if (!book.auto || nowMillis() - book.lookedAt < LookEveryMs) return
        updateAll()
    }

    // Looks for newer words of every language in use and fetches them.
    suspend fun updateAll(): Boolean {
        if (!look()) return false
        val now = mutable.value
        val wanted = now.saved.map { it.code } + listOfNotNull(chosen, Words.layer?.code)
        return wanted.distinct().filter(now::hasNewer).all { fetch(it) }
    }

    private suspend fun guarded(problem: String, work: suspend () -> Unit): Boolean = try {
        work()
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        AppLog.warn(Tag, "$problem, ${error.message}")
        false
    }
}
