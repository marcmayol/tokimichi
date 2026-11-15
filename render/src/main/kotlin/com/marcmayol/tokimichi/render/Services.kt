package com.marcmayol.tokimichi.render

import com.marcmayol.tokimichi.montage.MontageJson
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build()

/** Lo que ha gastado la IA, para medir el coste de cada película. */
class Usage {
    var calls = 0
    var inputTokens = 0
    var outputTokens = 0
}

/**
 * Escribe guiones con Claude. La clave va en ANTHROPIC_API_KEY; sin ella no hay IA y se usa
 * directamente el montaje de reserva.
 */
class ClaudeWriter(private val key: String, private val model: String, val usage: Usage = Usage()) {
    suspend fun write(prompt: String): String {
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", 8000)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                })
            })
        }.toString()
        val request = HttpRequest.newBuilder(URI("https://api.anthropic.com/v1/messages"))
            .timeout(Duration.ofMinutes(3))
            .header("x-api-key", key)
            .header("anthropic-version", "2023-06-01")
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200) { "La IA respondió ${response.statusCode()}: ${response.body().take(300)}" }
        val json = MontageJson.parseToJsonElement(response.body()).jsonObject
        usage.calls++
        json["usage"]?.jsonObject?.let { u ->
            usage.inputTokens += u["input_tokens"]?.jsonPrimitive?.intOrNull ?: 0
            usage.outputTokens += u["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0
        }
        return json["content"]!!.jsonArray.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }
    }

    companion object {
        fun fromEnvironment(): ClaudeWriter? = System.getenv("ANTHROPIC_API_KEY")?.takeIf { it.isNotBlank() }?.let {
            ClaudeWriter(it, System.getenv("TOKIMICHI_MODELO") ?: "claude-sonnet-5-5")
        }
    }
}

/** Quien genera la música. Se puede cambiar de proveedor sin tocar el resto. */
interface MusicProvider {
    val name: String

    /** Escribe en [out] una pieza de [seconds] segundos. */
    fun compose(prompt: String, seconds: Double, out: File)
}

/**
 * La API de música de ElevenLabs, con licencia comercial. La clave va en ELEVENLABS_API_KEY.
 * Sin probar todavía con una clave real.
 */
class ElevenLabsMusic(private val key: String) : MusicProvider {
    override val name = "ElevenLabs"

    override fun compose(prompt: String, seconds: Double, out: File) {
        val body = buildJsonObject {
            put("prompt", JsonPrimitive(prompt))
            put("music_length_ms", (seconds * 1000).toLong().coerceIn(10_000, 300_000))
        }.toString()
        val request = HttpRequest.newBuilder(URI("https://api.elevenlabs.io/v1/music?output_format=mp3_44100_128"))
            .timeout(Duration.ofMinutes(5))
            .header("xi-api-key", key)
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofByteArray())
        check(response.statusCode() == 200) { "La música respondió ${response.statusCode()}: ${String(response.body()).take(300)}" }
        out.writeBytes(response.body())
    }

    companion object {
        fun fromEnvironment(): ElevenLabsMusic? = System.getenv("ELEVENLABS_API_KEY")?.takeIf { it.isNotBlank() }?.let(::ElevenLabsMusic)
    }
}

/** Un audio que ya tienes, en TOKIMICHI_MUSICA: para probar el montaje del sonido sin gastar en música. */
class LocalMusic(private val file: File) : MusicProvider {
    override val name = "archivo local"

    override fun compose(prompt: String, seconds: Double, out: File) {
        file.copyTo(out, overwrite = true)
    }

    companion object {
        fun fromEnvironment(): LocalMusic? = System.getenv("TOKIMICHI_MUSICA")?.let(::File)?.takeIf { it.isFile }?.let(::LocalMusic)
    }
}
