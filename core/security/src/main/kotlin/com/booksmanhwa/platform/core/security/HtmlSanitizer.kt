package com.booksmanhwa.platform.core.security

import org.jsoup.Jsoup
import org.jsoup.safety.Safelist

/**
 * Sanitizes untrusted chapter or description HTML before rendering in reader views.
 * Preserves semantic reading markup and Arabic RTL direction attributes (`dir`, `lang`)
 * while stripping scripts, iframes, styles, event handlers, and non-HTTPS links.
 */
object HtmlSanitizer {
    private val readingSafelist: Safelist = Safelist.none()
        .addTags(
            "p", "br", "hr", "div", "span",
            "h1", "h2", "h3", "h4", "h5", "h6",
            "em", "i", "strong", "b", "u", "s", "sub", "sup",
            "blockquote", "pre", "code",
            "ul", "ol", "li",
            "a"
        )
        .addAttributes(":all", "dir", "lang")
        .addAttributes("a", "href")
        .addProtocols("a", "href", "https")

    fun sanitize(rawHtml: String, baseUri: String = ""): String {
        val cleaned = Jsoup.clean(rawHtml, baseUri, readingSafelist)
        return cleaned
    }

    fun toPlainText(rawHtml: String): String {
        val doc = Jsoup.parse(sanitize(rawHtml))
        doc.select("br").append("\\n")
        doc.select("p, div, h1, h2, h3, h4, h5, h6, li, blockquote, hr").prepend("\\n\\n")
        return doc.text()
            .replace("\\n", "\n")
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
