// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.getTransitionAnimationScale

@Composable
internal fun PremiumBrandCard() {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(shape)
            .drawWithCache {
                val sapphire = Brush.linearGradient(listOf(Color(0xFF0C1527), Color(0xFF172C4E), Color(0xFF2863DA)),
                    start = Offset.Zero, end = Offset(size.width, size.height))
                val arc = Path().apply {
                    moveTo(size.width * .45f, size.height)
                    quadraticBezierTo(size.width * .72f, -size.height * .35f, size.width, size.height * .30f)
                    lineTo(size.width, size.height)
                    close()
                }
                val glow = Brush.linearGradient(listOf(Color.Transparent, Color(0xFFE5E9F1).copy(alpha = .16f)),
                    start = Offset(size.width * .5f, 0f), end = Offset(size.width, size.height))
                onDrawBehind {
                    drawRect(sapphire)
                    drawPath(arc, glow)
                }
            }.padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Image(painterResource(R.drawable.mangoloads_brand_small), null, Modifier.size(44.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("brrBoard", color = Color(0xFFF7F9FC), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text("Personal. On-device. Yours.", color = Color(0xFFE5E9F1), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun PremiumMetalIcon(star: Boolean, modifier: Modifier = Modifier) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    var resumed by remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val phase = remember { Animatable(-1f) }
    // One entrance sweep. No infinite or background animation.
    LaunchedEffect(resumed) {
        phase.snapTo(-1f)
        if (resumed && getTransitionAnimationScale(context) > 0f && !helium314.keyboard.latin.VisualPowerPolicy.suppressOptional(context))
            phase.animateTo(2f, tween(650))
    }
    Box(modifier.clip(RoundedCornerShape(9.dp)).drawWithCache {
        val s = size.minDimension
        val outline = Path().apply {
            if (star) {
                for (i in 0 until 10) {
                    val angle = (i * Math.PI / 5 - Math.PI / 2)
                    val radius = s * if (i % 2 == 0) .44f else .20f
                    val x = size.width / 2 + (kotlin.math.cos(angle) * radius).toFloat()
                    val y = size.height / 2 + (kotlin.math.sin(angle) * radius).toFloat()
                    if (i == 0) moveTo(x,y) else lineTo(x,y)
                }
                close()
            }
        }
        val metal = Brush.linearGradient(listOf(Color(0xFFFFE9B8), Color(0xFFE5B86B), Color(0xFF956422)),
            start = Offset.Zero, end = Offset(size.width, size.height))
        val sweep = Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .36f), Color.Transparent),
            startX = 0f, endX = s * .60f)
        onDrawBehind {
            if (star) drawPath(outline, metal) else drawRect(metal)
            val x = phase.value
            if (resumed && x in -0.6f..1f) translate(left = x * s) {
                drawRect(sweep, size = androidx.compose.ui.geometry.Size(s * .60f, size.height))
            }
        }
    }, contentAlignment = Alignment.Center) {
        if (!star) Text("info", fontFamily = materialSymbols, color = Color(0xFF101A2A))
    }
}
