package cn.mycac.cnsync.data.credential

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.credentialStore: DataStore<Preferences> by preferencesDataStore(name = "credential")

/**
 * 一次请求使用同一份地址和凭证，防止切换服务器时交叉发送。
 * 保持普通类的默认字符串表示，避免打印凭证明文。
 */
class ReportCredential(val serverUrl: String, internal val token: String)

/**
 * 上报凭证的加密保存。
 *
 * 凭证用 Android Keystore 中不可导出的 AES-GCM 密钥加密后存放；对外只暴露脱敏提示，
 * 明文仅在发起上报时取出，不写入日志与记录。
 */
class CredentialStore(context: Context) {

    private val store = context.applicationContext.credentialStore

    /** 未设置时地址为空，旧版没有站点信息的凭证不能自动发往新地址。 */
    val serverUrl: Flow<String> = store.data.map { it[SERVER].orEmpty() }

    /** 仅展示已有配套服务器的凭证提示。 */
    val hint: Flow<String?> = store.data.map { if (it[SERVER].isNullOrBlank()) null else it[HINT] }

    /** 加密保存新凭证并覆盖旧凭证。 */
    suspend fun save(credential: ReportCredential) {
        val token = credential.token
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        store.edit {
            it[SERVER] = credential.serverUrl
            it[CIPHER_TEXT] = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            it[IV] = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            it[HINT] = hintOf(token)
        }
    }

    /** 解密取出凭证；未保存或密钥失效时返回空。 */
    suspend fun current(): ReportCredential? {
        val prefs = store.data.first()
        val server = prefs[SERVER]?.takeIf { it.isNotBlank() } ?: return null
        val cipherText = prefs[CIPHER_TEXT] ?: return null
        val iv = prefs[IV] ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, Base64.decode(iv, Base64.NO_WRAP)))
            val token = String(cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)), Charsets.UTF_8)
            ReportCredential(server, token)
        }.getOrNull()
    }

    /** 清除凭证密文与提示。 */
    suspend fun clear() {
        store.edit { it.clear() }
    }

    /** 读取或生成 Keystore 中的加密密钥。 */
    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "report_token_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private val SERVER = stringPreferencesKey("server_url")
        private val CIPHER_TEXT = stringPreferencesKey("token_cipher")
        private val IV = stringPreferencesKey("token_iv")
        private val HINT = stringPreferencesKey("token_hint")

        /** 凭证格式：cnr_ 加 43 个 URL 安全字符。 */
        val TOKEN_PATTERN = Regex("^cnr_[A-Za-z0-9_-]{43}$")

        /** 生成脱敏提示，例如 cnr_7Kq2…Xa3f2。 */
        fun hintOf(token: String): String = token.take(8) + "…" + token.takeLast(5)
    }
}
