package com.aura.player

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}

object LyricTranslator {
    val languages = listOf(
        "ar" to "Arabic",
        "en" to "English",
        "fr" to "French",
        "es" to "Spanish",
        "de" to "German",
        "tr" to "Turkish"
    )

    fun detectSource(lines: List<String>): String {
        var arabic = 0
        var letters = 0
        for (l in lines) {
            for (ch in l) {
                if (ch.isLetter()) {
                    letters++
                    if (ch.code in 0x0600..0x06FF) arabic++
                }
            }
        }
        return if (letters > 0 && arabic * 2 > letters) "ar" else "en"
    }

    suspend fun translate(lines: List<String>, source: String, target: String): List<String>? {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(source)
            .setTargetLanguage(target)
            .build()
        val translator = Translation.getClient(options)
        return try {
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).awaitResult()
            val out = ArrayList<String>(lines.size)
            for (l in lines) {
                if (l.isBlank()) {
                    out.add("")
                } else {
                    out.add(translator.translate(l).awaitResult().replace("\n", " "))
                }
            }
            out
        } catch (e: Exception) {
            null
        } finally {
            translator.close()
        }
    }
}

// END OF FILE
