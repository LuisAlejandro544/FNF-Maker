// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ai/AiWebSearchClient.kt
// Propósito: Motor de búsqueda web (DuckDuckGo HTML / endpoint modificado opcional) y lector limpio
// de páginas web para el Asistente IA. Usa OkHttp sin cookies ni credenciales con validación anti-SSRF
// en DNS y redirecciones, Jsoup para extraer resultados (filtrando anuncios `/y.js`) y Readability4J
// para limpiar anuncios/menús/scripts dejando texto técnico puro protegido contra prompt injection.

package com.funkyanvil.mobile.ai

import net.dankito.readability4j.extended.Readability4JExtended
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.URLDecoder
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

const val DEFAULT_DUCKDUCKGO_HTML_ENDPOINT = "https://html.duckduckgo.com/html/"
private const val FALLBACK_DUCKDUCKGO_LITE_ENDPOINT = "https://lite.duckduckgo.com/lite/"
private const val MAX_WEB_BODY_BYTES = 1_572_864 // 1.5 MiB máx. por respuesta web
private const val MAX_REDIRECT_HOPS = 5

data class WebSearchResultItem(
    val rank: Int,
    val title: String,
    val url: String,
    val domain: String,
    val snippet: String
)

data class WebSearchResponse(
    val ok: Boolean,
    val query: String,
    val engineUrl: String,
    val results: List<WebSearchResultItem> = emptyList(),
    val suspiciousSignalsFiltered: Int = 0,
    val errorMessage: String? = null
)

data class ReadWebpageResponse(
    val ok: Boolean,
    val requestedUrl: String,
    val finalUrl: String = "",
    val domain: String = "",
    val title: String = "",
    val excerpt: String = "",
    val wrappedContent: String = "",
    val totalChars: Int = 0,
    val startChar: Int = 0,
    val endChar: Int = 0,
    val hasMore: Boolean = false,
    val suspiciousSignalsFiltered: Int = 0,
    val errorMessage: String? = null
)

class AiWebSearchClient {

    private val safePublicDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val resolved = Dns.SYSTEM.lookup(hostname)
            val allPublic = resolved.all { AiPromptInjectionGuard.isAllowedPublicAddress(it) }
            if (resolved.isEmpty() || !allPublic) {
                throw UnknownHostException("Dominio '$hostname' bloqueado por política de red pública.")
            }
            return resolved
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .dns(safePublicDns)
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    fun webSearch(
        rawQuery: String,
        maxResults: Int = 6,
        customEndpoint: String = ""
    ): WebSearchResponse {
        val cleanQuery = AiPromptInjectionGuard.stripInvisibleAndControlChars(rawQuery)
            .trim()
            .take(300)
        if (cleanQuery.isEmpty()) {
            return WebSearchResponse(
                ok = false,
                query = "",
                engineUrl = DEFAULT_DUCKDUCKGO_HTML_ENDPOINT,
                errorMessage = "La consulta de búsqueda está vacía."
            )
        }

        val targetLimit = maxResults.coerceIn(1, 10)
        val primaryEndpoint = customEndpoint.trim().ifBlank { DEFAULT_DUCKDUCKGO_HTML_ENDPOINT }
        val isUsingDefaultDdg = customEndpoint.trim().isBlank()

        val primaryAttempt = executeSearchRequest(
            endpointUrl = primaryEndpoint,
            query = cleanQuery,
            usePostForm = true,
            maxResults = targetLimit
        )
        if (primaryAttempt.ok && primaryAttempt.results.isNotEmpty()) {
            return primaryAttempt
        }

        // Respaldo automático con DuckDuckGo Lite solo si se usa el motor por defecto y el HTML devolvió reto/0 resultados
        if (isUsingDefaultDdg) {
            val liteUrl = FALLBACK_DUCKDUCKGO_LITE_ENDPOINT.toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("q", cleanQuery)
                ?.build()
                ?.toString()
                ?: FALLBACK_DUCKDUCKGO_LITE_ENDPOINT
            val liteAttempt = executeSearchRequest(
                endpointUrl = liteUrl,
                query = cleanQuery,
                usePostForm = false,
                maxResults = targetLimit
            )
            if (liteAttempt.ok && liteAttempt.results.isNotEmpty()) {
                return liteAttempt
            }
            if (!primaryAttempt.ok) return primaryAttempt
            if (!liteAttempt.ok) return liteAttempt
        }

        return primaryAttempt
    }

    fun readWebpage(
        rawUrl: String,
        startChar: Int = 0,
        maxChars: Int = 8000
    ): ReadWebpageResponse {
        val cleanUrl = rawUrl.trim()
        val fetched = fetchPublicUrl(url = cleanUrl, postFormParams = null, referer = null)
        if (!fetched.ok) {
            return ReadWebpageResponse(
                ok = false,
                requestedUrl = cleanUrl,
                errorMessage = fetched.errorMessage ?: "No se pudo descargar la página."
            )
        }

        val contentType = fetched.contentType.lowercase()
        val isSupportedText = contentType.isBlank() ||
            contentType.contains("text/html") ||
            contentType.contains("application/xhtml+xml") ||
            contentType.contains("text/plain") ||
            contentType.contains("text/markdown") ||
            contentType.contains("application/json") ||
            contentType.contains("text/xml") ||
            contentType.contains("application/xml")

        if (!isSupportedText) {
            return ReadWebpageResponse(
                ok = false,
                requestedUrl = cleanUrl,
                finalUrl = fetched.finalUrl,
                errorMessage = "Tipo de contenido no legible como texto ($contentType)."
            )
        }

        val isHtml = contentType.isBlank() ||
            contentType.contains("text/html") ||
            contentType.contains("application/xhtml+xml")

        var suspiciousTotal = 0
        var pageTitle = ""
        var excerpt = ""
        val extractedRawText: String

        if (isHtml) {
            val doc: Document = Jsoup.parse(fetched.bodyText, fetched.finalUrl)
            pageTitle = AiPromptInjectionGuard.sanitizeUntrustedText(
                rawText = doc.title(),
                startChar = 0,
                maxChars = 500
            ).also { suspiciousTotal += it.suspiciousSignalsFiltered }.cleanText

            // Quitar nodos ocultos/peligrosos antes de Readability4J para evitar prompt injection invisible
            AiPromptInjectionGuard.stripHiddenAndDangerousHtml(doc)
            val fallbackDoc = doc.clone()

            val article = try {
                Readability4JExtended(fetched.finalUrl, doc).parse()
            } catch (_: Exception) {
                null
            }

            if (article != null && !article.title.isNullOrBlank()) {
                val sanitizedArticleTitle = AiPromptInjectionGuard.sanitizeUntrustedText(
                    rawText = article.title.orEmpty(),
                    startChar = 0,
                    maxChars = 500
                )
                suspiciousTotal += sanitizedArticleTitle.suspiciousSignalsFiltered
                if (sanitizedArticleTitle.cleanText.isNotBlank()) {
                    pageTitle = sanitizedArticleTitle.cleanText
                }
            }

            if (article != null && !article.excerpt.isNullOrBlank()) {
                val sanitizedExcerpt = AiPromptInjectionGuard.sanitizeUntrustedText(
                    rawText = article.excerpt.orEmpty(),
                    startChar = 0,
                    maxChars = 500
                )
                suspiciousTotal += sanitizedExcerpt.suspiciousSignalsFiltered
                excerpt = sanitizedExcerpt.cleanText
            }

            val articleHtml = article?.content.orEmpty()
            val readabilityText = if (articleHtml.isNotBlank()) {
                val fragment = Jsoup.parseBodyFragment(articleHtml, fetched.finalUrl)
                AiPromptInjectionGuard.extractReadableTextFromHtmlRoot(fragment.body()).trim()
            } else {
                ""
            }

            extractedRawText = if (readabilityText.length >= 140) {
                readabilityText
            } else {
                val mainNode = fallbackDoc.selectFirst(
                    "main, article, [role=main], #content, .content, .markdown-body"
                ) ?: fallbackDoc.body()
                val fallbackText = if (mainNode != null) {
                    AiPromptInjectionGuard.extractReadableTextFromHtmlRoot(mainNode).trim()
                } else {
                    ""
                }
                if (fallbackText.length > readabilityText.length) fallbackText else readabilityText
            }
        } else {
            extractedRawText = fetched.bodyText
        }

        if (extractedRawText.isBlank()) {
            return ReadWebpageResponse(
                ok = false,
                requestedUrl = cleanUrl,
                finalUrl = fetched.finalUrl,
                errorMessage = "La página no contiene texto legible tras limpiar anuncios y scripts."
            )
        }

        val sanitizedSlice = AiPromptInjectionGuard.sanitizeUntrustedText(
            rawText = extractedRawText,
            startChar = startChar,
            maxChars = maxChars
        )
        suspiciousTotal += sanitizedSlice.suspiciousSignalsFiltered

        val domain = fetched.finalUrl.toHttpUrlOrNull()?.host.orEmpty()
        val wrapped = AiPromptInjectionGuard.wrapUntrustedContent(
            sourceUrl = fetched.finalUrl,
            domain = domain,
            body = sanitizedSlice.cleanText
        )

        return ReadWebpageResponse(
            ok = true,
            requestedUrl = cleanUrl,
            finalUrl = fetched.finalUrl,
            domain = domain,
            title = pageTitle,
            excerpt = excerpt,
            wrappedContent = wrapped,
            totalChars = sanitizedSlice.totalChars,
            startChar = sanitizedSlice.startChar,
            endChar = sanitizedSlice.endChar,
            hasMore = sanitizedSlice.hasMore,
            suspiciousSignalsFiltered = suspiciousTotal
        )
    }

    private fun executeSearchRequest(
        endpointUrl: String,
        query: String,
        usePostForm: Boolean,
        maxResults: Int
    ): WebSearchResponse {
        val targetUrl = if (usePostForm) {
            endpointUrl
        } else {
            val parsed = endpointUrl.toHttpUrlOrNull()
            if (parsed != null && parsed.queryParameter("q") == null) {
                parsed.newBuilder().addQueryParameter("q", query).build().toString()
            } else {
                endpointUrl
            }
        }

        val form = if (usePostForm) mapOf("q" to query, "kl" to "wt-wt") else null
        val origin = endpointUrl.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}" }
        val fetched = fetchPublicUrl(url = targetUrl, postFormParams = form, referer = origin)
        if (!fetched.ok) {
            return WebSearchResponse(
                ok = false,
                query = query,
                engineUrl = endpointUrl,
                errorMessage = fetched.errorMessage
            )
        }

        if (fetched.statusCode == 202 || looksLikeSearchChallenge(fetched.bodyText)) {
            return WebSearchResponse(
                ok = false,
                query = query,
                engineUrl = fetched.finalUrl,
                errorMessage = "El buscador solicitó verificación anti-bots (HTTP ${fetched.statusCode}). Reintenta en unos segundos o configura un endpoint DuckDuckGo HTML propio."
            )
        }

        val parsed = parseDuckDuckGoSearchHtml(
            html = fetched.bodyText,
            baseUrl = fetched.finalUrl,
            maxResults = maxResults
        )
        return WebSearchResponse(
            ok = true,
            query = query,
            engineUrl = fetched.finalUrl,
            results = parsed.first,
            suspiciousSignalsFiltered = parsed.second
        )
    }

    private fun parseDuckDuckGoSearchHtml(
        html: String,
        baseUrl: String,
        maxResults: Int
    ): Pair<List<WebSearchResultItem>, Int> {
        val doc = Jsoup.parse(html, baseUrl)
        AiPromptInjectionGuard.stripHiddenAndDangerousHtml(doc)

        val items = mutableListOf<WebSearchResultItem>()
        val seenUrls = hashSetOf<String>()
        var suspiciousFiltered = 0

        // 1. Selectores estándar de html.duckduckgo.com y mirrors modificados comunes
        val containers = doc.select(".result, .web-result, .results_links, .links_main")
        for (el in containers) {
            if (items.size >= maxResults) break
            // Ignorar resultados patrocinados/anuncios
            if (el.hasClass("result--ad") || el.selectFirst(".badge--ad") != null) continue

            val linkEl = el.selectFirst("a.result__a, .result__title a, h2 a, a[href]") ?: continue
            val resolvedUrl = unwrapDuckDuckGoResultUrl(linkEl.attr("href"), baseUrl) ?: continue
            if (!seenUrls.add(resolvedUrl)) continue

            val titleRaw = linkEl.text().trim()
            if (titleRaw.isBlank()) continue
            val snippetRaw = el.selectFirst(".result__snippet, .snippet, .result-snippet")?.text()?.trim().orEmpty()

            val cleanTitle = AiPromptInjectionGuard.sanitizeUntrustedText(titleRaw, 0, 500)
            val cleanSnippet = AiPromptInjectionGuard.sanitizeUntrustedText(snippetRaw, 0, 700)
            suspiciousFiltered += cleanTitle.suspiciousSignalsFiltered + cleanSnippet.suspiciousSignalsFiltered

            val domain = resolvedUrl.toHttpUrlOrNull()?.host.orEmpty()
            items.add(
                WebSearchResultItem(
                    rank = items.size + 1,
                    title = cleanTitle.cleanText,
                    url = resolvedUrl,
                    domain = domain,
                    snippet = cleanSnippet.cleanText
                )
            )
        }

        // 2. Fallback para DuckDuckGo Lite (tablas con a.result-link + tr .result-snippet)
        if (items.isEmpty()) {
            val liteLinks = doc.select("a.result-link")
            for (linkEl in liteLinks) {
                if (items.size >= maxResults) break
                val resolvedUrl = unwrapDuckDuckGoResultUrl(linkEl.attr("href"), baseUrl) ?: continue
                if (!seenUrls.add(resolvedUrl)) continue

                val titleRaw = linkEl.text().trim()
                if (titleRaw.isBlank()) continue
                val row = linkEl.closest("tr")
                val snippetRaw = row?.nextElementSibling()?.selectFirst(".result-snippet")?.text()?.trim().orEmpty()

                val cleanTitle = AiPromptInjectionGuard.sanitizeUntrustedText(titleRaw, 0, 500)
                val cleanSnippet = AiPromptInjectionGuard.sanitizeUntrustedText(snippetRaw, 0, 700)
                suspiciousFiltered += cleanTitle.suspiciousSignalsFiltered + cleanSnippet.suspiciousSignalsFiltered

                val domain = resolvedUrl.toHttpUrlOrNull()?.host.orEmpty()
                items.add(
                    WebSearchResultItem(
                        rank = items.size + 1,
                        title = cleanTitle.cleanText,
                        url = resolvedUrl,
                        domain = domain,
                        snippet = cleanSnippet.cleanText
                    )
                )
            }
        }

        return items to suspiciousFiltered
    }

    private fun unwrapDuckDuckGoResultUrl(rawHref: String, baseUrl: String): String? {
        val trimmed = rawHref.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("javascript:", ignoreCase = true)) {
            return null
        }

        val normalizedHref = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        val baseHttpUrl = baseUrl.toHttpUrlOrNull()
        val resolved = baseHttpUrl?.resolve(normalizedHref) ?: normalizedHref.toHttpUrlOrNull() ?: return null

        // Descartar enlaces internos de anuncios/telemetría de DuckDuckGo
        if (resolved.encodedPath.startsWith("/y.js") || resolved.queryParameter("ad_domain") != null) {
            return null
        }

        val uddg = resolved.queryParameter("uddg")
        val targetStr = if (!uddg.isNullOrBlank()) {
            try {
                URLDecoder.decode(uddg, StandardCharsets.UTF_8.name())
            } catch (_: Exception) {
                uddg
            }
        } else {
            resolved.toString()
        }

        val targetUrl = targetStr.toHttpUrlOrNull() ?: return null
        val scheme = targetUrl.scheme.lowercase()
        if (scheme != "http" && scheme != "https") return null
        if (targetUrl.host.equals("duckduckgo.com", ignoreCase = true) &&
            targetUrl.encodedPath.startsWith("/l/")
        ) {
            return null
        }
        return targetUrl.toString()
    }

    private fun looksLikeSearchChallenge(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("anomaly-modal") ||
            lower.contains("bots use duckduckgo") ||
            lower.contains("g-recaptcha") ||
            lower.contains("challenge-form")
    }

    private data class FetchedHttpPayload(
        val ok: Boolean,
        val statusCode: Int = 0,
        val finalUrl: String = "",
        val contentType: String = "",
        val bodyText: String = "",
        val errorMessage: String? = null
    )

    private fun fetchPublicUrl(
        url: String,
        postFormParams: Map<String, String>?,
        referer: String?
    ): FetchedHttpPayload {
        var currentUrl = url
        var pendingPost = postFormParams

        for (hop in 0..MAX_REDIRECT_HOPS) {
            val validation = AiPromptInjectionGuard.validateAndResolvePublicHttpUrl(currentUrl)
            if (validation.isFailure) {
                return FetchedHttpPayload(
                    ok = false,
                    errorMessage = validation.exceptionOrNull()?.message ?: "URL rechazada por seguridad."
                )
            }
            val parsedUrl = validation.getOrThrow().first

            val reqBuilder = Request.Builder()
                .url(parsedUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,text/plain,application/json;q=0.9,*/*;q=0.5")
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                .header("DNT", "1")

            if (!referer.isNullOrBlank()) {
                reqBuilder.header("Referer", referer)
            }

            if (pendingPost != null) {
                val formBuilder = FormBody.Builder(StandardCharsets.UTF_8)
                for ((k, v) in pendingPost) {
                    formBuilder.add(k, v)
                }
                reqBuilder.post(formBuilder.build())
            } else {
                reqBuilder.get()
            }

            val response: Response = try {
                httpClient.newCall(reqBuilder.build()).execute()
            } catch (e: Exception) {
                return FetchedHttpPayload(
                    ok = false,
                    errorMessage = "Error de conexión al acceder a ${parsedUrl.host}: ${e.message}"
                )
            }

            response.use { resp ->
                if (resp.code in listOf(301, 302, 303, 307, 308)) {
                    val location = resp.header("Location")?.trim().orEmpty()
                    if (location.isEmpty()) {
                        return FetchedHttpPayload(
                            ok = false,
                            statusCode = resp.code,
                            errorMessage = "Redirección HTTP ${resp.code} sin destino."
                        )
                    }
                    val nextUrl = parsedUrl.resolve(location)?.toString()
                    if (nextUrl == null) {
                        return FetchedHttpPayload(
                            ok = false,
                            statusCode = resp.code,
                            errorMessage = "Redirección HTTP inválida hacia '$location'."
                        )
                    }
                    currentUrl = nextUrl
                    if (resp.code in listOf(301, 302, 303)) {
                        pendingPost = null
                    }
                    return@use
                }

                if (resp.code !in 200..299) {
                    return FetchedHttpPayload(
                        ok = false,
                        statusCode = resp.code,
                        finalUrl = parsedUrl.toString(),
                        errorMessage = "El servidor respondió con HTTP ${resp.code}."
                    )
                }

                val cType = resp.header("Content-Type").orEmpty()
                val charset = parseCharsetFromContentType(resp)
                val bodyText = readBoundedBodyText(resp, charset)
                return FetchedHttpPayload(
                    ok = true,
                    statusCode = resp.code,
                    finalUrl = parsedUrl.toString(),
                    contentType = cType,
                    bodyText = bodyText
                )
            }
        }

        return FetchedHttpPayload(
            ok = false,
            errorMessage = "Demasiadas redirecciones HTTP (máximo $MAX_REDIRECT_HOPS)."
        )
    }

    private fun parseCharsetFromContentType(response: Response): Charset {
        return try {
            response.body?.contentType()?.charset(StandardCharsets.UTF_8) ?: StandardCharsets.UTF_8
        } catch (_: Exception) {
            StandardCharsets.UTF_8
        }
    }

    private fun readBoundedBodyText(response: Response, charset: Charset): String {
        val body = response.body ?: return ""
        val stream = body.byteStream()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        stream.use { input ->
            while (total < MAX_WEB_BODY_BYTES) {
                val remaining = MAX_WEB_BODY_BYTES - total
                val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
        }
        return out.toString(charset.name())
    }
}
