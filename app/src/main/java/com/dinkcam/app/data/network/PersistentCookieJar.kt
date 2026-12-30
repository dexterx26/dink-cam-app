package com.dinkcam.app.data.network

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Persistent OkHttp CookieJar backed by SharedPreferences.
 * Preserves Laravel's `laravel_session`, `XSRF-TOKEN`, and `remember_web_*` cookies across app restarts
 * and shares them seamlessly with Media3 ExoPlayer's OkHttpDataSource for authenticated HLS & video playback.
 */
class PersistentCookieJar(context: Context) : CookieJar {

    private val prefs = context.getSharedPreferences("dinkcam_cookies", Context.MODE_PRIVATE)
    private val lock = Any()
    private val memoryStore = mutableMapOf<String, Cookie>()

    init {
        loadFromPrefs()
    }

    private fun cookieKey(cookie: Cookie): String =
        "${cookie.domain}|${cookie.path}|${cookie.name}"

    private fun loadFromPrefs() {
        synchronized(lock) {
            memoryStore.clear()
            val now = System.currentTimeMillis()
            for ((key, raw) in prefs.all) {
                val encoded = raw as? String ?: continue
                val parts = encoded.split("\n", limit = 2)
                if (parts.size != 2) continue
                val url = parts[0].toHttpUrlOrNull()
                    ?: HttpUrl.Builder().scheme("http").host("localhost").build()
                val cookie = Cookie.parse(url, parts[1]) ?: continue
                if (cookie.expiresAt > now) {
                    memoryStore[key] = cookie
                }
            }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        synchronized(lock) {
            val editor = prefs.edit()
            val now = System.currentTimeMillis()
            for (cookie in cookies) {
                val key = cookieKey(cookie)
                if (cookie.expiresAt <= now || cookie.value.isEmpty() || cookie.value == "deleted") {
                    memoryStore.remove(key)
                    editor.remove(key)
                } else {
                    memoryStore[key] = cookie
                    val origin = buildString {
                        append("${url.scheme}://${url.host}")
                        if (url.port != HttpUrl.defaultPort(url.scheme)) append(":${url.port}")
                    }
                    editor.putString(key, "$origin\n${encodeSetCookie(cookie)}")
                }
            }
            editor.apply()
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val valid = mutableListOf<Cookie>()
            val expiredKeys = mutableListOf<String>()

            for ((key, cookie) in memoryStore) {
                if (cookie.expiresAt <= now) {
                    expiredKeys.add(key)
                } else if (cookie.matches(url)) {
                    valid.add(cookie)
                }
            }

            if (expiredKeys.isNotEmpty()) {
                val editor = prefs.edit()
                expiredKeys.forEach {
                    memoryStore.remove(it)
                    editor.remove(it)
                }
                editor.apply()
            }

            return valid
        }
    }

    /**
     * Returns the URL-decoded Laravel XSRF-TOKEN cookie value for the given base URL, if present.
     */
    fun getXsrfToken(baseUrl: HttpUrl): String? {
        val raw = loadForRequest(baseUrl)
            .firstOrNull { it.name.equals("XSRF-TOKEN", ignoreCase = true) }
            ?.value ?: return null
        return runCatching {
            URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
        }.getOrDefault(raw)
    }

    fun clearAll() {
        synchronized(lock) {
            memoryStore.clear()
            prefs.edit().clear().apply()
        }
    }

    private fun encodeSetCookie(c: Cookie): String = buildString {
        append("${c.name}=${c.value}")
        if (!c.hostOnly) append("; Domain=${c.domain}")
        append("; Path=${c.path}")
        if (c.expiresAt != Long.MAX_VALUE) {
            append("; Max-Age=${((c.expiresAt - System.currentTimeMillis()) / 1000L).coerceAtLeast(1L)}")
        }
        if (c.secure) append("; Secure")
        if (c.httpOnly) append("; HttpOnly")
    }
}
