package app.ruslavsky

import android.app.Application
import app.ruslavsky.course.Course
import app.ruslavsky.data.Lexicon
import app.ruslavsky.data.Repository
import app.ruslavsky.data.RuslavskyDb

class RuslavskyApp : Application() {
    val lexicon by lazy { Lexicon.parse(asset("dictionary.json")) }
    val course by lazy { Course.parse(asset("course.json")) }
    val repository by lazy { Repository(RuslavskyDb.create(this), lexicon, course) }

    private fun asset(name: String) = assets.open(name).bufferedReader().use { it.readText() }
}
