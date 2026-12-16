package com.community.gov.core.network

import android.content.Context
import androidx.core.content.edit
import com.community.gov.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 令牌与服务器地址存储（SharedPreferences，私有模式）。
 * refresh 一次性轮换，旧值一旦被服务端吊销即全端失效，因此只保存最新值。
 */
class TokenStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("community_auth", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = normalize(prefs.getString(KEY_BASE_URL, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_BASE_URL)
        set(value) = prefs.edit {
            putString(KEY_BASE_URL, normalize(value))
            putBoolean(KEY_BASE_INVALID, !isUsable(value))
        }

    /** 上次保存的地址是否无法解析（用于界面提示，避免静默回退）。 */
    var baseUrlInvalid: Boolean
        get() = prefs.getBoolean(KEY_BASE_INVALID, false)
        set(value) = prefs.edit { putBoolean(KEY_BASE_INVALID, value) }

    /** 数据源：local = 内置样例（离线演示），server = 真实后端；切换后需重启 App。 */
    var dataSource: String
        get() = prefs.getString(KEY_DATA_SOURCE, SOURCE_LOCAL) ?: SOURCE_LOCAL
        set(value) = prefs.edit { putString(KEY_DATA_SOURCE, value) }

    // 令牌落盘前用 AndroidKeyStore 的 AES/GCM 加密（见 TokenCipher）；旧明文值读出来仍可用。
    val access: String? get() = readSecret(KEY_ACCESS)
    val refresh: String? get() = readSecret(KEY_REFRESH)
    val lastUsername: String? get() = prefs.getString(KEY_USERNAME, null)

    val hasSession: Boolean get() = !access.isNullOrBlank()

    var accessExpiresAt: Long
        get() = prefs.getLong(KEY_EXPIRES_AT, 0L)
        set(value) = prefs.edit { putLong(KEY_EXPIRES_AT, value) }

    fun save(access: String, refresh: String, expiresIn: Int = 21600, username: String? = null) {
        prefs.edit {
            putString(KEY_ACCESS, TokenCipher.encrypt(access))
            putString(KEY_REFRESH, TokenCipher.encrypt(refresh))
            putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresIn * 1000L)
            if (username != null) putString(KEY_USERNAME, username)
        }
    }

    fun saveTokens(access: String, refresh: String) {
        prefs.edit {
            putString(KEY_ACCESS, TokenCipher.encrypt(access))
            putString(KEY_REFRESH, TokenCipher.encrypt(refresh))
        }
    }

    private fun readSecret(key: String): String? =
        prefs.getString(key, null)?.let { TokenCipher.decrypt(it) }?.takeIf { it.isNotBlank() }

    fun clearTokens() {
        prefs.edit {
            remove(KEY_ACCESS)
            remove(KEY_REFRESH)
            remove(KEY_EXPIRES_AT)
        }
    }

    fun clearAll() {
        prefs.edit { clear() }
    }

    fun resetBaseUrl() {
        prefs.edit { remove(KEY_BASE_URL) }
    }

    companion object {
        const val DEFAULT_BASE_URL: String = BuildConfig.API_BASE_URL
        const val DEFAULT_EMULATOR_URL: String = "http://10.0.2.2:8000/"

        const val SOURCE_LOCAL = "local"
        const val SOURCE_SERVER = "server"

        private const val KEY_DATA_SOURCE = "data_source"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_ACCESS = "access"
        private const val KEY_REFRESH = "refresh"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_USERNAME = "username"
        private const val KEY_BASE_INVALID = "base_url_invalid"

        /**
         * 中文输入法常把「:」打成全角「：」、把「/」打成「／」，直接拼进 URL 会让 OkHttp 抛
         * IllegalArgumentException: Invalid URL host（真机实测崩溃点），所以读写两侧都做纠偏。
         */
        private fun asciiFix(raw: String): String = raw
            .replace('：', ':')
            .replace('／', '/')
            .replace('．', '.')
            .replace('　', ' ')
            .replace("。", ".")

        /** 统一成 http(s)://host[:port]/ 形式，缺协议补 http://，尾斜杠补齐。 */
        fun normalize(raw: String): String {
            var v = asciiFix(raw).trim()
            if (v.isEmpty()) return DEFAULT_BASE_URL
            if (!v.startsWith("http://") && !v.startsWith("https://")) v = "http://$v"
            if (!v.endsWith("/")) v += "/"
            return v
        }

        /** 能否解析出主机名；保存前用它拦住非法地址，避免把坏值写进偏好。 */
        fun isUsable(raw: String): Boolean {
            val v = normalize(raw)
            val host = v.removePrefix("http://").removePrefix("https://")
                .substringBefore('/').substringBefore(':')
            if (host.isBlank()) return false
            return v.trimEnd('/').toHttpUrlOrNull() != null
        }
    }
}