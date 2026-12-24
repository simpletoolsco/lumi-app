package com.crisp.status

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Holds the key that encrypts the WhatsApp login and Lumi's other files (engine/vault.mjs uses it). */
object Vault {
  private const val ALIAS = "lumi_vault"

  /** The 256-bit key for the engine's files, stored wrapped by a Keystore key that never leaves the phone's secure hardware. */
  fun keyHex(ctx: Context): String {
    val prefs = ctx.getSharedPreferences("vault", Context.MODE_PRIVATE)
    // A stored key must unwrap. If the Keystore throws transiently, let it propagate rather than
    // minting a fresh key here, which would silently orphan the encrypted WhatsApp session and log
    // the user out for good. The engine then just fails to start and retries.
    prefs.getString("k", null)?.let { saved ->
      return unwrap(saved).joinToString("") { "%02x".format(it) }
    }
    val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
    prefs.edit().putString("k", wrap(raw)).commit()
    return raw.joinToString("") { "%02x".format(it) }
  }

  private fun hwKey(): SecretKey {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256).build())
    return gen.generateKey()
  }

  private fun wrap(raw: ByteArray): String {
    val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, hwKey()) }
    val ct = c.doFinal(raw)
    return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
  }

  private fun unwrap(s: String): ByteArray {
    val (iv, ct) = s.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
    val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, hwKey(), GCMParameterSpec(128, iv)) }
    return c.doFinal(ct)
  }
}
