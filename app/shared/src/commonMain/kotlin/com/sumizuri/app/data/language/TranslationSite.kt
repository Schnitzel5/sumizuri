package com.sumizuri.app.data.language

import com.sumizuri.app.BuildInfo
import com.sumizuri.app.data.json.int
import com.sumizuri.app.data.json.text
import com.sumizuri.app.data.json.textOrNull
import com.sumizuri.app.data.text.nowMillis
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okio.ByteString.Companion.toByteString

// The most a file of a language may weigh. The English words are under a third of a megabyte.
private const val LargestFile = 4L * 1024 * 1024

// Why lines could not be sent, in the words of the service.
class SendRefused(val reason: String?, val tooMany: Boolean) : Exception(reason ?: "refused")

// The words of a language as they came, and the hash of their file.
class FetchedWords(val text: String, val hash: String)

// The newest release of the translations, which only holds files, and the small service that takes lines people send and opens them for review.
object TranslationSite {
    private val http by lazy {
        HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 45_000
            }
        }
    }

    // Whether this build knows a service to send lines to. Without one they are saved as a file.
    val canSend: Boolean get() = BuildInfo.TranslateService.isNotBlank()

    suspend fun list(): List<LanguageEntry> = readLanguageList(bytes("index.json").decodeToString())

    suspend fun words(code: String): FetchedWords {
        val bytes = bytes("$code.json")
        return FetchedWords(bytes.decodeToString(), bytes.toByteString().sha256().hex())
    }

    private suspend fun bytes(path: String): ByteArray {
        val answer = http.get("${BuildInfo.TranslationsUrl}/$path")
        if (!answer.status.isSuccess()) error("$path answered ${answer.status.value}")
        if ((answer.contentLength() ?: 0) > LargestFile) error("$path is too large")
        return answer.bodyAsBytes().also { if (it.size > LargestFile) error("$path is too large") }
    }

    // The lines of a language other people sent that still wait to be looked at.
    suspend fun waiting(code: String): Map<String, Phrase> {
        if (!canSend) return emptyMap()
        val answer = http.get("${BuildInfo.TranslateService}/waiting/$code")
        if (!answer.status.isSuccess()) error("the waiting lines answered ${answer.status.value}")
        return phrasesOf(LanguageJson.parseToJsonElement(answer.bodyAsText()).jsonObject["words"])
    }

    // Sends the lines of a person for review. Sending again changes what still waits, as the sender is the same.
    suspend fun send(draft: Draft, sender: String, by: String, note: String): SentLines {
        val body = buildJsonObject {
            put("language", draft.code)
            put("name", draft.name)
            put("sender", sender)
            put("by", by.trim())
            put("note", note.trim())
            put("app", BuildInfo.Version)
            put("words", JsonObject(draft.words.mapValues { phraseJson(it.value.phrase) }))
            put("from", JsonObject(draft.words.mapValues { JsonPrimitive(it.value.from) }))
        }
        val answer = http.post("${BuildInfo.TranslateService}/send") {
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        val said = answer.fields()
        if (!answer.status.isSuccess()) throw SendRefused(said?.textOrNull("error"), answer.status.value == 429)
        val got = said ?: error("the service gave no answer")
        return SentLines(got.int("number") ?: 0, got.text("url"), nowMillis(), got.int("lines") ?: 0)
    }

    private suspend fun HttpResponse.fields(): JsonObject? =
        runCatching { LanguageJson.parseToJsonElement(bodyAsText()).jsonObject }.getOrNull()
}
