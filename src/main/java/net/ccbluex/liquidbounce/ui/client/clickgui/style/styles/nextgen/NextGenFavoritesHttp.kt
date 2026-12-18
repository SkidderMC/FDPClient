/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nextgen

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpExchange
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.ClickGuiFavorites
import net.minecraft.client.Minecraft
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit

internal object NextGenFavoritesHttp {
    const val PATH = "/api/v1/client/clickgui/favorites"
    private const val MAX_BODY_BYTES = 1024
    private const val GAME_THREAD_TIMEOUT_SECONDS = 2L
    private val json = Gson()

    fun handle(exchange: HttpExchange) {
        try {
            if (exchange.requestURI.rawPath != PATH || exchange.requestURI.rawQuery != null) {
                reply(exchange, 404, mapOf("error" to "Not found"))
            } else if (!isBundledRequest(exchange)) {
                reply(exchange, 403, mapOf("error" to "Bundled ClickGUI required"))
            } else {
                when (exchange.requestMethod) {
                    "GET" -> reply(exchange, 200, ClickGuiFavorites.snapshot())
                    "POST" -> change(exchange)
                    else -> reply(exchange, 405, mapOf("error" to "Method not allowed"))
                }
            }
        } finally {
            exchange.close()
        }
    }

    private fun isBundledRequest(exchange: HttpExchange): Boolean {
        val headers = exchange.requestHeaders
        val host = "localhost:" + exchange.localAddress.port
        if (headers.getFirst("Host") != host || headers.getFirst("X-FDP-ClickGUI") != "favorites") return false
        val origin = headers.getFirst("Origin")
        return origin == "http://$host" || (origin == null && exchange.requestMethod == "GET")
    }

    private fun change(exchange: HttpExchange) {
        val mutation = readMutation(exchange)
        if (mutation == null) {
            reply(exchange, 400, mapOf("error" to "Invalid favorite"))
            return
        }

        val future = Minecraft.getMinecraft().addScheduledTask(Callable {
            if (ClickGuiFavorites.setFavorite(mutation.name, mutation.favorite)) ClickGuiFavorites.snapshot() else null
        })
        val result = runCatching { future.get(GAME_THREAD_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.getOrElse {
            future.cancel(false)
            reply(exchange, 503, mapOf("error" to "Game UI is busy"))
            return
        }
        if (result == null) {
            reply(exchange, 409, mapOf("error" to "Favorite could not be saved"))
        } else {
            reply(exchange, 200, result)
        }
    }

    private fun readMutation(exchange: HttpExchange): FavoriteMutation? {
        val contentType = exchange.requestHeaders.getFirst("Content-Type")?.substringBefore(';')
        if (contentType?.equals("application/json", ignoreCase = true) != true) return null

        return runCatching {
            val bytes = ByteArray(MAX_BODY_BYTES + 1)
            var used = 0
            while (used < bytes.size) {
                val read = exchange.requestBody.read(bytes, used, bytes.size - used)
                if (read < 0) break
                used += read
            }
            if (used > MAX_BODY_BYTES) return null
            val input = JsonParser().parse(String(bytes, 0, used, Charsets.UTF_8)).asJsonObject
            if (input.entrySet().size != 2) return null
            val name = input.getAsJsonPrimitive("name")?.takeIf { it.isString }?.asString ?: return null
            val favorite = input.getAsJsonPrimitive("favorite")?.takeIf { it.isBoolean }?.asBoolean ?: return null
            FavoriteMutation(name, favorite)
        }.getOrNull()
    }

    private fun reply(exchange: HttpExchange, status: Int, data: Any) {
        val body = json.toJson(data).toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        exchange.responseHeaders.set("Cache-Control", "no-store")
        exchange.sendResponseHeaders(status, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
    }

    private data class FavoriteMutation(val name: String, val favorite: Boolean)
}
