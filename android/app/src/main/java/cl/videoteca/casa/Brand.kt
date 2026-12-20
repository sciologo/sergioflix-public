package cl.videoteca.casa

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val BrandRed = Color(0xFFE53D49)
val BrandBlack = Color(0xFF0A0A0B)

/** El icono del sistema y las pantallas comparten el mismo recurso de doble pliegue. */
@Composable
fun BrandMark(size: Dp = 64.dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.brand_symbol), null, modifier.size(size))
}

@Composable
fun BrandWordmark(size: androidx.compose.ui.unit.TextUnit = 34.sp) {
    val height = with(LocalDensity.current) { size.toDp() * .8f }
    Image(painterResource(R.drawable.brand_name), "SergioFlix",
        Modifier.height(height).aspectRatio(1158f / 136f))
}

/** Pantalla negra de marca: se usa entre transmisiones, al cargar y mientras no hay video. */
@Composable
fun BrandScreen(message: String = "", showProgress: Boolean = true, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(BrandBlack), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Una entrada breve por pantalla, independiente del progreso de la reproducción.
            val entrada = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                entrada.animateTo(1f, tween(520, easing = CubicBezierEasing(.23f, 1f, .32f, 1f)))
            }
            BrandMark(size = 76.dp, modifier = Modifier.graphicsLayer {
                alpha = entrada.value
                scaleX = .90f + .10f * entrada.value
                scaleY = scaleX
            })
            Spacer(Modifier.height(18.dp))
            BrandWordmark()
            if (showProgress) CircularProgressIndicator(color = BrandRed, strokeWidth = 3.dp,
                modifier = Modifier.padding(top = 30.dp).size(30.dp))
            if (message.isNotBlank()) Text(message, color = Color(0xFFB9B8BE), fontSize = 13.sp,
                modifier = Modifier.padding(top = 22.dp, start = 32.dp, end = 32.dp))
        }
    }
}
