package org.koitharu.kotatsu.community

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.main.ui.nav.rememberAnyDrawablePainter

@Composable
internal fun ProfileIcon(icon:Int,label:String,click:()->Unit) {
	IconButton(onClick=click) { Icon(rememberAnyDrawablePainter(icon),label,Modifier.size(23.dp)) }
}

@Composable
internal fun ProfileBar(title:String,back:()->Unit,atTop:Boolean=false,leading:@Composable RowScope.()->Unit={},actions:@Composable RowScope.()->Unit={}) {
	val inset = if (atTop) Modifier else Modifier.statusBarsPadding()
	Row(Modifier.fillMaxWidth().then(inset).height(48.dp).padding(horizontal=6.dp),
		verticalAlignment=Alignment.CenterVertically) {
		ProfileIcon(R.drawable.ic_arrow_back,"Back",back)
		leading()
		Text(title,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
		actions()
	}
}

@Composable
internal fun ProfileBanner(banner: String, gradient: Boolean) {
	Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
		// Reserve the inset in the height, letting the image and scrim cover it.
		Spacer(Modifier.statusBarsPadding().height(152.dp))
		AsyncImage(CommunityPrefs.serverUrl(LocalContext.current)+banner,null,Modifier.matchParentSize(),contentScale=ContentScale.Crop)
		val overlay = if(gradient) Brush.verticalGradient(listOf(Color.Black.copy(alpha=.56f), Color.Transparent))
			else Brush.verticalGradient(listOf(Color.Black.copy(alpha=.32f), Color.Black.copy(alpha=.32f)))
		Spacer(Modifier.matchParentSize().background(overlay))
	}
}

@Composable
internal fun ProfileSections(tabs:List<String>,selected:String,accent:Color,choose:(String)->Unit) {
	Column {
		Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceAround) {
			tabs.forEach { label ->
				Column(Modifier.weight(1f).clickable{choose(label)},horizontalAlignment=Alignment.CenterHorizontally) {
					Text(label,Modifier.padding(vertical=14.dp),fontSize=14.sp,maxLines=1,
						fontWeight=if(label==selected) FontWeight.Bold else FontWeight.Medium,
						color=if(label==selected) accent else MaterialTheme.colorScheme.onSurfaceVariant)
					Spacer(Modifier.height(3.dp).fillMaxWidth(.82f).background(if(label==selected) accent else Color.Transparent,CircleShape))
				}
			}
		}
		HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.45f))
	}
}
