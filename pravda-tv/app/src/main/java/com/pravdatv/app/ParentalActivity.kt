package com.pravdatv.app

import android.app.DatePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.pravdatv.core.Parental
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/**
 * дети's parental setup: a birthdate, then a photo of the kid checked on the device (real camera
 * exif from this year, one face, the age roughly matching the birthdate). the photo is deleted
 * straight after the check and never leaves the device; only the result is kept.
 */
class ParentalActivity : AppCompatActivity() {
    private lateinit var app: PravdaApp
    private lateinit var list: LinearLayout
    private lateinit var estimator: AgeEstimator
    private var birth: LocalDate? = null
    private var attempt = 0
    private var photo: File? = null
    private val today get() = LocalDate.now(app.lineup.zone)

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = photo
        if (ok && f != null && f.exists()) check(FileProvider.getUriForFile(this, "$packageName.files", f)) else forgetPhoto()
    }
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) check(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Pravda_Panel)
        super.onCreate(savedInstanceState)
        app = PravdaApp.of(this)
        estimator = AgeEstimator(this)
        list = Ui.page(this, "родительский контроль")
        if (app.settings.parentalSetUp) status() else intro()
    }

    // ---------------------------------------------------------------- already set up

    private fun status() {
        Ui.clear(list)
        val s = app.settings
        val exp = s.expiresOn
        Ui.text(list, buildString {
            append(if (s.locked(today)) "включён: на этом устройстве только «правда тв: дети».\n" else "выключен.\n")
            if (exp != null) append("отключится сам $exp (ребёнку исполнится 14).\n")
            if (s.ageWhy.isNotEmpty()) append("возраст: около ${s.effectiveAge.toInt()}, ${s.ageWhy}.")
        })
        Ui.button(list, if (s.parentalOn) "выключить контроль" else "включить контроль") { s.parentalOn = !s.parentalOn; status() }
        Ui.button(list, if (s.kidNews) "новости ребёнку: разрешены" else "новости ребёнку: запрещены") { s.kidNews = !s.kidNews; status() }
        Ui.button(list, "сменить код") { PinDialog.create(this) { s.setPin(it); Ui.toast(this, "код изменён") } }
        Ui.button(list, "настроить заново (новое фото)") { s.clearParental(); intro() }
        Ui.button(list, "удалить родительский контроль") { s.clearParental(); Ui.toast(this, "удалено"); finish() }
    }

    // ---------------------------------------------------------------- setup

    private fun intro() {
        Ui.clear(list)
        attempt = 0
        Ui.text(list, "родители задают код, и ребёнок не сможет переключиться на полную версию, смотреть новости или менять настройки.\n\n" +
            "сначала дата рождения ребёнка, потом его фото. фото проверяется только на этом устройстве и сразу удаляется: оно никуда не отправляется и не сохраняется.\n\n" +
            "14 лет и старше: контроль не нужен. младше 14: решают родители. контроль отключится сам, когда ребёнку исполнится 14.")
        Ui.button(list, birth?.let { "дата рождения: $it" } ?: "указать дату рождения") { askBirth() }
    }

    private fun askBirth() {
        val d = birth ?: today.minusYears(8)
        DatePickerDialog(this, { _, y, m, day ->
            birth = LocalDate.of(y, m + 1, day)
            photoStep(null)
        }, d.year, d.monthValue - 1, d.dayOfMonth).apply {
            datePicker.maxDate = System.currentTimeMillis()
            show()
        }
    }

    private fun photoStep(message: String?) {
        Ui.clear(list)
        Ui.text(list, "дата рождения: $birth")
        if (message != null) Ui.text(list, message, warn = true)
        Ui.text(list, "сфотографируйте ребёнка камерой: лицо прямо, хороший свет, один человек в кадре. " +
            "скачанные фото и фото из мессенджеров не подойдут (у них нет данных камеры).")
        val hasCamera = packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        if (hasCamera) Ui.button(list, "сфотографировать") { shoot() }
        Ui.button(list, "выбрать фото, снятое этим или другим телефоном") { pickPhoto.launch(arrayOf("image/jpeg", "image/heic", "image/*")) }
        if (!AgeEstimator.hasModel(this)) Ui.text(list, "на этом устройстве нет модели оценки возраста: фото проверяется (камера, дата, одно лицо), а возраст берётся из даты рождения.", dim = true)
        Ui.button(list, "изменить дату рождения") { askBirth() }
    }

    private fun shoot() {
        val dir = File(cacheDir, "parental").apply { mkdirs() }
        val f = File(dir, "photo.jpg").also { it.delete() }
        photo = f
        takePhoto.launch(FileProvider.getUriForFile(this, "$packageName.files", f))
    }

    private fun check(uri: Uri) {
        val b = birth ?: return askBirth()
        Ui.clear(list)
        Ui.text(list, "проверяем фото…")
        lifecycleScope.launch {
            try {
                val metaProblem = runCatching { Parental.checkPhoto(estimator.meta(uri), today) }.getOrElse { "не удалось прочитать фото" }
                if (metaProblem != null) { photoStep(metaProblem); return@launch }
                val r = estimator.analyze(uri)
                when {
                    r.faces == 0 -> { photoStep("на фото не найдено лицо. попробуйте ещё раз."); return@launch }
                    r.faces > 1 -> { photoStep("на фото должен быть один человек."); return@launch }
                }
                attempt++
                verdict(Parental.evaluate(r.age, b, today, attempt))
            } finally {
                forgetPhoto()
            }
        }
    }

    private fun verdict(v: Parental.Verdict) {
        Ui.clear(list)
        when (v) {
            is Parental.Verdict.NoControls -> {
                Ui.text(list, "ребёнку около ${v.effectiveAge.toInt()} лет (${v.why}).\n\n14 лет и старше: родительский контроль не нужен.")
                Ui.button(list, "готово") { finish() }
            }
            is Parental.Verdict.ParentsChoose -> {
                Ui.text(list, "ребёнку около ${v.effectiveAge.toInt()} лет (${v.why}).\n\nвключить родительский контроль? он отключится сам ${v.expiresOn}.")
                var news = false
                lateinit var newsBtn: TextView
                newsBtn = Ui.button(list, "новости ребёнку: запрещены") { news = !news; newsBtn.text = if (news) "новости ребёнку: разрешены" else "новости ребёнку: запрещены" }
                Ui.button(list, "включить и задать код") {
                    PinDialog.create(this) { pin ->
                        val s = app.settings
                        s.setPin(pin)
                        s.parentalOn = true
                        s.kidNews = news
                        s.expiresOn = v.expiresOn
                        s.effectiveAge = v.effectiveAge.toFloat()
                        s.ageWhy = v.why
                        Ui.toast(this, "родительский контроль включён")
                        finish()
                    }
                }
                Ui.button(list, "не включать") { finish() }
            }
            is Parental.Verdict.Retake -> photoStep("${v.why}\nосталось попыток: ${v.attemptsLeft}")
            is Parental.Verdict.Rejected -> { Ui.text(list, v.why, warn = true); Ui.button(list, "изменить дату рождения") { askBirth() } }
        }
    }

    private fun forgetPhoto() {
        photo?.delete()
        photo = null
        File(cacheDir, "parental").listFiles()?.forEach { it.delete() }
    }

    override fun onDestroy() {
        forgetPhoto()
        super.onDestroy()
    }
}
