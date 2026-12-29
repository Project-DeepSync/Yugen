package org.koitharu.kotatsu.settings.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.core.prefs.UiPackRuntime

@Composable
internal fun PreferenceDeck(options: List<Pair<Int, String>>, active: Int, select: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val angular = UiPackRuntime.angularSettings
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(if (angular) 4.dp else 26.dp))
        .then(if (UiPackRuntime.screenGradient) Modifier.background(Brush.linearGradient(listOf(colors.primary.copy(alpha = .14f), settingsCardColor()))) else Modifier.background(settingsCardColor()))
        .padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.indices.chunked(3).forEach { group ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                group.forEach { index ->
                    val (icon, label) = options[index]
                    val selected = index == active
                    val ink = if (selected) colors.onPrimary else colors.onSurface
                    val bg = if (selected) colors.primary else colors.surface.copy(alpha = .58f)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(if (angular) 2.dp else 19.dp))
                        .background(bg).clickable { select(index) }.padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(painterResource(icon), null, tint = if (selected) ink else colors.primary, modifier = Modifier.size(22.dp))
                        Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
