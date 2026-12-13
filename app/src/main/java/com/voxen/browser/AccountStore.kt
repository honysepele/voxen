package com.voxen.browser

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class Account(
    val id: Long, val name: String, val url: String, val user: String, val secret: String
) {
    val host: String get() = AccountStore.hostOf(url)
}

/** Daftar akun tersimpan. Terpisah dari riwayat; password dienkripsi kunci Android Keystore. */
internal class AccountStore(c: Context) {
    private val prefs = c.getSharedPreferences("voxen_accounts", Context.MODE_PRIVATE)

    fun all(): List<Account> {
        val a = JSONArray(prefs.getString("list", "[]"))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Account(o.getLong("id"), o.getString("name"), o.optString("url"), o.optString("user"), o.optString("secret"))
        }
    }

    fun put(acc: Account) = write(all().filter { it.id != acc.id } + acc)
    fun delete(id: Long) = write(all().filter { it.id != id })

    private fun write(list: List<Account>) {
        val a = JSONArray()
        list.sortedBy { it.name.lowercase() }.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url)
                .put("user", it.user).put("secret", it.secret))
        }
        prefs.edit().putString("list", a.toString()).apply()
    }

    private fun key(): SecretKey {
        check(Build.VERSION.SDK_INT >= 23)
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return g.generateKey()
    }

    /** null jika HP tidak bisa mengenkripsi (di bawah Android 6): password tidak disimpan. */
    fun seal(plain: String): String? {
        if (Build.VERSION.SDK_INT < 23) return null
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key())
            b64(c.iv) + ":" + b64(c.doFinal(plain.toByteArray()))
        } catch (e: Exception) { null }
    }

    fun open(secret: String): String? {
        if (Build.VERSION.SDK_INT < 23 || secret.isEmpty()) return null
        return try {
            val (iv, data) = secret.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(c.doFinal(data))
        } catch (e: Exception) { null }
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    companion object {
        private const val ALIAS = "voxen_accounts"
        fun hostOf(url: String): String =
            if (url.isBlank()) "" else android.net.Uri.parse(url).host?.lowercase()?.removePrefix("www.") ?: ""
    }
}
