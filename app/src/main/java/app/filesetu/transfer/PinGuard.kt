package app.filesetu.transfer

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Slows down PIN guessing. After 5 wrong PINs a client waits a minute, then two, four ... up to 15.
 * After 20 wrong PINs from everybody together the phone shows a new PIN; the waiting goes on.
 */
class PinGuard(private val clock: () -> Long, private val newPinNeeded: () -> Unit) {
    enum class Verdict { OK, WRONG, WAIT }

    private class Client(var wrong: Int = 0, var waitMs: Long = 0, var until: Long = 0, var last: Long = 0)

    private val clients = HashMap<String, Client>()
    private var total = 0

    @Synchronized
    fun check(who: String, pin: String, expected: String): Verdict {
        val now = clock()
        clients.values.removeAll { now - it.last > FORGET_MS }
        val c = clients.getOrPut(who) { Client() }
        if (now < c.until) return Verdict.WAIT
        c.last = now
        if (expected.isNotEmpty() && same(pin, expected)) {
            clients.remove(who)
            return Verdict.OK
        }
        if (++c.wrong >= 5) {
            c.wrong = 0
            c.waitMs = (c.waitMs * 2).coerceIn(FIRST_WAIT_MS, 15 * FIRST_WAIT_MS)
            c.until = now + c.waitMs
        }
        if (++total >= 20) {
            total = 0
            newPinNeeded()
        }
        return Verdict.WRONG
    }

    @Synchronized
    fun secondsToWait(who: String): Long =
        (((clients[who]?.until ?: 0) - clock() + 999) / 1000).coerceAtLeast(0)

    companion object {
        private const val FIRST_WAIT_MS = 60_000L
        private const val FORGET_MS = 60 * 60_000L

        fun same(a: String, b: String): Boolean = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

        /** Four digits 0-9. `String.format` would use the phone's own digits, e.g. १२३४ in Marathi. */
        fun newPin(rng: SecureRandom): String = CharArray(4) { '0' + rng.nextInt(10) }.concatToString()

        /** Digits of any script as 0-9; everything else is dropped. */
        fun asciiDigits(s: String): String =
            s.mapNotNull { Character.digit(it, 10).takeIf { d -> d >= 0 } }.joinToString("")
    }
}
