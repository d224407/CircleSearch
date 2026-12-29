package dev.app.circlesearch

import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Locale

class Label(val box: Rect, val text: String)

// On-device translation of OCR lines into the chosen language
fun translateLines(words: List<Word>, language: String?, onResult: (List<Label>?) -> Unit) {
    val lines = words.groupBy { it.line }.values.map { line ->
        val box = Rect(line.first().box)
        line.forEach { box.union(it.box) }
        Label(box, line.joinToString(" ") { it.text })
    }
    val identifier = LanguageIdentification.getClient()
    identifier.identifyLanguage(lines.joinToString("\n") { it.text })
        .addOnCompleteListener { task ->
            identifier.close()
            val source = if (task.isSuccessful) TranslateLanguage.fromLanguageTag(task.result) else null
            val target = TranslateLanguage.fromLanguageTag(language ?: Locale.getDefault().language)
            if (source == null || target == null || source == target) return@addOnCompleteListener onResult(null)
            val translator = Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build()
            )
            translator.downloadModelIfNeeded()
                .onSuccessTask {
                    val jobs = lines.map { line ->
                        translator.translate(line.text).onSuccessTask { Tasks.forResult(Label(line.box, it)) }
                    }
                    Tasks.whenAllSuccess<Label>(jobs)
                }
                .addOnCompleteListener {
                    onResult(if (it.isSuccessful) it.result else null)
                    translator.close()
                }
        }
}
