package com.sumizuri.app.data.language

import com.sumizuri.app.BuildInfo
import com.sumizuri.app.data.json.text
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import okio.ByteString.Companion.toByteString

// The most a file of a language may weigh. The English words are under a third of a megabyte.
private const val LargestFile = 4L * 1024 * 1024

// The words of a language as they came, and the hash of their file.
class FetchedWords(val text: String, val hash: String)

// The newest release of the translations, which only holds files, and the page where people hand in lines.
object TranslationSite {
    private val http by lazy {
        HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 45_000
            }
        }
    }

    // The page of GitHub a person hands their lines in on. A workflow there makes a pull request of them.
    private val handInPage = BuildInfo.TranslationsUrl.substringBefore("/releases") + "/issues/new?template=lines.yml"

    fun handIn(draft: Draft): HandIn = handInOf(draft, handInPage)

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
}
