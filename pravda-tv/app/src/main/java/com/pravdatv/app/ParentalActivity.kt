package com.pravdatv.app

import android.app.DatePickerDialog
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.pravdatv.core.Parental
import java.time.LocalDate

/**
 * дети's parental setup: the kid's birthdate decides. 14 or older: no controls; younger: the
 * parents choose and set a code, and the lock switches itself off on the 14th birthday.
 * (checking the age from a photo is coming later.)
 */
class ParentalActivity : AppCompatActivity() {
    private lateinit var app: PravdaApp
    private lateinit var list: LinearLayout
    private var birth: LocalDate? = null
    private val today get() = LocalDate.now(app.lineup.zone)

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Pravda_Panel)
        super.onCreate(savedInstanceState)
        app = PravdaApp.of(this)
        list = Ui.page(this, "родительский контроль")
        if (app.settings.parentalSetUp) status() else intro()
    }

    // ---------------------------------------------------------------- already set up

    private fun status() {
        Ui.clear(list)
        val s = app.settings
        val exp = s.expiresOn
        Ui.text(list, buildString {
            append(if (s.locked(today)) "включён: на этом устройстве только «ПРАВДА ТВ: дети».\n" else "выключен.\n")
            if (exp != null) append("отключится сам $exp (ребёнку исполнится 14).\n")
            if (s.ageWhy.isNotEmpty()) append("возраст: ${s.effectiveAge.toInt()}, ${s.ageWhy}.")
        })
        Ui.button(list, if (s.parentalOn) "выключить контроль" else "включить контроль") { s.parentalOn = !s.parentalOn; status() }
        Ui.button(list, if (s.kidNews) "новости ребёнку: разрешены" else "новости ребёнку: запрещены") { s.kidNews = !s.kidNews; status() }
        Ui.button(list, "сменить код") { PinDialog.create(this) { s.setPin(it); Ui.toast(this, "код изменён") } }
        Ui.button(list, "настроить заново") { s.clearParental(); intro() }
        Ui.button(list, "удалить родительский контроль") { s.clearParental(); Ui.toast(this, "удалено"); finish() }
    }

    // ---------------------------------------------------------------- setup

    private fun intro() {
        Ui.clear(list)
        Ui.text(list, "родители задают код, и ребёнок не сможет переключиться на полную версию, смотреть новости или менять настройки.\n\n" +
            "14 лет и старше: контроль не нужен. младше 14: решают родители. контроль отключится сам, когда ребёнку исполнится 14.")
        Ui.button(list, birth?.let { "дата рождения: $it" } ?: "указать дату рождения ребёнка") { askBirth() }
        Ui.text(list, "проверка возраста по фото: скоро", dim = true)
    }

    private fun askBirth() {
        val d = birth ?: today.minusYears(8)
        DatePickerDialog(this, { _, y, m, day ->
            birth = LocalDate.of(y, m + 1, day)
            verdict(Parental.evaluate(null, birth!!, today, 1))
        }, d.year, d.monthValue - 1, d.dayOfMonth).apply {
            datePicker.maxDate = System.currentTimeMillis()
            show()
        }
    }

    private fun verdict(v: Parental.Verdict) {
        Ui.clear(list)
        when (v) {
            is Parental.Verdict.NoControls -> {
                Ui.text(list, "ребёнку ${v.effectiveAge.toInt()} лет.\n\n14 лет и старше: родительский контроль не нужен.")
                Ui.button(list, "готово") { finish() }
                Ui.button(list, "изменить дату рождения") { askBirth() }
            }
            is Parental.Verdict.ParentsChoose -> {
                Ui.text(list, "ребёнку ${v.effectiveAge.toInt()} лет.\n\nвключить родительский контроль? он отключится сам ${v.expiresOn}.")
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
                Ui.button(list, "изменить дату рождения") { askBirth() }
                Ui.button(list, "не включать") { finish() }
            }
            // with the birthdate alone there are no retakes
            is Parental.Verdict.Retake -> intro()
            is Parental.Verdict.Rejected -> { Ui.text(list, v.why, warn = true); Ui.button(list, "изменить дату рождения") { askBirth() } }
        }
    }
}
