package app.spotted.scan

import app.spotted.data.Http
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Barcode -> product name, brand and brand owner, from the open Open Food Facts database. */
object OpenFoodFacts {
    data class Product(val code: String, val name: String?, val brands: String?, val owner: String?, val image: String?) {
        val text get() = listOfNotNull(brands, owner, name).joinToString(" , ")
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = HashMap<String, Product?>()

    suspend fun lookup(code: String): Product? {
        if (cache.containsKey(code)) return cache[code]
        val p = runCatching {
            val url = "https://world.openfoodfacts.org/api/v2/product/$code.json?fields=product_name,brands,brand_owner,image_front_small_url"
            val o = json.parseToJsonElement(Http.request(url, timeoutMs = 8_000)).jsonObject
            val prod = o["product"]?.jsonObject ?: return@runCatching null
            fun f(k: String) = prod[k]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            Product(code, f("product_name"), f("brands"), f("brand_owner"), f("image_front_small_url"))
        }.getOrNull()
        cache[code] = p
        return p
    }
}
