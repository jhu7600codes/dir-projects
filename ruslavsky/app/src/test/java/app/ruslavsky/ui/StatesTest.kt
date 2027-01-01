package app.ruslavsky.ui

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h786dp-xhdpi")
class StatesTest : AppTest() {
    @Test
    fun `nothing learned yet`() {
        start()
        tap("карточки")
        waitFor("пока нечего повторять")
        tap("викторина")
        waitFor("пройди первый урок")
    }

    @Test
    fun `the whole course done`() {
        finish(*app.course.lessons.map { it.id }.toTypedArray())
        start()
        waitFor("повторять")
        shot("11-end")
        tap("повторять")
        waitFor("проверить")
    }

    @Test
    @Config(qualifiers = "w393dp-h786dp-night-xhdpi")
    fun `dark theme`() {
        finish("m1-l1", "m1-l2")
        start()
        waitFor("он и она")
        shot("12-dark")
    }
}
