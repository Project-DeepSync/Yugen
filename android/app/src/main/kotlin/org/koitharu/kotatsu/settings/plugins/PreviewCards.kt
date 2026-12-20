package org.koitharu.kotatsu.settings.plugins

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.*
import org.koitharu.kotatsu.main.ui.nav.rememberAnyDrawablePainter

@Composable
internal fun PreviewCard(title: String, caption: String, active: Boolean, click: () -> Unit,
	action: String? = null, preview: @Composable () -> Unit) {
	val cs = MaterialTheme.colorScheme
	val shape = RoundedCornerShape(UiPackRuntime.radius.dp)
	Surface(onClick = click, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics { selected = active },
		shape = shape, color = cs.surfaceContainer, contentColor = cs.onSurface,
		border = BorderStroke(1.dp, if (active) cs.primary else cs.outlineVariant.copy(.45f))) {
		Column(Modifier.padding(12.dp)) {
			Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(
				lerp(cs.surface, cs.primary, if (active) .23f else .11f), cs.surface)), shape)
				.padding(12.dp).heightIn(min = 60.dp), contentAlignment = Alignment.Center) { preview() }
			Row(Modifier.padding(start = 4.dp, top = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
				Column(Modifier.weight(1f)) {
					Text(title, style = MaterialTheme.typography.titleMedium)
					Text(caption, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
				}
				if (action != null) Text(action, Modifier.padding(start = 6.dp), color = cs.primary, style = MaterialTheme.typography.labelLarge)
				else if (active) Icon(rememberAnyDrawablePainter(R.drawable.ic_check), null, tint = cs.primary)
			}
		}
	}
}

@Composable
internal fun IconStrip(set: NavIconSet?) {
	Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
		listOf(NavItem.HOME to R.drawable.ic_home_rounded, NavItem.FAVORITES to R.drawable.ic_favourites_selector,
			NavItem.EXPLORE to R.drawable.ic_explore_selector, NavItem.HISTORY to R.drawable.ic_history_selector).forEach { (item, fallback) ->
			Icon(rememberAnyDrawablePainter(set?.iconFor(item) ?: fallback), null, Modifier.size(28.dp))
		}
	}
}

@Composable
internal fun MotionSample(style: ListAnimStyle, enabled: Boolean, motion: Components.Motion? = null) {
	var replay by remember { mutableIntStateOf(0) }
	val fraction = remember { Animatable(1f) }
	LaunchedEffect(replay, enabled, style) {
		if (enabled) {
			fraction.snapTo(0f)
			fraction.animateTo(1f, tween((motion?.duration?.toInt() ?: 360) + 140))
		} else fraction.snapTo(1f)
	}
	Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
		repeat(4) { i ->
			Spacer(Modifier.weight(1f).height(60.dp).graphicsLayer {
				val remaining = 1f - (fraction.value * 1.4f - .13f * i).coerceIn(0f, 1f)
				alpha = 1f - remaining * (1f - (motion?.alpha ?: 0f))
				if (motion == null && style == ListAnimStyle.RISE) translationY = remaining * 16.dp.toPx()
				val start = motion?.scale ?: if (style == ListAnimStyle.ZOOM) .65f else 1f
				scaleX = 1f - remaining * (1f - start)
				scaleY = scaleX
				rotationZ = remaining * (motion?.rotation ?: 0f)
			}.background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(.95f - .12f * i),
				MaterialTheme.colorScheme.secondaryContainer)), RoundedCornerShape(if (UiPackRuntime.grounded) 2.dp else 9.dp)))
		}
		IconButton(onClick = { replay++ }, enabled = enabled) {
			Icon(rememberAnyDrawablePainter(R.drawable.ic_play_circle), "Replay preview")
		}
	}
}
