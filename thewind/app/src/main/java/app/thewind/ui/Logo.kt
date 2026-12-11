package app.thewind.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.thewind.R

/** the theWIND logo (drawn by jhu) */
@Composable
fun Logo(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.logo), "theWIND", modifier.height(52.dp), contentScale = ContentScale.FillHeight)
}
