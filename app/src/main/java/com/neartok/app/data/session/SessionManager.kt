package com.neartok.app.data.session

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.neartok.app.core.di.BareClient
import com.neartok.app.core.model.TikTokSession
import com.neartok.app.core.network.NEARTOK_USER_AGENT
import com.neartok.app.core.util.sha256
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

data class AccountProfile(
    val userId: String = "",
    val username: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val region: String = "",
)

/**
 * Мультиаккаунтность NearTok.
 *
 * Куки лежат только в EncryptedSharedPreferences (AES-256-GCM, ключ в Keystore).
 * Экспорт — зашифрованный паролем токен NTK1 (PBKDF2-HMAC-SHA256 + AES-GCM),
 * поэтому его можно перенести на другое устройство, не раскрывая sessionid.
 */
@Singleton
class SessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @BareClient private val bareClient: OkHttpClient,
    private val json: Json,
) {
    private val store = SessionStore(context, json)

    private val _sessions = MutableStateFlow(store.loadSessions())
    val sessions: StateFlow<List<TikTokSession>> = _sessions.asStateFlow()

    private val _activeSession = MutableStateFlow(
        store.loadActiveId()?.let { id -> _sessions.value.firstOrNull { it.id == id } }
            ?: _sessions.value.firstOrNull(),
    )
    val activeSession: StateFlow<TikTokSession?> = _activeSession.asStateFlow()

    fun activeCookieHeader(): String = _activeSession.value?.cookieHeader().orEmpty()

    suspend fun addFromCookies(cookies: Map<String, String>): Result<TikTokSession> =
        withContext(Dispatchers.IO) {
            val sessionId = cookies["sessionid"] ?: cookies["sessionid_ss"]
            if (sessionId.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException("TikTok не выдал sessionid — вход не завершён"),
                )
            }
            val id = sessionId.sha256().take(16)
            val existing = _sessions.value.firstOrNull { it.id == id }
            val profile = fetchProfile(cookies)

            val session = TikTokSession(
                id = id,
                userId = profile?.userId ?: existing?.userId.orEmpty(),
                username = profile?.username ?: existing?.username.orEmpty(),
                nickname = profile?.nickname ?: existing?.nickname.orEmpty(),
                avatarUrl = profile?.avatarUrl ?: existing?.avatarUrl.orEmpty(),
                region = profile?.region ?: existing?.region.orEmpty(),
                cookies = cookies,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                lastUsedAt = System.currentTimeMillis(),
            )
            val merged = _sessions.value.filterNot { it.id == id } + session
            _sessions.value = merged
            store.saveSessions(merged)
            store.saveActiveId(id)
            _activeSession.value = session
            Result.success(session)
        }

    suspend fun switchTo(id: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val updated = _sessions.value.map { if (it.id == id) it.copy(lastUsedAt = now) else it }
        _sessions.value = updated
        store.saveSessions(updated)
        store.saveActiveId(id)
        _activeSession.value = updated.firstOrNull { it.id == id }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        val remaining = _sessions.value.filterNot { it.id == id }
        _sessions.value = remaining
        store.saveSessions(remaining)
        if (store.loadActiveId() == id) {
            val next = remaining.firstOrNull()
            store.saveActiveId(next?.id)
            _activeSession.value = next
        }
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        _sessions.value = emptyList()
        store.saveSessions(emptyList())
        store.saveActiveId(null)
        _activeSession.value = null
    }

    // ------------------------------------------------------------------
    // Экспорт / импорт
    // ------------------------------------------------------------------

    suspend fun exportSession(id: String, passphrase: String): Result<String> =
        withContext(Dispatchers.IO) {
            if (passphrase.length < 6) {
                return@withContext Result.failure(
                    IllegalArgumentException("Пароль должен быть не короче 6 символов"),
                )
            }
            val session = _sessions.value.firstOrNull { it.id == id }
                ?: return@withContext Result.failure(IllegalArgumentException("Сессия не найдена"))

            runCatching {
                val salt = ByteArray(SALT_SIZE).also { SecureRandom().nextBytes(it) }
                val iv = ByteArray(IV_SIZE).also { SecureRandom().nextBytes(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.ENCRYPT_MODE,
                    deriveKey(passphrase, salt),
                    GCMParameterSpec(128, iv),
                )
                val plain = json.encodeToString(TikTokSession.serializer(), session)
                    .toByteArray(Charsets.UTF_8)
                val encrypted = cipher.doFinal(plain)
                val payload = ByteBuffer.allocate(1 + SALT_SIZE + IV_SIZE + encrypted.size)
                    .put(VERSION)
                    .put(salt)
                    .put(iv)
                    .put(encrypted)
                    .array()
                TOKEN_PREFIX + Base64.getEncoder().withoutPadding().encodeToString(payload)
            }
        }

    suspend fun importSession(token: String, passphrase: String): Result<TikTokSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = token.trim()
                require(clean.startsWith(TOKEN_PREFIX)) { "Это не токен NearTok" }
                val payload = Base64.getDecoder().decode(clean.removePrefix(TOKEN_PREFIX))
                val buffer = ByteBuffer.wrap(payload)
                val version = buffer.get().toInt()
                require(version == VERSION.toInt()) { "Неподдерживаемая версия токена" }
                val salt = ByteArray(SALT_SIZE).also { buffer.get(it) }
                val iv = ByteArray(IV_SIZE).also { buffer.get(it) }
                val encrypted = ByteArray(buffer.remaining()).also { buffer.get(it) }

                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    deriveKey(passphrase, salt),
                    GCMParameterSpec(128, iv),
                )
                val plain = cipher.doFinal(encrypted)
                val session = json.decodeFromString(
                    TikTokSession.serializer(),
                    String(plain, Charsets.UTF_8),
                )
                require(session.hasLoginCookie()) { "В токене нет действующего sessionid" }

                val restored = session.copy(lastUsedAt = System.currentTimeMillis())
                val merged = _sessions.value.filterNot { it.id == restored.id } + restored
                _sessions.value = merged
                store.saveSessions(merged)
                store.saveActiveId(restored.id)
                _activeSession.value = restored
                restored
            }
        }

    // ------------------------------------------------------------------
    // Внутреннее
    // ------------------------------------------------------------------

    private fun fetchProfile(cookies: Map<String, String>): AccountProfile? {
        val cookieHeader = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val request = Request.Builder()
            .url("https://www.tiktok.com/passport/web/account/info/?aid=1459&app_name=tiktok_web&device_platform=web_pc")
            .header("Cookie", cookieHeader)
            .header("User-Agent", NEARTOK_USER_AGENT)
            .header("Referer", "https://www.tiktok.com/")
            .build()
        return runCatching {
            bareClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val root = json.parseToJsonElement(body).jsonObject
                val data = root["data"]?.jsonObject ?: return@use null

                fun str(vararg keys: String): String {
                    for (key in keys) {
                        val value = data[key]?.jsonPrimitive?.contentOrNull
                        if (!value.isNullOrBlank() && value != "null") return value
                    }
                    return ""
                }

                AccountProfile(
                    userId = str("user_id", "uid"),
                    username = str("username", "unique_id"),
                    nickname = str("nickname", "screen_name"),
                    avatarUrl = str("avatar_url", "avatar_thumb", "avatar_larger"),
                    region = str("region"),
                )
            }
        }.getOrNull()
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val key = factory.generateSecret(spec).encoded
            SecretKeySpec(key, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        private const val TOKEN_PREFIX = "NTK1:"
        private const val VERSION: Byte = 1
        private const val SALT_SIZE = 16
        private const val IV_SIZE = 12
        private const val PBKDF2_ITERATIONS = 120_000

        /** Разбирает строку Cookie из WebView в map. */
        fun cookiesFromHeader(header: String?): Map<String, String> {
            if (header.isNullOrBlank()) return emptyMap()
            return header.split(';').mapNotNull { part ->
                val index = part.indexOf('=')
                if (index <= 0) return@mapNotNull null
                val name = part.substring(0, index).trim()
                val value = part.substring(index + 1).trim()
                if (name.isBlank() || value.isBlank()) null else name to value
            }.toMap()
        }
    }
}

private const val SESSION_PREFS_FILE = "neartok_sessions_encrypted"

private class SessionStore(context: Context, private val json: Json) {

    private val prefs: SharedPreferences = create(context)

    private fun create(context: Context): SharedPreferences {
        fun build(): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                SESSION_PREFS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
        return try {
            build()
        } catch (_: Throwable) {
            // Keystore мог быть сброшен (смена блокировки экрана, восстановление).
            context.deleteSharedPreferences(SESSION_PREFS_FILE)
            build()
        }
    }

    fun loadSessions(): List<TikTokSession> {
        val raw = prefs.getString(KEY_SESSIONS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(TikTokSession.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun saveSessions(sessions: List<TikTokSession>) {
        prefs.edit()
            .putString(KEY_SESSIONS, json.encodeToString(ListSerializer(TikTokSession.serializer()), sessions))
            .apply()
    }

    fun loadActiveId(): String? = prefs.getString(KEY_ACTIVE, null)

    fun saveActiveId(id: String?) {
        val editor = prefs.edit()
        if (id == null) editor.remove(KEY_ACTIVE) else editor.putString(KEY_ACTIVE, id)
        editor.apply()
    }

    private companion object {
        const val KEY_SESSIONS = "sessions"
        const val KEY_ACTIVE = "active_session"
    }
}
