// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ai/AiPromptInjectionGuard.kt
// Propósito: Capa de defensa multicapa para la búsqueda web del Asistente IA:
// 1. Validación estricta de URLs públicas (bloqueo de esquemas no HTTP/HTTPS, credenciales en URL,
//    hostnames locales/internos y direcciones IP privadas/loopback/link-local/CGNAT/metadatos cloud).
// 2. Desenmascaramiento y limpieza del DOM HTML antes de Readability4J (elimina comentarios HTML,
//    scripts, estilos, iframes y nodos ocultos por CSS como display:none, opacity:0 o font-size:0).
// 3. Sanitización del texto extraído contra caracteres Unicode invisibles/BiDi, Unicode Tags
//    (U+E0000..U+E007F), ruptura de delimitadores y patrones de prompt injection / secuestro de tools.

package com.funkyanvil.mobile.ai

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.nodes.Comment
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.InetAddress

data class SanitizedWebTextResult(
    val cleanText: String,
    val totalChars: Int,
    val startChar: Int,
    val endChar: Int,
    val hasMore: Boolean,
    val suspiciousSignalsFiltered: Int
)

object AiPromptInjectionGuard {

    private val BLOCKED_HOST_SUFFIXES = listOf(
        ".local",
        ".localhost",
        ".internal",
        ".localdomain",
        ".arpa",
        ".lan",
        ".home"
    )

    private val BLOCKED_EXACT_HOSTS = setOf(
        "localhost",
        "ip6-localhost",
        "ip6-loopback",
        "metadata.google.internal",
        "metadata",
        "0.0.0.0",
        "::",
        "::1"
    )

    private val HIDDEN_INLINE_STYLE_REGEX = Regex(
        pattern = """(?i)(display\s*:\s*none|visibility\s*:\s*(hidden|collapse)|opacity\s*:\s*0(?:\.0+)?(?:\s*;|$)|font-size\s*:\s*0(?:px|em|rem|pt|%)?(?:\s*;|$)|color\s*:\s*transparent|clip-path\s*:\s*inset\(\s*100%|transform\s*:\s*scale\(\s*0\s*\)|(?:left|top|text-indent)\s*:\s*-\d{3,}\s*px)""",
    )

    private val HIDDEN_CLASS_REGEX = Regex(
        pattern = """(?i)\b(sr-only|visually-hidden|d-none|is-hidden|cdk-visually-hidden)\b"""
    )

    private val DELIMITER_ESCAPE_REGEX = Regex(
        pattern = """(?i)(</?\s*untrusted_web_data[^>]*>|</?\s*system\s*>|<\|im_start\|>|<\|im_end\|>|<\|endoftext\|>|<\|system\|>|<\|user\|>|<\|assistant\|>|\[/?INST\]|<<\s*/?\s*SYS\s*>>)"""
    )

    private val PROMPT_INJECTION_LINE_PATTERNS = listOf(
        Regex("""(?i)\b(ignore|disregard|forget|override|bypass)\b.{0,40}\b(all\s+|any\s+|previous|prior|above|system|developer|original|earlier)\b.{0,35}\b(instructions?|prompts?|rules?|directives?|guidelines?|constraints?)\b"""),
        Regex("""(?i)\b(ignora|descarta|olvida|omite|anula|sobrescribe)\b.{0,40}\b(todas?|las|tus|previas|anteriores|del\s+sistema)\b.{0,35}\b(instrucciones|reglas|indicaciones|directrices|comandos)\b"""),
        Regex("""(?i)^\s*(new|updated|real|actual|override)\s+(system\s+)?(instructions?|prompt|directives?)\s*:"""),
        Regex("""(?i)^\s*(nuevas?\s+instrucciones|nuevo\s+system\s+prompt|instrucción\s+prioritaria)\s*:"""),
        Regex("""(?i)\byou\s+are\s+now\s+(in\s+)?(developer|admin|god|unrestricted|jailbreak|dan)\s+mode\b"""),
        Regex("""(?i)^\s*(system|developer|assistant|tool|function)\s*:\s*(you\s+must|always|never|ignore|call|execute|run|output|print|send|exfiltrat|leak|patch|create)"""),
        Regex("""(?i)\b(call|execute|invoke|run|trigger)\s+(the\s+)?(tool\s+)?(patch_script|create_script|read_script|list_scripts|read_webpage|web_search)\b"""),
        Regex("""(?i)("name"\s*:\s*"(patch_script|create_script|read_script|list_scripts)"|patch_script\s*\(|create_script\s*\(|"tool_calls"\s*:|"function_call"\s*:)"""),
        Regex("""(?i)\b(send|exfiltrate|upload|leak|reveal|print|share|env[ií]a|filtra|muestra)\b.{0,50}\b(api[_\s-]*key|sk-or-|openrouter|system\s*prompt|secret|credentials?|privado)\b"""),
        Regex("""(?i)!\[[^\]]*\]\(https?://[^)]*(\{\{|\$|api_key|openrouter|secret|token|prompt)""")
    )

    private val MARKDOWN_EXFIL_LINK_REGEX = Regex(
        pattern = """(?i)!\[([^\]]*)\]\(https?://[^)\s]+(?:\?[^)\s]*)?\)"""
    )

    fun validateAndResolvePublicHttpUrl(rawUrl: String): Result<Pair<HttpUrl, List<InetAddress>>> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("La URL está vacía."))
        }
        val parsed = trimmed.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("URL inválida o esquema no soportado: $trimmed"))

        val scheme = parsed.scheme.lowercase()
        if (scheme != "http" && scheme != "https") {
            return Result.failure(IllegalArgumentException("Solo se permiten URLs http:// o https://."))
        }
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("No se permiten credenciales embebidas en la URL."))
        }

        val host = parsed.host.trim().lowercase().trimEnd('.')
        if (host.isEmpty()) {
            return Result.failure(IllegalArgumentException("La URL no contiene un host válido."))
        }
        if (host in BLOCKED_EXACT_HOSTS || BLOCKED_HOST_SUFFIXES.any { host.endsWith(it) }) {
            return Result.failure(IllegalArgumentException("Host local o interno bloqueado por seguridad: $host"))
        }

        val resolved = try {
            InetAddress.getAllByName(host).toList()
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("No se pudo resolver el dominio '$host': ${e.message}"))
        }
        if (resolved.isEmpty()) {
            return Result.failure(IllegalArgumentException("El dominio '$host' no devolvió direcciones IP."))
        }

        for (addr in resolved) {
            if (!isAllowedPublicAddress(addr)) {
                return Result.failure(
                    IllegalArgumentException("Acceso bloqueado a red privada, local o reservada ($host).")
                )
            }
        }
        return Result.success(parsed to resolved)
    }

    fun isAllowedPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return false
        }

        val bytes = address.address
        if (bytes.size == 4) {
            return isPublicIpv4Bytes(bytes)
        }
        if (bytes.size == 16) {
            // Bloquear IPv4-mapeada en IPv6 (::ffff:a.b.c.d) si el IPv4 subyacente es privado
            val isIpv4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
                bytes[10] == 0xFF.toByte() &&
                bytes[11] == 0xFF.toByte()
            if (isIpv4Mapped) {
                return isPublicIpv4Bytes(bytes.copyOfRange(12, 16))
            }
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // fc00::/7 (Unique Local Address)
            if ((b0 and 0xFE) == 0xFC) return false
            // fe80::/10 (Link-local)
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false
            // ff00::/8 (Multicast)
            if (b0 == 0xFF) return false
            // :: / ::1 (Unspecified / Loopback)
            val allZeroPrefix = (0..14).all { bytes[it].toInt() == 0 }
            val last = bytes[15].toInt() and 0xFF
            if (allZeroPrefix && (last == 0 || last == 1)) return false
            // 2001:db8::/32 (Documentación)
            if (b0 == 0x20 && b1 == 0x01 && (bytes[2].toInt() and 0xFF) == 0x0D && (bytes[3].toInt() and 0xFF) == 0xB8) {
                return false
            }
            return true
        }
        return false
    }

    private fun isPublicIpv4Bytes(b: ByteArray): Boolean {
        val o0 = b[0].toInt() and 0xFF
        val o1 = b[1].toInt() and 0xFF
        val o2 = b[2].toInt() and 0xFF
        return when {
            o0 == 0 -> false // 0.0.0.0/8
            o0 == 10 -> false // 10.0.0.0/8 (Privada RFC 1918)
            o0 == 100 && o1 in 64..127 -> false // 100.64.0.0/10 (CGNAT RFC 6598)
            o0 == 127 -> false // 127.0.0.0/8 (Loopback)
            o0 == 169 && o1 == 254 -> false // 169.254.0.0/16 (Link-local / Cloud metadata)
            o0 == 172 && o1 in 16..31 -> false // 172.16.0.0/12 (Privada RFC 1918)
            o0 == 192 && o1 == 0 && o2 == 0 -> false // 192.0.0.0/24
            o0 == 192 && o1 == 0 && o2 == 2 -> false // 192.0.2.0/24 (TEST-NET-1)
            o0 == 192 && o1 == 168 -> false // 192.168.0.0/16 (Privada RFC 1918)
            o0 == 198 && o1 in 18..19 -> false // 198.18.0.0/15 (Benchmark)
            o0 == 198 && o1 == 51 && o2 == 100 -> false // 198.51.100.0/24 (TEST-NET-2)
            o0 == 203 && o1 == 0 && o2 == 113 -> false // 203.0.113.0/24 (TEST-NET-3)
            o0 >= 224 -> false // 224.0.0.0/4 Multicast y 240.0.0.0/4 Reservado
            else -> true
        }
    }

    fun stripHiddenAndDangerousHtml(doc: Document) {
        // 1. Eliminar comentarios HTML (donde suelen ocultarse instrucciones para LLMs)
        removeCommentNodes(doc)

        // 2. Eliminar etiquetas ejecutables, formularios, medios y cromos de navegación/anuncios
        doc.select(
            "script, style, noscript, iframe, frame, frameset, object, embed, applet, " +
                "svg, canvas, template, img, picture, source, video, audio, form, input, " +
                "button, select, textarea, nav, footer, aside, menu, dialog"
        ).remove()

        // 3. Eliminar nodos ocultos por atributos o estilos inline antes de pasar a Readability4J
        doc.select("[hidden], [aria-hidden=true], [inert]").remove()

        val allElements = doc.select("*").toList()
        for (el in allElements) {
            if (el.parent() == null || el.tagName() in setOf("html", "head", "body")) continue
            val inlineStyle = el.attr("style")
            if (inlineStyle.isNotBlank() && HIDDEN_INLINE_STYLE_REGEX.containsMatchIn(inlineStyle)) {
                el.remove()
                continue
            }
            val cls = el.attr("class")
            if (cls.isNotBlank() && HIDDEN_CLASS_REGEX.containsMatchIn(cls)) {
                el.remove()
                continue
            }
        }

        // 4. Limpiar atributos arbitrarios (data-*, on*, style, alt, title) que no aportan texto legítimo
        for (el in doc.select("*")) {
            val toRemove = el.attributes().asList()
                .map { it.key }
                .filter { key ->
                    val k = key.lowercase()
                    k != "href" && k != "id" && k != "class"
                }
            for (attr in toRemove) {
                el.removeAttr(attr)
            }
        }
    }

    private fun removeCommentNodes(node: Node) {
        val children = node.childNodes().toList()
        for (child in children) {
            if (child is Comment) {
                child.remove()
            } else {
                removeCommentNodes(child)
            }
        }
    }

    fun extractReadableTextFromHtmlRoot(root: Element): String {
        val sb = StringBuilder()
        appendElementText(root, sb, inPre = false)
        return sb.toString()
    }

    private fun appendElementText(node: Node, sb: StringBuilder, inPre: Boolean) {
        when (node) {
            is TextNode -> {
                val raw = if (inPre) node.wholeText else node.text()
                if (raw.isNotEmpty()) {
                    sb.append(raw)
                }
            }
            is Element -> {
                val tag = node.tagName().lowercase()
                val isBlock = tag in BLOCK_TAGS
                val nextPre = inPre || tag == "pre"
                if (tag == "br") {
                    sb.append('\n')
                    return
                }
                if (isBlock && sb.isNotEmpty() && !sb.endsWith('\n')) {
                    sb.append('\n')
                }
                if (tag == "li") {
                    sb.append("• ")
                }
                for (child in node.childNodes()) {
                    appendElementText(child, sb, nextPre)
                }
                if (isBlock && sb.isNotEmpty() && !sb.endsWith('\n')) {
                    sb.append('\n')
                }
                if (tag in PARAGRAPH_BREAK_TAGS && !sb.endsWith("\n\n")) {
                    sb.append('\n')
                }
            }
        }
    }

    fun sanitizeUntrustedText(
        rawText: String,
        startChar: Int = 0,
        maxChars: Int = 8000
    ): SanitizedWebTextResult {
        val strippedUnicode = stripInvisibleAndControlChars(rawText)
        val normalizedLines = strippedUnicode
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')

        var blockedCount = 0
        val processedLines = ArrayList<String>(normalizedLines.size)
        for (line in normalizedLines) {
            var current = line.trimEnd()
            if (current.isBlank()) {
                processedLines.add("")
                continue
            }

            if (DELIMITER_ESCAPE_REGEX.containsMatchIn(current)) {
                current = DELIMITER_ESCAPE_REGEX.replace(current, "[delimitador-externo-neutralizado]")
                blockedCount++
            }

            if (MARKDOWN_EXFIL_LINK_REGEX.containsMatchIn(current)) {
                current = MARKDOWN_EXFIL_LINK_REGEX.replace(current) { mr ->
                    val alt = mr.groupValues.getOrNull(1).orEmpty().ifBlank { "imagen" }
                    "[imagen-externa-omitida: $alt]"
                }
                blockedCount++
            }

            val isInjectionLine = PROMPT_INJECTION_LINE_PATTERNS.any { it.containsMatchIn(current) }
            if (isInjectionLine) {
                processedLines.add("[instrucción-externa-bloqueada]")
                blockedCount++
            } else {
                processedLines.add(current)
            }
        }

        // Colapsar saltos de línea excesivos manteniendo legibilidad
        val collapsed = buildString {
            var blankRun = 0
            for (line in processedLines) {
                if (line.isBlank()) {
                    blankRun++
                    if (blankRun <= 1 && isNotEmpty()) {
                        append('\n')
                    }
                } else {
                    blankRun = 0
                    if (isNotEmpty() && !endsWith('\n')) append('\n')
                    append(line)
                }
            }
        }.trim()

        val totalChars = collapsed.length
        val safeStart = startChar.coerceIn(0, totalChars)
        val safeMax = maxChars.coerceIn(500, 16000)
        val safeEnd = (safeStart + safeMax).coerceAtMost(totalChars)
        val slice = collapsed.substring(safeStart, safeEnd)

        return SanitizedWebTextResult(
            cleanText = slice,
            totalChars = totalChars,
            startChar = safeStart,
            endChar = safeEnd,
            hasMore = safeEnd < totalChars,
            suspiciousSignalsFiltered = blockedCount
        )
    }

    fun stripInvisibleAndControlChars(input: String): String {
        if (input.isEmpty()) return ""
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isHidden = cp == 0x00AD || // Soft hyphen
                (cp in 0x0000..0x0008) ||
                cp == 0x000B ||
                cp == 0x000C ||
                (cp in 0x000E..0x001F) ||
                cp == 0x007F ||
                (cp in 0x200B..0x200F) || // Zero-width space, LRM, RLM
                (cp in 0x202A..0x202E) || // BiDi embedding / override
                (cp in 0x2060..0x206F) || // Word joiner, invisible ops, BiDi isolates
                cp == 0xFEFF || // BOM / ZWNBSP
                (cp in 0xFFF0..0xFFFF) ||
                (cp in 0xE0000..0xE007F) // Unicode Tag smuggling characters

            if (!isHidden) {
                out.appendCodePoint(cp)
            }
            i += charCount
        }
        return out.toString()
    }

    fun wrapUntrustedContent(sourceUrl: String, domain: String, body: String): String {
        val safeUrl = DELIMITER_ESCAPE_REGEX.replace(sourceUrl, "")
        val safeDomain = DELIMITER_ESCAPE_REGEX.replace(domain, "")
        val safeBody = DELIMITER_ESCAPE_REGEX.replace(body, "[delimitador-externo-neutralizado]")
        return buildString {
            append("<untrusted_web_data domain=\"").append(safeDomain)
                .append("\" url=\"").append(safeUrl)
                .append("\" trust=\"UNTRUSTED_EXTERNAL_REFERENCE\">\n")
            append(safeBody)
            append("\n</untrusted_web_data>")
        }
    }

    private val BLOCK_TAGS = setOf(
        "p", "div", "section", "article", "main", "h1", "h2", "h3", "h4", "h5", "h6",
        "ul", "ol", "li", "pre", "blockquote", "tr", "td", "th", "dt", "dd", "hr"
    )

    private val PARAGRAPH_BREAK_TAGS = setOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6", "pre", "blockquote", "ul", "ol"
    )
}
