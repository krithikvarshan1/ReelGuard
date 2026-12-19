package dev.reelguard

import android.util.Base64
import android.content.SharedPreferences
import java.time.ZoneId
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal object Credential {
    fun derive(secret: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(secret, salt, 600_000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

internal enum class Outcome { SAVED, INCORRECT, NIGHT, EXPIRED, CLOCK, THROTTLED }

internal class UnlockManager(private val store: GuardStore) {
    private val prefs get() = store.prefs
    val configured get() = prefs.contains("hash")
    val hours get() = prefs.getInt("hours", 48).coerceAtLeast(48)
    val night: Night by lazy {
        Night(prefs.getInt("bed", 1320), prefs.getInt("wake", 540),
            ZoneId.of(prefs.getString("zone", ZoneId.systemDefault().id)!!))
    }

    // The activity, boot receiver, job and service share one process. Serialize all
    // timer mutations, including transitions that occur during passphrase hashing.
    private companion object {
        val lock = Any()
        // Hashing can be slow. Serialize submissions without holding the service's timer lock.
        val verificationLock = Any()
    }

    private fun current(): Ticket? = prefs.moment("ticket")?.let {
        Ticket(it, prefs.getLong("credit", 0), prefs.getLong("checkpoint", 0),
            prefs.getLong("pauseLength", 0))
    }

    private fun edit(ticket: Ticket?): SharedPreferences.Editor {
        val editor = prefs.edit()
        if (ticket == null) return editor.remove("ticket").remove("pauseLength").remove("credit")
            .remove("checkpoint").remove("ticket_elapsed").remove("ticket_boot")
        return editor.putMoment("ticket", ticket.anchor).putLong("credit", ticket.credit)
            .putLong("checkpoint", ticket.checkpoint).putLong("pauseLength", ticket.pauseLength)
    }

    private fun update(now: Moment): UnlockState {
        val before = current() ?: return UnlockState(Phase.LOCKED)
        val result = evaluate(before, now, hours, night)
        if (before != result.ticket) edit(result.ticket).apply()
        result.event?.let(store::log)
        return result.state
    }

    fun state() = synchronized(lock) { update(store.now()) }

    fun cancel() = synchronized(lock) {
        val phase = update(store.now()).phase
        if (phase != Phase.LOCKED) {
            edit(null).apply()
            store.log(if (phase == Phase.PAUSED) "Protection resumed early" else "Request cancelled")
        }
    }

    fun changeEdge(value: Int): Boolean = synchronized(lock) {
        if (value !in 0..24 || update(store.now()).phase != Phase.PAUSED) return false
        prefs.edit().putInt("edge", value).apply()
        store.log("Swipe edge changed to $value dp")
        true
    }

    fun setup(secret: CharArray, wait: Int, schedule: Night) = synchronized(verificationLock) {
        check(!configured)
        require(wait in listOf(48, 72) && secret.size in 6..128 && secret.any { !it.isWhitespace() })
        val salt = ByteArray(24).also { SecureRandom().nextBytes(it) }
        val hash = verifier(secret, salt, create = true)
        try {
            synchronized(lock) {
                check(!configured)
                check(prefs.edit().putInt("hours", wait)
                    .putInt("bed", schedule.start).putInt("wake", schedule.end)
                    .putString("zone", schedule.zone.id)
                    .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString("hash", Base64.encodeToString(hash, Base64.NO_WRAP))
                    .putBoolean("deviceBound", true).commit())
                store.log("Strict Mode enabled · $wait hours")
            }
        } finally {
            hash.fill(0)
        }
    }

    private fun verifier(secret: CharArray, salt: ByteArray, create: Boolean): ByteArray {
        val derived = Credential.derive(secret, salt)
        return try { Verifier.tag(derived, create) } finally { derived.fill(0) }
    }

    fun cooldown(): Long = retryDelay(prefs.getInt("failed", 0), prefs.moment("failure"), store.now())

    fun submit(secret: CharArray, confirming: Boolean): Outcome = synchronized(verificationLock) {
        check(configured && prefs.getBoolean("deviceBound", false))
        if (cooldown() > 0) return Outcome.THROTTLED
        val salt = Base64.decode(prefs.getString("salt", null)!!, Base64.NO_WRAP)
        val stored = Base64.decode(prefs.getString("hash", null)!!, Base64.NO_WRAP)
        val attempt = verifier(secret, salt, create = false)
        val matches = try { MessageDigest.isEqual(stored, attempt) }
        finally { attempt.fill(0); stored.fill(0) }
        if (!matches) {
            val failures = (prefs.getInt("failed", 0) + 1).coerceAtMost(10)
            check(prefs.edit().putInt("failed", failures).putMoment("failure", store.now()).commit())
            store.log("Incorrect passphrase")
            return Outcome.INCORRECT
        }
        prefs.edit().remove("failed").remove("failure").apply()
        synchronized(lock) {
            val now = store.now()
            val state = update(now)
            if (now.boot < 0) return Outcome.CLOCK
            val next = if (confirming) {
                if (state.phase != Phase.READY) return Outcome.EXPIRED
                approve(state, now, night) ?: return Outcome.NIGHT
            } else Ticket(now)
            check(edit(next).commit())
            store.log(when {
                confirming -> "Second approval · pause started"
                state.phase == Phase.LOCKED -> "Unlock requested · $hours hours"
                else -> "Request replaced · $hours hours"
            })
            Outcome.SAVED
        }
    }
}
