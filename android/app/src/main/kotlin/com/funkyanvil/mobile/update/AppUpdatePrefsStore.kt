// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/update/AppUpdatePrefsStore.kt
// Propósito: Persiste en `SharedPreferences` qué versión del `CHANGELOG.md` ya vio el usuario
// en su teléfono y lee/analiza `CHANGELOG.md` empaquetado en `assets/` para mostrar el cartel de
// novedades exclusivamente en el primer inicio de cada nueva versión.

package com.funkyanvil.mobile.update

import android.content.Context

class AppUpdatePrefsStore(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun shouldShowChangelogForVersion(versionName: String): Boolean {
        val lastSeen = prefs.getString(KEY_LAST_SEEN_CHANGELOG_VERSION, null)
        return !lastSeen.equals(versionName.trim(), ignoreCase = true)
    }

    fun markChangelogSeen(versionName: String) {
        prefs.edit().putString(KEY_LAST_SEEN_CHANGELOG_VERSION, versionName.trim()).apply()
    }

    fun loadChangelogMarkdown(): String {
        return try {
            context.assets.open("CHANGELOG.md").bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            ""
        }
    }

    companion object {
        private const val PREFS_NAME = "funkyanvil_update_prefs"
        private const val KEY_LAST_SEEN_CHANGELOG_VERSION = "last_seen_changelog_version"

        fun parseChangelogSections(markdown: String): List<ChangelogSection> {
            if (markdown.isBlank()) return emptyList()
            val sections = mutableListOf<ChangelogSection>()
            var currentTitle = "Novedades"
            val currentItems = mutableListOf<String>()

            fun flushCurrent() {
                if (currentItems.isNotEmpty()) {
                    sections.add(ChangelogSection(title = currentTitle, items = currentItems.toList()))
                    currentItems.clear()
                }
            }

            markdown.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                when {
                    line.startsWith("### ") -> {
                        flushCurrent()
                        currentTitle = line.removePrefix("### ").trim()
                    }
                    line.startsWith("## ") -> {
                        flushCurrent()
                        currentTitle = line.removePrefix("## ").trim()
                    }
                    line.startsWith("- ") || line.startsWith("* ") -> {
                        val cleaned = line.substring(2)
                            .replace("**", "")
                            .replace("`", "")
                            .trim()
                        if (cleaned.isNotEmpty()) {
                            currentItems.add(cleaned)
                        }
                    }
                    line.startsWith("  - ") -> {
                        val cleaned = line.removePrefix("  - ")
                            .replace("**", "")
                            .replace("`", "")
                            .trim()
                        if (cleaned.isNotEmpty()) {
                            currentItems.add("• $cleaned")
                        }
                    }
                }
            }
            flushCurrent()
            return sections
        }
    }
}
