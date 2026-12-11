package com.knotes.shots

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** File names and note lines for screenshots — the same tokens as the recorder's file names. */
object ShotNames {
    private val UNSAFE = Regex("""[~/\\:*?"<>|\x00-\x1F]""")

    /** `{stamp}` 2026_12_11-074103 · `{date}` · `{time}` · `{n}` number in the session · `{session}` its name. */
    fun fileStem(template: String, atMillis: Long, index: Int, sessionLabel: String): String {
        val d = Date(atMillis)
        fun f(p: String) = SimpleDateFormat(p, Locale.US).format(d)
        val label = sessionLabel.trim().replace(Regex("""\s+"""), "-").replace(UNSAFE, "").take(40).ifBlank { "shot" }
        val out = template.ifBlank { ShotSettings.DEFAULT_TEMPLATE }
            .replace("{stamp}", f("yyyy_MM_dd-HHmmss"))
            .replace("{date}", f("yyyy-MM-dd"))
            .replace("{time}", f("HH-mm-ss"))
            .replace("{n}", index.toString().padStart(2, '0'))
            .replace("{session}", label)
            .replace(UNSAFE, "")
            .trim().trim('.')
        return out.ifBlank { f("yyyy_MM_dd-HHmmss") + "_" + index.toString().padStart(2, '0') }
    }

    fun link(companionName: String, fileName: String): String {
        val target = "$companionName/$fileName"
        return if (target.any { it.isWhitespace() }) "<$target>" else target
    }

    /** `- 07:41:03 ![name](companion/name)` — an embed, so the note shows the image where it can. */
    fun entryLine(atMillis: Long, companionName: String, fileName: String): String {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(atMillis))
        return "- $time ![$fileName](${link(companionName, fileName)})"
    }
}

/**
 * Keeps a note's links right when a file in its companion folder is renamed (a label added in the
 * annotator): `[old](companion/old)`, `![old](<companion/old>)` and the `%20` spelling all follow.
 */
object CompanionLinks {
    fun rewrite(text: String, companionName: String, oldName: String, newName: String): String {
        if (oldName == newName) return text
        val newLink = ShotNames.link(companionName, newName)
        var out = text
        val olds = linkedSetOf("$companionName/$oldName", "$companionName/$oldName".replace(" ", "%20"))
        for (o in olds) {
            out = out.replace("](<$o>)", "]($newLink)").replace("]($o)", "]($newLink)")
        }
        return out.replace("[$oldName]($newLink)", "[$newName]($newLink)")
    }

    /** Applies [rewrite] to the note that owns [old]'s folder, if [old] sits in a companion folder. */
    fun followRename(old: File, new: File) {
        val dir = old.parentFile ?: return
        if (!dir.name.endsWith(com.knotes.COMPANION_SUFFIX) || old.name == new.name) return
        val note = File(dir.parentFile, dir.name.removeSuffix(com.knotes.COMPANION_SUFFIX) + ".md")
        if (!note.isFile) return
        runCatching {
            val text = note.readText()
            val updated = rewrite(text, dir.name, old.name, new.name)
            if (updated != text) note.writeText(updated)
        }
    }
}
