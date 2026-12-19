package com.pravdatv.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * the rules behind дети's parental controls. no android in here, so all of it is unit tested.
 * for now the age comes from the birthdate alone; the photo age estimate is coming later and
 * plugs in as [evaluate]'s estimatedAge.
 */
object Parental {
    const val ADULT_AGE = 14.0
    /** how far the face estimate may be from the birthdate before we ask for another photo */
    const val TOLERANCE_YEARS = 2.5
    const val MAX_ATTEMPTS = 3

    sealed class Verdict {
        /** 14 or older: дети has no lock, the kid gets the full app */
        data class NoControls(val effectiveAge: Double, val why: String) : Verdict()
        /** younger than 14: the parents choose. the lock switches itself off on [expiresOn]. */
        data class ParentsChoose(val effectiveAge: Double, val expiresOn: LocalDate, val why: String) : Verdict()
        data class Retake(val why: String, val attemptsLeft: Int) : Verdict()
        data class Rejected(val why: String) : Verdict()
    }

    /**
     * [estimatedAge] is null when the device has no age model; then the birthdate alone decides.
     * [attempt] counts photos so far, starting at 1.
     */
    fun evaluate(estimatedAge: Double?, birthDate: LocalDate, today: LocalDate, attempt: Int): Verdict {
        if (birthDate.isAfter(today)) return Verdict.Rejected("дата рождения в будущем")
        val byBirth = yearsBetween(birthDate, today)
        if (byBirth > 100) return Verdict.Rejected("дата рождения не подходит")

        val effective: Double
        val why: String
        when {
            estimatedAge == null -> {
                effective = byBirth
                why = "по дате рождения"
            }
            kotlin.math.abs(estimatedAge - byBirth) <= TOLERANCE_YEARS -> {
                effective = byBirth
                why = "фото совпадает с датой рождения"
            }
            attempt < MAX_ATTEMPTS -> return Verdict.Retake(
                "фото и дата рождения не совпадают (по фото около ${estimatedAge.toInt()}, по дате ${byBirth.toInt()}). сделайте фото ещё раз: лицо прямо, хороший свет.",
                MAX_ATTEMPTS - attempt,
            )
            else -> {
                // still way off after the retakes: neither number is trusted alone (a 21-year-old
                // put on family link as a kid, or a bad estimate), so the two are averaged
                effective = (estimatedAge + byBirth) / 2
                why = "фото и дата рождения так и не совпали, взято среднее"
            }
        }
        if (effective >= ADULT_AGE) return Verdict.NoControls(effective, why)
        val daysLeft = ((ADULT_AGE - effective) * 365.25).toLong()
        return Verdict.ParentsChoose(effective, today.plusDays(daysLeft), why)
    }

    fun yearsBetween(from: LocalDate, to: LocalDate): Double = ChronoUnit.DAYS.between(from, to) / 365.25

    fun newSalt(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun hashPin(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray()).joinToString("") { "%02x".format(it) }

    fun validPin(pin: String) = pin.length in 4..8 && pin.all { it.isDigit() }
}
