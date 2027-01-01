package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class ServerEndpointFinding(
    val value: String,
    val host: String,
    val source: String,
    val status: String,
    val confidence: String
)

data class ServerIntelligenceResult(
    val endpoints: List<ServerEndpointFinding>,
    val domains: List<String>,
    val providers: List<String>,
    val gameBackendSignals: List<String>,
    val transportSignals: List<String>,
    val report: String,
    val json: String
)

/**
 * Passive, read-only server intelligence from strings already extracted from APK contents.
 * Does not resolve DNS, contact hosts, send requests, authenticate, or inspect private servers.
 */
object ServerIntelligenceAnalyzer {
    const val MAX_ENDPOINTS = 250
    const val MAX_DOMAINS = 200
    const val MAX_INPUT_CLUES = 4000
    private val urlRegex = Regex("""(?i)https?://[A-Za-z0-9.-]+(?::\d{1,5})?(?:/[A-Za-z0-9._~!$&'()*+,;=:@%/?#-]*)?""")
    private val domainRegex = Regex("""(?i)(?<![A-Za-z0-9_-])(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\.)+[A-Za-z]{2,24}(?![A-Za-z0-9_-])""")
    private val secretQuery = Regex("""(?i)([?&](?:token|key|secret|password|auth|signature)=)[^&\s]+""")
    private val providers = linkedMapOf(
        "Firebase / Google services" to Regex("""(?i)(firebaseio\.com|firebasedatabase|firebaseapp\.com|googleapis\.com|google-analytics|firebase)"""),
        "AWS / Amazon services" to Regex("""(?i)(amazonaws\.com|cloudfront\.net|execute-api\.[a-z0-9-]+\.amazonaws\.com|aws-sdk)"""),
        "Azure services" to Regex("""(?i)(azurewebsites\.net|blob\.core\.windows\.net|azure-api\.net)"""),
        "Cloudflare" to Regex("""(?i)(cloudflare|workers\.dev|r2\.cloudflarestorage\.com)"""),
        "Supabase" to Regex("""(?i)(supabase\.co|supabase)"""),
        "PlayFab" to Regex("""(?i)(playfabapi\.com|playfab)"""),
        "Photon / Exit Games" to Regex("""(?i)(photonengine\.com|exitgames|photon)"""),
        "Unity services" to Regex("""(?i)(unityservices|unity3d\.com|cloud-save|ugs)"""),
        "GameSparks" to Regex("""(?i)(gamesparks\.net|gamesparks)"""),
        "Steam / Valve" to Regex("""(?i)(steamcommunity\.com|steampowered\.com|steam_api)"""),
        "Appwrite" to Regex("""(?i)(appwrite\.io|appwrite)"""),
        "Sentry / telemetry" to Regex("""(?i)(sentry\.io|sentry)""")
    )
    private val gameSignals = linkedMapOf(
        "Authentication / player identity" to Regex("""(?i)(login|logout|auth(?:entication|orization)?|oauth|openid|player.?id|account.?id|session.?token)"""),
        "Matchmaking / multiplayer" to Regex("""(?i)(matchmaking|match.?making|lobby|room.?id|game.?room|join.?room|create.?room|multiplayer|realtime|websocket|socket\.io)"""),
        "Leaderboard / ranking" to Regex("""(?i)(leaderboard|ranking|high.?score|scoreboard|season.?rank)"""),
        "Cloud save / player progress" to Regex("""(?i)(cloud.?save|player.?data|profile|inventory|progress|save.?game|sync.?data|player.?stats)"""),
        "Live events / configuration" to Regex("""(?i)(remote.?config|live.?ops|event.?config|season.?event|tournament|daily.?reward|push.?notification)"""),
        "Payments / virtual economy" to Regex("""(?i)(purchase|billing|iap|in.?app.?purchase|wallet|currency|coins|gems|store.?product)"""),
        "Chat / social" to Regex("""(?i)(chat|friend|guild|clan|party|social|presence)"""),
        "Ads / attribution" to Regex("""(?i)(admob|appsflyer|adjust\.com|singular\.net|unityads|ironsource|applovin)""")
    )
    private val transport = linkedMapOf(
        "HTTPS URL observed" to Regex("""(?i)https://"""),
        "HTTP URL observed (cleartext indicator)" to Regex("""(?i)http://"""),
        "WebSocket URL observed" to Regex("""(?i)wss?://"""),
        "gRPC / protobuf clue" to Regex("""(?i)(grpc|protobuf|\.proto\b)"""),
        "Certificate / pinning clue" to Regex("""(?i)(certificatepinning|certificate.?pin|sha256/|trustmanager|network.?security.?config)""")
    )

    fun analyze(clues: List<CodeStringClue>): ServerIntelligenceResult {
        val selected = clues.take(MAX_INPUT_CLUES)
        val endpoints = linkedMapOf<String, ServerEndpointFinding>()
        val domains = linkedSetOf<String>()
        val providerHits = linkedSetOf<String>()
        val gameHits = linkedSetOf<String>()
        val transportHits = linkedSetOf<String>()
        selected.forEach { clue ->
            val value = clue.value.take(2048)
            urlRegex.findAll(value).forEach { match ->
                if (endpoints.size < MAX_ENDPOINTS) {
                    val safe = secretQuery.replace(match.value) { it.groupValues[1] + "[REDACTED]" }
                    val host = runCatching { java.net.URI(safe).host?.lowercase() }.getOrNull().orEmpty()
                    if (host.isNotBlank()) {
                        endpoints.putIfAbsent(safe, ServerEndpointFinding(safe, host, clue.apkRole + ":" + clue.entryPath, "APK_STATIC_STRING", "MEDIUM"))
                        if (domains.size < MAX_DOMAINS) domains.add(host)
                    }
                }
            }
            domainRegex.findAll(value).forEach { match ->
                val domain = match.value.lowercase().trimEnd('.')
                if (!domain.endsWith(".png") && !domain.endsWith(".jpg") && !domain.endsWith(".json") &&
                    !domain.endsWith(".xml") && !domain.endsWith(".dex") && domains.size < MAX_DOMAINS) domains.add(domain)
            }
            providers.forEach { (name, regex) -> if (regex.containsMatchIn(value)) providerHits.add(name) }
            gameSignals.forEach { (name, regex) -> if (regex.containsMatchIn(value)) gameHits.add(name) }
            transport.forEach { (name, regex) -> if (regex.containsMatchIn(value)) transportHits.add(name) }
        }
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("collection_mode", "PASSIVE_APK_STATIC_ANALYSIS")
            .put("network_requests_made", false)
            .put("private_server_accessed", false)
            .put("endpoints", JSONArray(endpoints.values.map { JSONObject()
                .put("url", it.value).put("host", it.host).put("source", it.source)
                .put("status", it.status).put("confidence", it.confidence) }))
            .put("domains", JSONArray(domains))
            .put("service_provider_indicators", JSONArray(providerHits))
            .put("game_backend_feature_indicators", JSONArray(gameHits))
            .put("transport_and_security_indicators", JSONArray(transportHits))
            .put("limits", JSONArray(listOf(
                "Static strings do not prove a URL is active, owned by the app publisher, or contacted at runtime.",
                "A domain clue does not establish a server role or backend implementation.",
                "DNS, TLS certificate, live headers, API schemas and runtime request/response data were not collected.",
                "No host was contacted; no private endpoint was probed; no authentication or access control was bypassed."
            )))
        val report = buildString {
            appendLine("[SERVER INTELLIGENCE — PASSIVE APK EVIDENCE]")
            appendLine("Mode: read-only static analysis of already-extracted DEX/native strings.")
            appendLine("Endpoints: ${endpoints.size}; domain candidates: ${domains.size}")
            appendLine("Third-party provider indicators: ${providerHits.size}")
            appendLine("Game backend feature indicators: ${gameHits.size}")
            appendLine()
            appendLine("ENDPOINT / URL CANDIDATES")
            if (endpoints.isEmpty()) appendLine("No endpoint URL strings found within the current evidence and limits.")
            endpoints.values.forEach { appendLine("${it.value} | host=${it.host} | ${it.source} | ${it.status} | confidence=${it.confidence}") }
            appendLine()
            appendLine("DOMAIN CANDIDATES (not verified as active or app-owned)")
            domains.forEach { appendLine(it) }
            appendLine()
            appendLine("THIRD-PARTY SERVICE INDICATORS")
            if (providerHits.isEmpty()) appendLine("None identified in the inspected strings; absence is not established.")
            providerHits.forEach { appendLine("PROBABLE: $it") }
            appendLine()
            appendLine("GAME BACKEND FEATURE INDICATORS")
            if (gameHits.isEmpty()) appendLine("No feature indicators found in inspected strings.")
            gameHits.forEach { appendLine("PROBABLE clue only: $it") }
            appendLine()
            appendLine("TRANSPORT / SECURITY CONFIGURATION CLUES")
            if (transportHits.isEmpty()) appendLine("No matching transport/security strings found.")
            transportHits.forEach { appendLine("CLUE: $it") }
            appendLine()
            appendLine("NOT COLLECTED: DNS answers, TLS certificate details, live server headers, API request/response schemas, private server internals, runtime traffic, authentication behavior. These require a separate explicitly authorized and privacy-safe evidence source.")
            appendLine("SAFETY / ACCURACY: No network requests were made. Static strings can be unused, stale, third-party, or decoys. They do not prove endpoint ownership, liveness, runtime contact, server technology, or feature behavior.")
        }
        return ServerIntelligenceResult(endpoints.values.toList(), domains.toList(), providerHits.toList(), gameHits.toList(), transportHits.toList(), report, json.toString(2))
    }
}
