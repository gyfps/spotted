package app.spotted.chain

import app.spotted.BuildConfig
import app.spotted.data.Http
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Base64

object Mints {
    const val USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    const val SKR = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
    const val SOL = "So11111111111111111111111111111111111111112"

    fun payMint(pay: String) = when (pay) { "SKR" -> SKR; "SOL" -> SOL; else -> USDC }
    fun payUnit(pay: String) = if (pay == "SOL") 1e9 else 1e6
    const val TOKEN = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    const val TOKEN_2022 = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    // Seeker Genesis Token
    const val SGT_MINT_AUTHORITY = "GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4"
    const val SGT_GROUP = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te"
}

/** Plain JSON-RPC from the phone. */
class Rpc(private val url: String = BuildConfig.RPC_URL) {
    private val json = Json { ignoreUnknownKeys = true }
    private var id = 0

    private suspend fun call(method: String, params: JsonArray): JsonElement {
        val body = buildJsonObject { put("jsonrpc", "2.0"); put("id", ++id); put("method", method); put("params", params) }.toString()
        val res = Http.retrying { json.parseToJsonElement(Http.request(url, "POST", body)).jsonObject }
        res["error"]?.takeIf { it !is JsonNull }?.let { throw IllegalStateException(it.jsonObject["message"]?.jsonPrimitive?.contentOrNull ?: it.toString()) }
        return res["result"] ?: JsonNull
    }

    /** mint -> UI amount, across classic SPL and Token-2022 accounts (xStocks are Token-2022). */
    suspend fun balances(owner: String): Map<String, Double> {
        val out = HashMap<String, Double>()
        for (program in listOf(Mints.TOKEN, Mints.TOKEN_2022)) {
            val r = call("getTokenAccountsByOwner", buildJsonArray {
                add(JsonPrimitive(owner))
                add(buildJsonObject { put("programId", program) })
                add(buildJsonObject { put("encoding", "jsonParsed"); put("commitment", "confirmed") })
            })
            for (acc in (r.jsonObject["value"] as? JsonArray).orEmpty()) {
                val info = acc.jsonObject["account"]?.jsonObject?.get("data")?.jsonObject?.get("parsed")?.jsonObject?.get("info")?.jsonObject ?: continue
                val mint = info["mint"]?.jsonPrimitive?.contentOrNull ?: continue
                val ui = info["tokenAmount"]?.jsonObject?.get("uiAmount")?.jsonPrimitive?.doubleOrNull ?: 0.0
                out[mint] = (out[mint] ?: 0.0) + ui
            }
        }
        return out
    }

    /**
     * True if [owner] holds a Seeker Genesis Token: a Token-2022 NFT whose mint authority, metadata pointer
     * and token group all point at the Seeker Genesis addresses (docs.solanamobile.com, "Seeker Genesis Token").
     */
    suspend fun holdsSeekerGenesisToken(owner: String): Boolean {
        val r = call("getTokenAccountsByOwner", buildJsonArray {
            add(JsonPrimitive(owner))
            add(buildJsonObject { put("programId", Mints.TOKEN_2022) })
            add(buildJsonObject { put("encoding", "jsonParsed"); put("commitment", "confirmed") })
        })
        val mints = (r.jsonObject["value"] as? JsonArray).orEmpty().mapNotNull { acc ->
            val info = acc.jsonObject["account"]?.jsonObject?.get("data")?.jsonObject?.get("parsed")?.jsonObject?.get("info")?.jsonObject ?: return@mapNotNull null
            val amt = info["tokenAmount"]?.jsonObject ?: return@mapNotNull null
            if (amt["amount"]?.jsonPrimitive?.contentOrNull == "1" && amt["decimals"]?.jsonPrimitive?.contentOrNull == "0") info["mint"]?.jsonPrimitive?.contentOrNull else null
        }.distinct()
        for (chunk in mints.chunked(100)) {
            val res = call("getMultipleAccounts", buildJsonArray {
                add(buildJsonArray { chunk.forEach { add(JsonPrimitive(it)) } })
                add(buildJsonObject { put("encoding", "jsonParsed") })
            })
            for (acc in (res.jsonObject["value"] as? JsonArray).orEmpty()) {
                if (acc is JsonNull) continue
                val info = acc.jsonObject["data"]?.jsonObject?.get("parsed")?.jsonObject?.get("info")?.jsonObject ?: continue
                if (info["mintAuthority"]?.jsonPrimitive?.contentOrNull != Mints.SGT_MINT_AUTHORITY) continue
                val ext = (info["extensions"] as? JsonArray).orEmpty().map { it.jsonObject }
                fun state(name: String) = ext.firstOrNull { it["extension"]?.jsonPrimitive?.contentOrNull == name }?.get("state")?.jsonObject
                val pointer = state("metadataPointer")?.get("metadataAddress")?.jsonPrimitive?.contentOrNull
                val group = state("tokenGroupMember")?.get("group")?.jsonPrimitive?.contentOrNull
                if (pointer == Mints.SGT_GROUP && group == Mints.SGT_GROUP) return true
            }
        }
        return false
    }

    suspend fun solBalance(owner: String): Double =
        (call("getBalance", buildJsonArray { add(JsonPrimitive(owner)); add(buildJsonObject { put("commitment", "confirmed") }) })
            .jsonObject["value"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0) / 1e9

    suspend fun send(tx: ByteArray): String = call("sendTransaction", buildJsonArray {
        add(JsonPrimitive(Base64.getEncoder().encodeToString(tx)))
        add(buildJsonObject { put("encoding", "base64"); put("preflightCommitment", "confirmed"); put("maxRetries", 3) })
    }).jsonPrimitive.content

    /** "processed"/"confirmed"/"finalized", "failed", or null while unknown. */
    suspend fun status(sig: String): String? {
        val v = call("getSignatureStatuses", buildJsonArray {
            add(buildJsonArray { add(JsonPrimitive(sig)) })
            add(buildJsonObject { put("searchTransactionHistory", true) })
        }).jsonObject["value"]?.jsonArray?.firstOrNull()
        if (v == null || v is JsonNull) return null
        val o = v.jsonObject
        if (o["err"] != null && o["err"] !is JsonNull) return "failed"
        return o["confirmationStatus"]?.jsonPrimitive?.contentOrNull
    }
}

/** Swaps through Jupiter: the best route from USDC or SKR into a company's xStock. */
class Jupiter {
    private val json = Json { ignoreUnknownKeys = true }
    private val base = "https://lite-api.jup.ag/swap/v1"

    data class Quote(val raw: JsonObject, val inAmount: Long, val outAmount: Long, val impactPct: Double, val via: String)

    suspend fun quote(inputMint: String, outputMint: String, amount: Long, slippageBps: Int = 100): Quote {
        val url = "$base/quote?inputMint=$inputMint&outputMint=$outputMint&amount=$amount&slippageBps=$slippageBps&restrictIntermediateTokens=true"
        val o = json.parseToJsonElement(Http.retrying { Http.request(url) }).jsonObject
        o["error"]?.let { throw IllegalStateException(it.jsonPrimitive.contentOrNull ?: "No route") }
        val via = o["routePlan"]?.jsonArray?.mapNotNull { it.jsonObject["swapInfo"]?.jsonObject?.get("label")?.jsonPrimitive?.contentOrNull }?.distinct()?.joinToString(" → ") ?: ""
        return Quote(
            raw = o,
            inAmount = o["inAmount"]!!.jsonPrimitive.content.toLong(),
            outAmount = o["outAmount"]!!.jsonPrimitive.content.toLong(),
            impactPct = (o["priceImpactPct"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 0.0) * 100,
            via = via,
        )
    }

    /** A ready-to-sign versioned transaction for [quote], paid by [user]. */
    suspend fun swapTransaction(quote: Quote, user: String): ByteArray {
        val body = buildJsonObject {
            put("quoteResponse", quote.raw)
            put("userPublicKey", user)
            put("wrapAndUnwrapSol", true)
            put("dynamicComputeUnitLimit", true)
            put("dynamicSlippage", true)
            put("prioritizationFeeLamports", buildJsonObject {
                put("priorityLevelWithMaxLamports", buildJsonObject { put("maxLamports", 400_000); put("priorityLevel", "high") })
            })
        }.toString()
        val o = json.parseToJsonElement(Http.request("$base/swap", "POST", body, 20_000)).jsonObject
        val b64 = o["swapTransaction"]?.jsonPrimitive?.contentOrNull ?: throw IllegalStateException("Jupiter returned no transaction")
        return Base64.getDecoder().decode(b64)
    }
}
