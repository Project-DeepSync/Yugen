package org.koitharu.kotatsu.main.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.viewinterop.AndroidView
import android.graphics.Canvas
import android.view.View
import android.view.ViewTreeObserver
import org.koitharu.kotatsu.R

@Composable
internal fun DockGlass(url: String?, shape: Shape, modifier: Modifier) {
    if (url == null || android.os.Build.VERSION.SDK_INT < 31) return
    AndroidView(modifier = modifier.clip(shape), factory = { FeedGlass(it) },
        update = { it.invalidate() })
}

@androidx.annotation.RequiresApi(31)
private class FeedGlass(context: android.content.Context) : View(context), ViewTreeObserver.OnScrollChangedListener {
    private val origin = IntArray(2)
    private val here = IntArray(2)
    init {
        val radius = 11f * resources.displayMetrics.density
        setRenderEffect(android.graphics.RenderEffect.createBlurEffect(radius, radius, android.graphics.Shader.TileMode.CLAMP))
        // The translucent surface is composited separately. Keep the blurred copy opaque
        // so the sharp feed cannot bleed through it.
        alpha = 1f
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(this)
    }
    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(this)
        super.onDetachedFromWindow()
    }
    override fun onScrollChanged() = postInvalidateOnAnimation()
    override fun onDraw(canvas: Canvas) {
        val feed = rootView.findViewById<View>(R.id.container) ?: return
        if (!canvas.isHardwareAccelerated || feed !is androidx.fragment.app.FragmentContainerView) return
        feed.getLocationInWindow(origin)
        getLocationInWindow(here)
        val save = canvas.save()
        canvas.translate((origin[0] - here[0]).toFloat(), (origin[1] - here[1]).toFloat())
        feed.draw(canvas)
        canvas.restoreToCount(save)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun GetsuDock(items: List<FloatingNavBarItem>, active: Int, resume: String?, bottomPixels: Int,
    onSelect: (Int) -> Unit, onResume: () -> Unit, onDetails: () -> Unit) {
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    val pack = org.koitharu.kotatsu.core.prefs.UiPackRuntime
    val ink = when {
        !androidx.compose.foundation.isSystemInDarkTheme() -> Color.White
        pack.amoled -> Color.Black
        else -> colors.surface
    }
    val silver = if (ink == Color.Black) Color.White else if (ink == Color.White) Color.Black else colors.onSurface
    val line = silver.copy(alpha = .13f)
    val marker = if (kotlin.math.abs(accent.luminance() - ink.luminance()) < .16f) androidx.compose.ui.graphics.lerp(accent, silver, .62f) else accent
    Column(Modifier.fillMaxWidth().background(ink)) {
        if (!resume.isNullOrBlank()) {
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(line))
            Row(Modifier.fillMaxWidth().height(42.dp).background(ink)
                .combinedClickable(onClick = onResume, onLongClick = onDetails).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("QUICK RESUME", color = accent, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold, modifier = Modifier.background(accent.copy(alpha = .16f)).padding(horizontal = 6.dp, vertical = 3.dp))
                Text(resume, color = silver, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(Modifier.size(24.dp).background(accent), contentAlignment = Alignment.Center) {
                    Text("▶", color = androidx.compose.material3.MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp)
                }
            }
        }
        val safeBottom = with(androidx.compose.ui.platform.LocalDensity.current) { bottomPixels.toDp() }
        Row(Modifier.fillMaxWidth().height(56.dp + safeBottom)) {
            items.forEachIndexed { index, item ->
                if (index > 0) Spacer(Modifier.width(1.dp).fillMaxHeight().background(line))
                val current = item.id == active
                val tint by androidx.compose.animation.animateColorAsState(
                    if (current) marker else silver.copy(alpha = .72f), label = "Getsu tab tint",
                )
                val progress by androidx.compose.animation.core.animateFloatAsState(
                    if (current) 1f else 0f, label = "Getsu tab emphasis",
                )
                val label = when (item.id) {
                    R.id.nav_home -> "INDEX"
                    R.id.nav_favorites -> "SAVED"
                    else -> stringResource(item.titleRes).uppercase()
                }
                Box(Modifier.weight(1f).fillMaxHeight().clickable { onSelect(item.id) }
                    .semantics { selected = current; role = Role.Tab }, contentAlignment = Alignment.Center) {
                    Spacer(Modifier.align(Alignment.TopCenter).fillMaxWidth().height((1f + progress).dp).background(androidx.compose.ui.graphics.lerp(line, marker, progress)))
                    Column(Modifier.padding(bottom = safeBottom), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        NavIcon(item.icon, current, { tint }, Modifier.size(20.dp))
                        Text(label, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp,
                            color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (item.badgeCount != 0) Spacer(Modifier.align(Alignment.TopEnd).padding(8.dp).size(5.dp).background(accent))
                }
            }
        }
    }
}
