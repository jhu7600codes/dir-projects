package com.pravdatv.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * the rules behind дети's parental controls. no android in here, so all of it is unit tested.
 * the photo itself never gets here: the app reads the exif and estimates the age on the device
 * and passes only those numbers in.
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
                why = "по дате рождения (оценка по фото недоступна на этом устройстве)"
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

    /** what the photo's exif has to say, read on the device */
    data class PhotoMeta(
        val make: String?,
        val model: String?,
        /** exif DateTimeOriginal, "yyyy:MM:dd HH:mm:ss" */
        val takenAt: String?,
        val software: String?,
    )

    /** apps whose name in the exif means the photo went through them, not straight from a camera */
    private val notACamera = listOf("telegram", "whatsapp", "vk", "vkontakte", "instagram", "photoshop", "gimp", "canva", "snapseed", "picsart", "midjourney", "dall", "stable diffusion", "firefly")

    /** null when the photo is fine, else why it's not */
    fun checkPhoto(meta: PhotoMeta, today: LocalDate): String? {
        if (meta.make.isNullOrBlank() || meta.model.isNullOrBlank())
            return "у фото нет данных камеры. сделайте новое фото камерой телефона (не скачанное и не из мессенджера)."
        val sw = meta.software?.lowercase().orEmpty()
        if (notACamera.any { it in sw }) return "фото прошло через ${meta.software}. нужно фото прямо с камеры."
        val taken = meta.takenAt?.let {
            runCatching { LocalDate.parse(it.take(10), DateTimeFormatter.ofPattern("yyyy:MM:dd")) }.getOrNull()
        } ?: return "у фото нет даты съёмки. сделайте новое фото камерой."
        if (taken.isAfter(today.plusDays(1))) return "дата съёмки в будущем"
        if (taken.year != today.year) return "фото должно быть сделано в этом году (${today.year})"
        return null
    }

    fun newSalt(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun hashPin(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray()).joinToString("") { "%02x".format(it) }

    fun validPin(pin: String) = pin.length in 4..8 && pin.all { it.isDigit() }
}
