package com.vyshnav.gallery.util

import com.vyshnav.gallery.data.LibraryIndex
import com.vyshnav.gallery.data.LibraryInsights
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.isScreenshot
import java.time.LocalDate
import java.time.ZoneId

/**
 * Understands searches like "june 2025", "blue", "screenshots", "videos last week",
 * "favorites 2024" or plain file and album names. Every part must match.
 */
class SearchQuery private constructor(
    private val words: List<String>,
    private val video: Boolean?,
    private val screenshot: Boolean,
    private val favorite: Boolean,
    private val gif: Boolean,
    private val large: Boolean,
    private val color: String?,
    private val year: Int?,
    private val month: Int?,
    private val from: LocalDate?,
    private val to: LocalDate?,
) {
    fun matches(item: MediaItem, insights: LibraryInsights): Boolean {
        if (video != null && item.isVideo != video) return false
        if (screenshot && !item.isScreenshot()) return false
        if (favorite && !item.isFavorite) return false
        if (gif && item.mimeType != "image/gif") return false
        if (large && item.size < 20L * 1024 * 1024) return false
        if (color != null && insights.colorOf[item.id] != color) return false
        if (year != null || month != null || from != null) {
            val d = toLocalDate(item.dateTaken)
            if (year != null && d.year != year) return false
            if (month != null && d.monthValue != month) return false
            if (from != null && d.isBefore(from)) return false
            if (to != null && d.isAfter(to)) return false
        }
        for (w in words) {
            if (!item.name.contains(w, ignoreCase = true) && !item.bucketName.contains(w, ignoreCase = true)) return false
        }
        return true
    }

    companion object {
        private val MONTHS = listOf(
            "january", "february", "march", "april", "may", "june",
            "july", "august", "september", "october", "november", "december",
        )

        fun parse(raw: String): SearchQuery? {
            val text = raw.trim().lowercase()
            if (text.isEmpty()) return null
            val today = LocalDate.now(ZoneId.systemDefault())
            var video: Boolean? = null
            var screenshot = false
            var favorite = false
            var gif = false
            var large = false
            var color: String? = null
            var year: Int? = null
            var month: Int? = null
            var from: LocalDate? = null
            var to: LocalDate? = null
            val words = ArrayList<String>()

            var rest = text
            fun phrase(p: String, action: () -> Unit) {
                if (rest.contains(p)) {
                    action()
                    rest = rest.replace(p, " ")
                }
            }
            phrase("last week") { from = today.minusDays(7); to = today }
            phrase("this week") { from = today.minusDays(today.dayOfWeek.value - 1L); to = today }
            phrase("last month") {
                val m = today.minusMonths(1)
                from = m.withDayOfMonth(1); to = m.withDayOfMonth(m.lengthOfMonth())
            }
            phrase("this month") { from = today.withDayOfMonth(1); to = today }
            phrase("last year") { year = today.year - 1 }
            phrase("this year") { year = today.year }

            for (token in rest.split(Regex("\\s+")).filter { it.isNotBlank() }) {
                when {
                    token in setOf("video", "videos", "clip", "clips") -> video = true
                    token in setOf("photo", "photos", "picture", "pictures", "pic", "pics", "image", "images") -> video = false
                    token.startsWith("screenshot") -> screenshot = true
                    token.startsWith("favorite") || token.startsWith("favourite") || token == "fav" || token == "favs" -> favorite = true
                    token == "gif" || token == "gifs" -> gif = true
                    token == "large" || token == "big" || token == "huge" -> large = true
                    token == "today" -> { from = today; to = today }
                    token == "yesterday" -> { from = today.minusDays(1); to = today.minusDays(1) }
                    token.trimEnd('s') in LibraryIndex.ALL_COLORS -> color = token.trimEnd('s')
                    token == "grey" -> color = "gray"
                    token.length == 4 && token.all { it.isDigit() } && token.toInt() in 1970..2100 -> year = token.toInt()
                    MONTHS.any { it.startsWith(token) && token.length >= 3 } ->
                        month = MONTHS.indexOfFirst { it.startsWith(token) } + 1
                    token in setOf("in", "from", "of", "the", "and", "my", "on") -> {}
                    else -> words += token
                }
            }
            return SearchQuery(words, video, screenshot, favorite, gif, large, color, year, month, from, to)
        }
    }
}
