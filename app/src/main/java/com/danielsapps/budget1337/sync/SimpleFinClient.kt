package com.danielsapps.budget1337.sync

import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.ui.i18n.LocalizedException
import com.danielsapps.budget1337.ui.i18n.UiText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.Base64

@Serializable
data class SimpleFinAccountSet(
    val errors: List<String> = emptyList(),
    val errlist: List<String> = emptyList(),
    val connections: List<SimpleFinConnection> = emptyList(),
    val accounts: List<SimpleFinAccount> = emptyList()
) {
    val allErrors: List<String>
        get() = (errors + errlist).distinct().filter { it.isNotBlank() }

    fun orgNameFor(account: SimpleFinAccount): String? {
        account.org?.name?.takeIf { it.isNotBlank() }?.let { return it }
        val cid = account.connId ?: return null
        val conn = connections.find { it.connId == cid } ?: return null
        return conn.orgName?.takeIf { it.isNotBlank() } ?: conn.name?.takeIf { it.isNotBlank() }
    }
}

@Serializable
data class SimpleFinConnection(
    @SerialName("conn_id")
    val connId: String = "",
    val name: String? = null,
    @SerialName("org_id")
    val orgId: String? = null,
    @SerialName("org_name")
    val orgName: String? = null,
    @SerialName("org_url")
    val orgUrl: String? = null,
    @SerialName("sfin_url")
    val sfinUrl: String? = null
)

@Serializable
data class SimpleFinAccount(
    val org: SimpleFinOrg? = null,
    @SerialName("conn_id")
    val connId: String? = null,
    val id: String = "",
    val name: String = "",
    val currency: String = "USD",
    val balance: String = "0",
    @SerialName("available-balance")
    val availableBalance: String? = null,
    @SerialName("balance-date")
    val balanceDate: Long? = null,
    val transactions: List<SimpleFinTransaction> = emptyList(),
    val holdings: List<SimpleFinHolding> = emptyList(),
    val extra: JsonObject? = null
) {
    /**
     * Reads optional non-standard type/subtype hints from the SimpleFIN `extra` object
     * (for example `"account-type"`, `"account_type"`, `"type"`, `"subtype"`).
     */
    fun extraAccountTypeHint(): String {
        val obj = extra ?: return ""
        val keys = listOf("account-type", "account_type", "accountType", "type", "subtype", "category")
        return keys.mapNotNull { key ->
            (obj[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        }.joinToString(" ")
    }
}

@Serializable
data class SimpleFinHolding(
    val id: String = "",
    val symbol: String = "",
    val description: String = "",
    val shares: String = "0",
    @SerialName("market_value")
    val marketValue: String? = null,
    @SerialName("market-value")
    val marketValueDash: String? = null,
    @SerialName("cost_basis")
    val costBasis: String? = null,
    @SerialName("cost-basis")
    val costBasisDash: String? = null,
    @SerialName("purchase_price")
    val purchasePrice: String? = null,
    @SerialName("purchase-price")
    val purchasePriceDash: String? = null,
    val currency: String = "USD",
    val created: Long? = null
) {
    val effectiveMarketValue: String?
        get() = marketValue?.takeIf { it.isNotBlank() } ?: marketValueDash?.takeIf { it.isNotBlank() }

    val effectiveCostBasis: String?
        get() = costBasis?.takeIf { it.isNotBlank() } ?: costBasisDash?.takeIf { it.isNotBlank() }
}

@Serializable
data class SimpleFinOrg(
    val domain: String? = null,
    val name: String? = null,
    @SerialName("sfin-url")
    val sfinUrl: String? = null,
    val id: String? = null
)

@Serializable
data class SimpleFinTransaction(
    val id: String = "",
    val posted: Long = 0L,
    val amount: String = "0",
    val description: String = "",
    val payee: String? = null,
    val memo: String? = null,
    val pending: Boolean = false,
    @SerialName("transacted_at")
    val transactedAt: Long? = null
)

data class ParsedSimpleFinAccessUrl(
    val baseEndpointUrl: String,
    val basicAuthHeader: String
)

/**
 * Pure-Kotlin SimpleFIN Bridge protocol client using standard [HttpURLConnection]
 * and `kotlinx.serialization.json`. Supports SimpleFIN v1 & v2 account sets including holdings.
 */
object SimpleFinClient {

    private const val TIMEOUT_MS = 20_000
    private val WHITESPACE_REGEX = Regex("\\s+")

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun encodeHoldingsJson(holdings: List<SimpleFinHolding>): String {
        if (holdings.isEmpty()) return ""
        return runCatching { json.encodeToString(holdings) }.getOrDefault("")
    }

    fun decodeHoldingsJson(raw: String): List<SimpleFinHolding> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SimpleFinHolding>>(raw) }.getOrDefault(emptyList())
    }

    fun encodeTransactionsJson(transactions: List<SimpleFinTransaction>): String {
        if (transactions.isEmpty()) return ""
        return runCatching { json.encodeToString(transactions) }.getOrDefault("")
    }

    fun decodeTransactionsJson(raw: String): List<SimpleFinTransaction> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SimpleFinTransaction>>(raw) }.getOrDefault(emptyList())
    }

    /**
     * Returns true when [rawInput] looks like an already-claimed SimpleFIN Access URL
     * (`https://username:password@host/...`).
     */
    fun isDirectAccessUrl(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        return try {
            val uri = URI(trimmed)
            !uri.rawUserInfo.isNullOrBlank() && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Decodes a Base64 SimpleFIN Setup Token into its HTTPS claim URL.
     */
    fun decodeSetupTokenToClaimUrl(token: String): Result<String> = runCatching {
        val cleaned = token.trim().replace(WHITESPACE_REGEX, "")
        if (cleaned.isEmpty()) {
            throw LocalizedException(UiText.StringResource(R.string.err_sfin_empty_token), "Setup token is empty")
        }
        val decodedBytes = try {
            Base64.getDecoder().decode(cleaned)
        } catch (_: IllegalArgumentException) {
            Base64.getUrlDecoder().decode(cleaned)
        }
        val claimUrl = String(decodedBytes, Charsets.UTF_8).trim()
        if (!claimUrl.startsWith("https://", ignoreCase = true)) {
            throw LocalizedException(
                UiText.StringResource(R.string.err_sfin_invalid_token),
                "Invalid SimpleFIN Setup Token (decoded URL must start with https://)"
            )
        }
        claimUrl
    }

    /**
     * Splits a SimpleFIN Access URL (`https://user:pass@bridge.simplefin.org/simplefin`) into
     * a credential-free base endpoint URL plus an `Authorization: Basic ...` header value.
     */
    fun parseAccessUrl(accessUrl: String): Result<ParsedSimpleFinAccessUrl> = runCatching {
        val trimmed = accessUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            throw LocalizedException(UiText.StringResource(R.string.err_sfin_https_required), "Access URL must use HTTPS")
        }
        val uri = URI(trimmed)
        val rawUserInfo = uri.rawUserInfo
        if (rawUserInfo.isNullOrBlank()) {
            throw LocalizedException(
                UiText.StringResource(R.string.err_sfin_missing_creds),
                "Access URL is missing embedded credentials"
            )
        }
        val colonIdx = rawUserInfo.indexOf(':')
        val decodedUserInfo = if (colonIdx >= 0) {
            val user = URLDecoder.decode(rawUserInfo.substring(0, colonIdx), "UTF-8")
            val pass = URLDecoder.decode(rawUserInfo.substring(colonIdx + 1), "UTF-8")
            "$user:$pass"
        } else {
            URLDecoder.decode(rawUserInfo, "UTF-8")
        }
        val authB64 = Base64.getEncoder().encodeToString(decodedUserInfo.toByteArray(Charsets.UTF_8))

        val portPart = if (uri.port != -1) ":${uri.port}" else ""
        val pathPart = (uri.rawPath ?: "").trimEnd('/')
        val cleanBase = "${uri.scheme}://${uri.host}$portPart$pathPart"
        ParsedSimpleFinAccessUrl(
            baseEndpointUrl = cleanBase,
            basicAuthHeader = "Basic $authB64"
        )
    }

    /**
     * Claims a Base64 Setup Token by sending an HTTPS POST to the decoded claim URL,
     * OR validates and returns a direct `https://user:pass@...` Access URL.
     */
    fun claimAccessUrl(rawTokenOrUrl: String): Result<String> = runCatching {
        val trimmed = rawTokenOrUrl.trim()
        if (trimmed.isEmpty()) {
            throw LocalizedException(
                UiText.StringResource(R.string.err_sfin_enter_token),
                "Enter a SimpleFIN Setup Token or Access URL"
            )
        }

        if (isDirectAccessUrl(trimmed)) {
            parseAccessUrl(trimmed).getOrThrow()
            return@runCatching trimmed
        }

        val claimUrl = decodeSetupTokenToClaimUrl(trimmed).getOrThrow()
        val conn = (URL(claimUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            doOutput = true
            setFixedLengthStreamingMode(0)
            setRequestProperty("Accept", "text/plain, */*")
            setRequestProperty("User-Agent", "1337Budgeting/1.0")
        }
        try {
            val status = conn.responseCode
            val body = readResponseText(conn, status in 200..299).trim()
            when {
                status in 200..299 -> {
                    parseAccessUrl(body).getOrThrow()
                    body
                }
                status == 403 -> throw LocalizedException(
                    UiText.StringResource(R.string.err_sfin_token_used),
                    "This setup token was already used or expired. Create a fresh Setup Token in SimpleFIN Bridge."
                )
                else -> {
                    val fallback = "Could not connect to SimpleFIN (HTTP $status)${if (body.isNotBlank()) ": $body" else ""}"
                    val uiText = if (body.isNotBlank()) {
                        UiText.StringResource(R.string.err_sfin_connect_http_body, listOf(status, body))
                    } else {
                        UiText.StringResource(R.string.err_sfin_connect_http, listOf(status))
                    }
                    throw LocalizedException(uiText, fallback)
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Fetches the current SimpleFIN Account Set (accounts, balances, holdings, and optionally transactions).
     */
    fun fetchAccountSet(
        accessUrl: String,
        startDateEpochSeconds: Long? = null,
        endDateEpochSeconds: Long? = null,
        balancesOnly: Boolean = false
    ): Result<SimpleFinAccountSet> = runCatching {
        val parsed = parseAccessUrl(accessUrl).getOrThrow()
        val queryParts = buildList {
            if (balancesOnly) {
                add("balances-only=1")
            } else {
                if (startDateEpochSeconds != null) add("start-date=$startDateEpochSeconds")
                if (endDateEpochSeconds != null) add("end-date=$endDateEpochSeconds")
            }
        }
        val endpoint = buildString {
            append(parsed.baseEndpointUrl)
            append("/accounts")
            if (queryParts.isNotEmpty()) {
                append('?')
                append(queryParts.joinToString("&"))
            }
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Authorization", parsed.basicAuthHeader)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "1337Budgeting/1.0")
        }
        try {
            val status = conn.responseCode
            val body = readResponseText(conn, status in 200..299)
            when {
                status in 200..299 -> parseAccountSetJson(body).getOrThrow()
                status == 401 || status == 403 -> throw LocalizedException(
                    UiText.StringResource(R.string.err_sfin_rejected_http, listOf(status)),
                    "SimpleFIN rejected your connection (HTTP $status). Reconnect with a new Setup Token."
                )
                status == 402 -> throw LocalizedException(
                    UiText.StringResource(R.string.err_sfin_subscription_required),
                    "SimpleFIN Bridge subscription required (HTTP 402). Check your SimpleFIN Bridge account."
                )
                else -> throw LocalizedException(
                    UiText.StringResource(R.string.err_sfin_sync_http, listOf(status)),
                    "SimpleFIN sync failed (HTTP $status)"
                )
            }
        } finally {
            conn.disconnect()
        }
    }

    fun parseAccountSetJson(jsonText: String): Result<SimpleFinAccountSet> = runCatching {
        json.decodeFromString<SimpleFinAccountSet>(jsonText)
    }

    /**
     * Parses SimpleFIN decimal currency strings (e.g. `"-142.35"`, `"2500.00"`) into signed cents.
     */
    fun parseAmountToCents(raw: String?): Long =
        Formatters.parseDollarsToCentsOrNull(raw) ?: 0L

    fun parseOptionalAmountToCents(raw: String?): Long? =
        Formatters.parseDollarsToCentsOrNull(raw)

    private fun readResponseText(conn: HttpURLConnection, isSuccess: Boolean): String {
        val stream = (if (isSuccess) conn.inputStream else conn.errorStream) ?: return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }
}
