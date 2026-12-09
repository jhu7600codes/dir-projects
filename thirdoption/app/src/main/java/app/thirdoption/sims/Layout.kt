package app.thirdoption.sims

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

// tiny helper so sims can place things by fraction of the space they have
@Composable
fun BoxWithSize(modifier: Modifier = Modifier.fillMaxSize(), content: @Composable (Dp, Dp) -> Unit) {
    BoxWithConstraints(modifier) { content(maxWidth, maxHeight) }
}
