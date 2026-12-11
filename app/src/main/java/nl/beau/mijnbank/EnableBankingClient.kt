package nl.beau.mijnbank

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Base64
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : Exception(message)

data class Bank(
    val name: String,
    val country: String,
    val maxConsentSeconds: Long
)

data class SessionResult(
    val sessionId: String,
    val accountUids: List<String>,
    val validUntil: String
)

data class Balance(
    val name: String,
    val type: String,
    val amount: String,
    val currency: String
)

data class Transaction(
    val date: String,
    val amount: String,
    val currency: String,
    val isCredit: Boolean,
    val counterparty: String,
    val description: String
)

class EnableBankingClient(context: Context) {

    private val baseUrl = "https://api.enablebanking.com"
    private val jsonType = "application/json".toMediaType()

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val privateKey: PrivateKey = loadPrivateKey(context)

    // ---------- Sleutel en JWT ----------

    private fun loadPrivateKey(context: Context): PrivateKey {
        val pem = try {
            context.assets.open("private.pem").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            throw ApiException(0, "private.pem niet gevonden in app/src/main/assets/")
        }
        if (pem.contains("BEGIN RSA PRIVATE KEY")) {
            throw ApiException(
                0,
                "Sleutel is in PKCS#1-formaat. Zet hem om met:\n" +
                    "openssl pkcs8 -topk8 -nocrypt -in oud.pem -out private.pem"
            )
        }
        val base64 = pem
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        val bytes = Base64.getDecoder().decode(base64)
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(bytes))
    }

    private fun b64url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun createJwt(): String {
        val now = System.currentTimeMillis() / 1000
        val header = JSONObject()
            .put("typ", "JWT")
            .put("alg", "RS256")
            .put("kid", Config.APP_ID)
        val payload = JSONObject()
            .put("iss", "enablebanking.com")
            .put("aud", "api.enablebanking.com")
            .put("iat", now)
            .put("exp", now + 3600)
        val unsigned = b64url(header.toString().toByteArray()) + "." +
            b64url(payload.toString().toByteArray())
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(privateKey)
        signer.update(unsigned.toByteArray())
        return unsigned + "." + b64url(signer.sign())
    }

    // ---------- HTTP ----------

    private suspend fun call(builder: Request.Builder): JSONObject = withContext(Dispatchers.IO) {
        val request = builder
            .header("Authorization", "Bearer ${createJwt()}")
            .header("Accept", "application/json")
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ApiException(response.code, "HTTP ${response.code}: $body")
            }
            if (body.isBlank()) JSONObject() else JSONObject(body)
        }
    }

    private fun str(obj: JSONObject?, key: String): String =
        if (obj == null || obj.isNull(key)) "" else obj.optString(key, "")

    // ---------- API ----------

    suspend fun getBanks(country: String = Config.COUNTRY): List<Bank> {
        val url = "$baseUrl/aspsps".toHttpUrl().newBuilder()
            .addQueryParameter("country", country)
            .build()
        val res = call(Request.Builder().url(url).get())
        val arr = res.optJSONArray("aspsps") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val a = arr.getJSONObject(i)
            Bank(
                name = a.getString("name"),
                country = a.getString("country"),
                maxConsentSeconds = a.optLong("maximum_consent_validity", 0L)
            )
        }.sortedBy { it.name.lowercase() }
    }

    /** Start de autorisatie. Geeft de URL terug waar je moet inloggen bij je bank. */
    suspend fun startAuth(bank: Bank, state: String): String {
        val ninetyDays = 90L * 24 * 3600
        val seconds = if (bank.maxConsentSeconds > 3600) bank.maxConsentSeconds - 3600 else ninetyDays
        val validUntil = OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(seconds).toString()

        val body = JSONObject()
            .put("access", JSONObject().put("valid_until", validUntil))
            .put("aspsp", JSONObject().put("name", bank.name).put("country", bank.country))
            .put("state", state)
            .put("redirect_url", Config.REDIRECT_URL)
            .put("psu_type", "personal")

        val res = call(
            Request.Builder()
                .url("$baseUrl/auth")
                .post(body.toString().toRequestBody(jsonType))
        )
        return res.getString("url")
    }

    /** Wisselt de code uit de redirect in voor een sessie met rekening-ID's. */
    suspend fun createSession(code: String): SessionResult {
        val body = JSONObject().put("code", code)
        val res = call(
            Request.Builder()
                .url("$baseUrl/sessions")
                .post(body.toString().toRequestBody(jsonType))
        )
        val accounts = res.optJSONArray("accounts") ?: JSONArray()
        val uids = (0 until accounts.length()).map { i ->
            val item = accounts.get(i)
            if (item is JSONObject) item.getString("uid") else item.toString()
        }
        return SessionResult(
            sessionId = res.getString("session_id"),
            accountUids = uids,
            validUntil = str(res.optJSONObject("access"), "valid_until")
        )
    }

    suspend fun getSessionStatus(sessionId: String): String {
        val res = call(Request.Builder().url("$baseUrl/sessions/$sessionId").get())
        return str(res, "status").ifEmpty { "UNKNOWN" }
    }

    suspend fun getBalances(uid: String): List<Balance> {
        val res = call(Request.Builder().url("$baseUrl/accounts/$uid/balances").get())
        val arr = res.optJSONArray("balances") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val b = arr.getJSONObject(i)
            val amount = b.optJSONObject("balance_amount")
            Balance(
                name = str(b, "name"),
                type = str(b, "balance_type"),
                amount = str(amount, "amount"),
                currency = str(amount, "currency")
            )
        }
    }

    suspend fun getTransactions(uid: String, days: Long = Config.HISTORY_DAYS): List<Transaction> {
        val all = mutableListOf<Transaction>()
        var continuation: String? = null
        var pages = 0
        do {
            val urlBuilder = "$baseUrl/accounts/$uid/transactions".toHttpUrl().newBuilder()
                .addQueryParameter("date_from", LocalDate.now().minusDays(days).toString())
            if (!continuation.isNullOrEmpty()) {
                urlBuilder.addQueryParameter("continuation_key", continuation)
            }
            val res = call(Request.Builder().url(urlBuilder.build()).get())
            val arr = res.optJSONArray("transactions") ?: JSONArray()
            for (i in 0 until arr.length()) {
                all.add(parseTransaction(arr.getJSONObject(i)))
            }
            continuation = str(res, "continuation_key").ifEmpty { null }
            pages++
        } while (continuation != null && pages < 50)
        return all.sortedByDescending { it.date }
    }

    private fun parseTransaction(t: JSONObject): Transaction {
        val amount = t.optJSONObject("transaction_amount")
        val isCredit = str(t, "credit_debit_indicator") == "CRDT"
        val party = if (isCredit) t.optJSONObject("debtor") else t.optJSONObject("creditor")
        val remittance = t.optJSONArray("remittance_information")
        val description = if (remittance != null) {
            (0 until remittance.length()).joinToString(" ") { remittance.optString(it) }
        } else {
            ""
        }
        val date = str(t, "booking_date")
            .ifEmpty { str(t, "value_date") }
            .ifEmpty { str(t, "transaction_date") }
        return Transaction(
            date = date,
            amount = str(amount, "amount"),
            currency = str(amount, "currency"),
            isCredit = isCredit,
            counterparty = str(party, "name"),
            description = description.trim()
        )
    }
}
