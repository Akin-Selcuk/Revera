package com.music.spotui.data.api

import android.util.Log
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Translates lyric fragments in batches through Google's public endpoint. */
object LyricTranslate {
    private const val TAG = "LyricTranslate"

    data class Result(val lines: List<String>, val sourceLanguage: String?)

    fun detectLanguage(lines: List<String>, targetLang: String): String? {
        val sample = lines.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "♪" }
            .take(3)
            .joinToString("\n")
        if (sample.isBlank()) return null
        return translateText(sample, targetLang)?.sourceLanguage
    }

    fun translateLines(lines: List<String>, targetLang: String): Result? {
        val parts = lines.flatMapIndexed { i, line -> parts(i, line) }
        val replacements = mutableMapOf<Part, String>()
        val languages = mutableSetOf<String>()
        for (group in parts.groupBy { it.script }.values) {
            // Refrains need one translation; keep GET URLs bounded even for long lyrics.
            val unique = group.map { it.text }.distinct()
            val translated = mutableMapOf<String, String>()
            val batches = mutableListOf<MutableList<String>>()
            var size = 0
            for (text in unique) {
                val encoded = java.net.URLEncoder.encode(text, "UTF-8").length + 3
                if (batches.isEmpty() || size + encoded > 6000) {
                    batches.add(mutableListOf())
                    size = 0
                }
                batches.last().add(text)
                size += encoded
            }
            for (batch in batches) {
                val reply = translateText(batch.joinToString("\n"), targetLang) ?: return null
                reply.sourceLanguage?.let { languages.add(it) }
                val output = reply.text.trimEnd('\r', '\n').split('\n').map { it.trim() }
                // Never shift translations onto the wrong lyric or silently substitute originals.
                if (output.size != batch.size || output.any { it.isBlank() }) return null
                batch.zip(output).forEach { (source, target) -> translated[source] = target }
            }
            group.forEach { replacements[it] = translated.getValue(it.text) }
        }
        val byLine = parts.groupBy { it.line }
        val output = lines.mapIndexed { i, line ->
            if (line.isBlank() || line.trim() == "♪") ""
            else buildString {
                var cursor = 0
                for (part in byLine[i].orEmpty()) {
                    append(line.substring(cursor, part.start))
                    append(replacements.getValue(part))
                    cursor = part.end
                }
                append(line.substring(cursor))
            }.trim()
        }
        return Result(output, languages.singleOrNull())
    }

    private data class Response(val text: String, val sourceLanguage: String?)
    private data class Part(val line: Int, val start: Int, val end: Int, val script: String, val text: String)

    private fun parts(lineIndex: Int, line: String): List<Part> {
        if (line.isBlank() || line.trim() == "♪") return emptyList()
        val out = mutableListOf<Part>()
        var start = 0
        var script: String? = null
        fun add(end: Int) {
            val raw = line.substring(start, end)
            val text = raw.trim()
            if (text.isNotEmpty()) {
                val leading = raw.length - raw.trimStart().length
                out.add(Part(lineIndex, start + leading, start + leading + text.length, script ?: "COMMON", text))
            }
        }
        var offset = 0
        while (offset < line.length) {
            val cp = line.codePointAt(offset)
            val unicode = Character.UnicodeScript.of(cp)
            val next = when (unicode) {
                Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED -> null
                // Japanese kanji and kana belong in one phrase, as do Korean hanja and hangul.
                Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA,
                Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL -> "CJK"
                else -> unicode.name
            }
            if (next != null && script != null && next != script) {
                add(offset)
                start = offset
            }
            if (next != null) script = next
            offset += Character.charCount(cp)
        }
        add(line.length)
        return out
    }

    /**
     * The target as the translator names it: the app's languages carry regions ("pt-BR", "fr-CA",
     * "zh-TW") it mostly does not take; only Chinese and Portuguese keep theirs.
     */
    internal fun translatorTag(tag: String): String {
        val t = tag.replace('_', '-')
        val lang = t.substringBefore('-').lowercase()
        val region = t.substringAfter('-', "").uppercase()
        return when (lang) {
            "zh" -> if (region == "TW" || region == "HK" || region == "HANT") "zh-TW" else "zh-CN"
            "pt" -> if (region == "PT") "pt-PT" else "pt"
            "in" -> "id"
            else -> lang
        }
    }

    private fun translateText(text: String, targetLang: String): Response? = runCatching {
        com.music.spotui.data.DataSaver.check()
        val q = URLEncoder.encode(text, "UTF-8")
        val tl = URLEncoder.encode(translatorTag(targetLang), "UTF-8")
        val conn = (URL(
            "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$tl&dt=t&q=$q"
        ).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "Mozilla/5.0")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            val responseBody = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONArray(responseBody)
            val chunks = root.optJSONArray(0)
                ?: return null
            val translated = buildString {
                for (i in 0 until chunks.length()) {
                    val piece = chunks.optJSONArray(i)?.optString(0) ?: continue
                    append(piece)
                }
            }.ifBlank { return null }
            Response(translated, root.optString(2).ifBlank { null })
        } finally {
            conn.disconnect()
        }
    }.getOrElse {
        Log.e(TAG, "translate failed", it)
        null
    }
}
