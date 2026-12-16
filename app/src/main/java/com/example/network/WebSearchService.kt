package com.example.network

import com.example.core.NetworkMonitor
import com.example.domain.WebSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class WebSearchResponse(
    val summary: String,
    val sources: List<WebSource>,
    val error: String? = null
)

class WebSearchService(
    private val networkMonitor: NetworkMonitor,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    suspend fun search(query: String, customSearchApiKey: String): WebSearchResponse =
        withContext(Dispatchers.IO) {
            if (!networkMonitor.checkCurrentConnectivity()) {
                return@withContext WebSearchResponse(
                    summary = "",
                    sources = emptyList(),
                    error = "Device is offline. Connect to the internet to run live web search."
                )
            }

            val trimmedQuery = query.trim()
            if (trimmedQuery.isBlank()) {
                return@withContext WebSearchResponse("", emptyList(), "Search query cannot be empty.")
            }

            // If user configured a Serper.dev API key (Google Search JSON API) or Tavily key
            if (customSearchApiKey.isNotBlank()) {
                val serperResult = runCatching { searchWithSerper(trimmedQuery, customSearchApiKey.trim()) }.getOrNull()
                if (serperResult != null && serperResult.sources.isNotEmpty()) {
                    return@withContext serperResult
                }
            }

            // Built-in keyless live search using Wikipedia Search API + DuckDuckGo Instant Answer API
            val sources = mutableListOf<WebSource>()
            val summaryLines = mutableListOf<String>()

            runCatching {
                val ddgUrl = "https://api.duckduckgo.com/".toHttpUrl().newBuilder()
                    .addQueryParameter("q", trimmedQuery)
                    .addQueryParameter("format", "json")
                    .addQueryParameter("no_html", "1")
                    .addQueryParameter("skip_disambig", "1")
                    .build()
                val ddgReq = Request.Builder()
                    .url(ddgUrl)
                    .header("User-Agent", "NovaFlowAI-Android/1.0")
                    .build()
                client.newCall(ddgReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        if (body.isNotBlank()) {
                            val json = JSONObject(body)
                            val abstractText = json.optString("AbstractText", "")
                            val abstractUrl = json.optString("AbstractURL", "")
                            val heading = json.optString("Heading", "")
                            if (abstractText.isNotBlank() && abstractUrl.isNotBlank()) {
                                sources.add(
                                    WebSource(
                                        title = heading.ifBlank { "Instant Answer" },
                                        url = abstractUrl,
                                        snippet = abstractText.take(240)
                                    )
                                )
                                summaryLines.add("• $heading: $abstractText")
                            }
                        }
                    }
                }
            }

            val wikiHosts = buildList {
                if (Regex("[\\u0900-\\u097F]").containsMatchIn(trimmedQuery)) {
                    add("hi.wikipedia.org")
                }
                add("en.wikipedia.org")
            }

            wikiHosts.forEach { wikiHost ->
                runCatching {
                    val wikiUrl = "https://$wikiHost/w/api.php".toHttpUrl().newBuilder()
                        .addQueryParameter("action", "query")
                        .addQueryParameter("list", "search")
                        .addQueryParameter("srsearch", trimmedQuery)
                        .addQueryParameter("srlimit", "3")
                        .addQueryParameter("format", "json")
                        .build()
                    val wikiReq = Request.Builder()
                        .url(wikiUrl)
                        .header("User-Agent", "NovaFlowAI-Android/1.0")
                        .build()
                    client.newCall(wikiReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            if (body.isNotBlank()) {
                                val queryObj = JSONObject(body).optJSONObject("query")
                                val searchArr = queryObj?.optJSONArray("search")
                                if (searchArr != null) {
                                    for (i in 0 until searchArr.length()) {
                                        val item = searchArr.optJSONObject(i) ?: continue
                                        val title = item.optString("title", "")
                                        val snippetHtml = item.optString("snippet", "")
                                        val cleanSnippet = snippetHtml
                                            .replace(Regex("<[^>]*>"), "")
                                            .replace("&quot;", "\"")
                                            .replace("&amp;", "&")
                                            .trim()
                                        if (title.isNotBlank()) {
                                            val pageUrl = "https://$wikiHost/wiki/${title.replace(" ", "_")}"
                                            sources.add(
                                                WebSource(
                                                    title = title,
                                                    url = pageUrl,
                                                    snippet = cleanSnippet
                                                )
                                            )
                                            summaryLines.add("• $title: $cleanSnippet")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (sources.isEmpty()) {
                WebSearchResponse(
                    summary = "No instant live web matches found for \"$trimmedQuery\". Answering from AI knowledge.",
                    sources = emptyList()
                )
            } else {
                WebSearchResponse(
                    summary = summaryLines.joinToString("\n"),
                    sources = sources.distinctBy { it.url }.take(5)
                )
            }
        }

    private fun searchWithSerper(query: String, apiKey: String): WebSearchResponse {
        val payload = JSONObject().apply {
            put("q", query)
            put("num", 5)
        }.toString()
        val request = Request.Builder()
            .url("https://google.serper.dev/search")
            .header("X-API-KEY", apiKey)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return WebSearchResponse("", emptyList(), "Search API HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            val json = JSONObject(body)
            val organic = json.optJSONArray("organic")
            val sources = mutableListOf<WebSource>()
            val summaryLines = mutableListOf<String>()
            if (organic != null) {
                for (i in 0 until organic.length().coerceAtMost(5)) {
                    val item = organic.optJSONObject(i) ?: continue
                    val title = item.optString("title", "")
                    val link = item.optString("link", "")
                    val snippet = item.optString("snippet", "")
                    if (link.isNotBlank()) {
                        sources.add(WebSource(title = title.ifBlank { link }, url = link, snippet = snippet))
                        summaryLines.add("• $title: $snippet ($link)")
                    }
                }
            }
            return WebSearchResponse(summaryLines.joinToString("\n"), sources)
        }
    }
}
