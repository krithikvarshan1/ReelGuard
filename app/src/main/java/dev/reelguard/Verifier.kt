package dev.reelguard

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** The stored tag is useless for checking guesses without access to this app's key. */
internal object Verifier {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALGORITHM = KeyProperties.KEY_ALGORITHM_HMAC_SHA256
    private const val ALIAS = "reelguard.passphrase.v1"

    // The key never leaves Android Keystore. Never replace a missing key on verification.
    @Synchronized
    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        val existing = store.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        check(create) { "Device key unavailable" }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
            .setDigests(KeyProperties.DIGEST_SHA256).setKeySize(256).build()
        return KeyGenerator.getInstance(ALGORITHM, PROVIDER).apply { init(spec) }.generateKey()
    }

    fun tag(derived: ByteArray, create: Boolean): ByteArray =
        Mac.getInstance(ALGORITHM).apply { init(key(create)) }.doFinal(derived)
}
