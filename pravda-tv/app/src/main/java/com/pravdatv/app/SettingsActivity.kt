package com.pravdatv.app

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

class SettingsActivity : AppCompatActivity() {
    private lateinit var app: PravdaApp
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Pravda_Panel)
        super.onCreate(savedInstanceState)
        app = PravdaApp.of(this)
        list = Ui.page(this, "настройки")
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private val newsAlias get() = ComponentName(this, "$packageName.NewsOnly")

    private fun build() {
        Ui.clear(list)
        val s = app.settings
        Ui.button(list, "качество: до ${s.maxHeight}p") { s.maxHeight = if (s.maxHeight == 1080) 720 else 1080; build() }
        Ui.button(list, "срочные новости поверх каналов: " + if (s.breakingNews) "вкл" else "выкл") { s.breakingNews = !s.breakingNews; build() }
        val aliasOn = packageManager.getComponentEnabledSetting(newsAlias) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        Ui.button(list, "значок «только новости» в меню: " + if (aliasOn) "есть" else "нет") {
            packageManager.setComponentEnabledSetting(
                newsAlias,
                if (aliasOn) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            build()
        }
        Ui.button(list, "родительский контроль (дети): " + when {
            !s.parentalSetUp -> "не настроен"
            s.locked(LocalDate.now(app.lineup.zone)) -> "включён"
            else -> "выключен"
        }) { startActivity(Intent(this, ParentalActivity::class.java)) }
        Ui.button(list, "собрать программу на сегодня заново") { rebuild() }
        Ui.button(list, "проверить голос") { (speaker ?: Speaker(this).also { speaker = it }).say("Правда ТВ. Проверка голоса. Раз, два, три.") { build() } }
        if (File(filesDir, "voice-busy").exists()) Ui.button(list, "denis упал, попробовать его снова") {
            File(filesDir, "voice-busy").delete(); restart()
        }
        Ui.button(list, "скопировать журнал голоса") {
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            cm.setPrimaryClip(android.content.ClipData.newPlainText("журнал голоса", "версия ${BuildConfig.VERSION_NAME}\n" + VoiceLog.text()))
            android.widget.Toast.makeText(this, "скопировано", android.widget.Toast.LENGTH_SHORT).show()
        }
        Ui.text(list, "журнал голоса:\n" + VoiceLog.apply { init(this@SettingsActivity) }.text().lines().takeLast(25).joinToString("\n"), dim = true)
        Ui.text(list, "эфир идёт по московскому времени, у всех одновременно. часы устройства поправлены на ${app.clock.offsetMs} мс.\n" +
            "видео берутся с youtube напрямую (без плеера и рекламы youtube), а если youtube не отдаёт ссылку, через зеркала invidious / piped.\n" +
            "версия ${BuildConfig.VERSION_NAME}", dim = true)
    }

    /** drops today's cached plan and video lists, and restarts the tv so it builds them fresh */
    private fun rebuild() {
        lifecycleScope.launch {
            val dir = File(filesDir, "tv")
            File(dir, "plan").deleteRecursively()
            File(dir, "catalog").deleteRecursively()
            restart()
        }
    }

    private var speaker: Speaker? = null

    override fun onDestroy() {
        speaker?.release()
        super.onDestroy()
    }

    private fun restart() {
        run {
            val i = packageManager.getLaunchIntentForPackage(packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
            Runtime.getRuntime().exit(0)
        }
    }
}
