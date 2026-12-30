package org.koitharu.kotatsu.settings.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.UiPackRuntime

@Composable
internal fun QuickSheetTitle(title: String, icon: Int = R.drawable.ic_close, action: String = "Close", click: () -> Unit) {
	Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
		Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
		IconButton(click) { Icon(painterResource(icon), action, Modifier.size(22.dp)) }
	}
}

@Composable
internal fun QuickChoices(labels: List<String>, selected: Int, choose: (Int) -> Unit) {
	val colors = MaterialTheme.colorScheme
	val radius = if (UiPackRuntime.angularLibrary) 0.dp else 20.dp
	Row(
		Modifier.fillMaxWidth().selectableGroup().clip(RoundedCornerShape(radius))
			.background(colors.onSurface.copy(alpha = .065f)).padding(4.dp).height(IntrinsicSize.Min),
	) {
		labels.forEachIndexed { index, label ->
			val active = selected == index
			val fill = androidx.compose.animation.animateColorAsState(if (active) colors.primary else Color.Transparent)
			Box(
				Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp).clip(RoundedCornerShape(radius * .8f))
					.background(fill.value).selectable(active, role = Role.Tab) { choose(index) }.padding(6.dp),
				contentAlignment = Alignment.Center,
			) {
				Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
					textAlign = TextAlign.Center, color = if (active) colors.onPrimary else colors.onSurfaceVariant)
			}
		}
	}
}

@Composable
internal fun QuickLink(icon: Int, title: String, summary: String? = null, click: () -> Unit) {
	SettingsItem(title = title, icon = icon, subtitle = summary, onClick = click,
		trailing = { Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp)) })
}
