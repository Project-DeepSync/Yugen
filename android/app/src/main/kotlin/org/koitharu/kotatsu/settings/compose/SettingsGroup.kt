package org.koitharu.kotatsu.settings.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.core.prefs.UiPackRuntime
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Per-position corner radius — 24dp outer edges, 4dp internal seams. */
fun groupItemShape(index: Int, total: Int): Shape = when {
	org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularSettings -> RoundedCornerShape(2.dp)
    total <= 1 -> RoundedCornerShape(24.dp)
	index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
	index == total - 1 -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
	else -> RoundedCornerShape(4.dp)
}

data class GroupItemPosition(val index: Int, val total: Int) {
	val shape: Shape get() = groupItemShape(index, total)
}

class SettingsGroupScope {
	internal val items = mutableListOf<@Composable (GroupItemPosition) -> Unit>()
	fun item(content: @Composable (GroupItemPosition) -> Unit) {
		items += content
	}
}

/** Zangetsu's card fill: the page colour with 6% (4% in light) of the text colour on top; Getsu keeps its own near-black. */
@Composable
fun settingsCardColor(): Color {
	val cs = MaterialTheme.colorScheme
	val dark = (cs.surface.red * 0.299f + cs.surface.green * 0.587f + cs.surface.blue * 0.114f) < 0.5f
	if (dark && UiPackRuntime.angularSettings) return Color(0xFF131319)
	return cs.onSurface.copy(alpha = if (dark) 0.06f else 0.04f).compositeOver(cs.surface)
}

/**
 * Zangetsu-style settings block, shared by every UI pack: an optional section label (3.5dp accent bar, semibold title)
 * above ONE rounded card (22dp, hairline border) of flat rows split by inset dividers.
 */
@Composable
fun SettingsGroup(
	modifier: Modifier = Modifier,
	title: String? = null,
	content: SettingsGroupScope.() -> Unit,
) {
	val scope = SettingsGroupScope()
	scope.content()
	val cs = MaterialTheme.colorScheme
	Column(modifier = modifier) {
		if (title != null) {
			SettingsSectionName(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp))
		}
		val total = scope.items.size
		Surface(
			shape = if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularSettings) RoundedCornerShape(2.dp) else RoundedCornerShape(22.dp),
			color = settingsCardColor(),
            contentColor = cs.onSurface,
			border = BorderStroke(1.dp, cs.onSurface.copy(alpha = 0.07f)),
		) {
			Column {
				scope.items.forEachIndexed { i, render ->
					CompositionLocalProvider(LocalSettingsFlat provides true, LocalSettingsRowIndex provides i) {
						render(GroupItemPosition(index = i, total = total))
					}
				}
			}
		}
	}
}

@Composable
internal fun SettingsSectionName(title: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(
				modifier = modifier,
				verticalAlignment = Alignment.CenterVertically,
			) {
				Box(Modifier.size(width = 3.5.dp, height = 16.dp).clip(RoundedCornerShape(50)).background(cs.primary))
				Spacer(Modifier.width(10.dp))
				Text(
					text = title,
					style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp, letterSpacing = (-0.1).sp),
					fontWeight = FontWeight.SemiBold,
					color = cs.onSurface,
				)
			}
}
