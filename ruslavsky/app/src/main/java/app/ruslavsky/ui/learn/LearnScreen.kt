package app.ruslavsky.ui.learn

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.ruslavsky.ui.ScreenTitle
import app.ruslavsky.ui.app
import app.ruslavsky.ui.course.CourseMap

@Composable
fun LearnScreen(onOpenCourse: (String) -> Unit, onOpenDictionary: () -> Unit) {
    val app = app()
    val done by app.repository.courseDone.collectAsState(initial = null)
    Column {
        ScreenTitle("руславский", "здрав буди, друже!", flag = true, onOpenDictionary = onOpenDictionary)
        // wait for the database, so the map opens where you left off
        done?.let { CourseMap(app.course, it, onOpenCourse) }
    }
}
