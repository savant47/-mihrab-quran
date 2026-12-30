package com.example.update

/**
 * Formats GitHub release notes into clean Arabic bullet points (`• ...`)
 * by stripping raw Markdown tokens and filtering technical CI/signing boilerplate.
 */
object ReleaseNotesFormatter {

    private val boilerplateSubstrings = listOf(
        "debug.keystore.base64",
        "signing_key.b64",
        "my-upload-key.jks",
        "assemblerelease",
        "sha-256:",
        "sha256:",
        "buildtype",
        "commitsha",
        "assets أدناه",
        "نوع النسخة:",
        "التحميل المباشر:",
        "إصدار رسمي لتطبيق محرابي"
    )

    private val longHexRegex = Regex("\\b[a-fA-F0-9]{24,}\\b")
    private val markdownHeadingRegex = Regex("^#{1,6}\\s*")
    private val bulletPrefixRegex = Regex("^[-*•]+\\s*")
    private val inlineCodeRegex = Regex("`([^`]*)`")
    private val boldRegex = Regex("\\*\\*(.*?)\\*\\*")
    private val italicRegex = Regex("(?<!\\*)\\*(?!\\*)([^*]+)(?<!\\*)\\*(?!\\*)")
    private val whitespaceRegex = Regex("\\s{2,}")

    fun formatToBullets(rawNotes: String?): List<String> {
        if (rawNotes.isNullOrBlank()) return emptyList()

        val result = ArrayList<String>()
        val lines = rawNotes.replace("\r\n", "\n").split('\n')

        for (rawLine in lines) {
            var line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("```") || line == "---" || line == "***") continue

            // Skip technical headings like "### ✨ الجديد في هذا الإصدار"
            if (line.startsWith("#")) {
                val headingClean = line.replace(markdownHeadingRegex, "").trim()
                val lowerHeading = headingClean.lowercase()
                if (lowerHeading.contains("الجديد في هذا الإصدار") ||
                    lowerHeading.contains("إصدار رسمي") ||
                    lowerHeading.contains("release")
                ) {
                    continue
                }
                line = headingClean
            }

            val lowerLine = line.lowercase()
            if (boilerplateSubstrings.any { lowerLine.contains(it) }) continue
            if (longHexRegex.containsMatchIn(line)) continue

            line = line
                .replace(bulletPrefixRegex, "")
                .replace(boldRegex, "$1")
                .replace(italicRegex, "$1")
                .replace(inlineCodeRegex, "$1")
                .replace(whitespaceRegex, " ")
                .trim()

            if (line.isEmpty()) continue
            if (!result.contains(line)) {
                result.add(line)
            }
        }
        return result
    }

    fun formatAsDisplayText(rawNotes: String?): String {
        val bullets = formatToBullets(rawNotes)
        return bullets.joinToString("\n") { "• $it" }
    }
}
