// Adapted from DropSauce ExploreScreen.kt, HuzaifaKhalid1311/DropSauce b93ff594 (GPL-3.0).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.koitharu.kotatsu.explore.ui.adapter

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import org.koitharu.kotatsu.R

private val OuterCorner = 24.dp
private val QuickInnerCorner = 6.dp
private val JoinedGap = 2.dp

@Composable
internal fun LibraryActions(isWide: Boolean, local: () -> Unit, bookmarks: () -> Unit, downloads: () -> Unit) {
	val colors = MaterialTheme.colorScheme
	Row(
		modifier = Modifier.fillMaxWidth(),
		horizontalArrangement = Arrangement.spacedBy(JoinedGap),
	) {
		QuickButton(
			title = R.string.local_storage,
			icon = R.drawable.ic_storage,
			shape = MaterialShapes.Cookie9Sided,
			badgeContainer = colors.primaryContainer,
			badgeContent = colors.onPrimaryContainer,
			startCorner = OuterCorner,
			endCorner = QuickInnerCorner,
			onClick = local,
			isWide = isWide,
		)
		QuickButton(
			title = R.string.bookmarks,
			icon = R.drawable.ic_bookmark,
			shape = MaterialShapes.Clover4Leaf,
			badgeContainer = colors.secondaryContainer,
			badgeContent = colors.onSecondaryContainer,
			startCorner = QuickInnerCorner,
			endCorner = QuickInnerCorner,
			onClick = bookmarks,
			isWide = isWide,
		)
		QuickButton(
			title = R.string.downloads,
			icon = R.drawable.ic_download,
			shape = MaterialShapes.Pentagon,
			// Tertiary is a deliberately different hue, so blend the other two to stay in the same family.
			badgeContainer = lerp(colors.primaryContainer, colors.secondaryContainer, 0.5f),
			badgeContent = lerp(colors.onPrimaryContainer, colors.onSecondaryContainer, 0.5f),
			startCorner = QuickInnerCorner,
			endCorner = OuterCorner,
			onClick = downloads,
			isWide = isWide,
		)
	}
}

@Composable
private fun RowScope.QuickButton(
	@StringRes title: Int,
	@DrawableRes icon: Int,
	shape: RoundedPolygon,
	badgeContainer: Color,
	badgeContent: Color,
	startCorner: Dp,
	endCorner: Dp,
	onClick: () -> Unit,
	isWide: Boolean,
) {
	val interactionSource = remember { MutableInteractionSource() }
	val isPressed by interactionSource.collectIsPressedAsState()
	val motion = MaterialTheme.motionScheme
	val inner by animateDpAsState(
		targetValue = if (isPressed) 18.dp else QuickInnerCorner,
		animationSpec = motion.fastSpatialSpec(),
		label = "quickCorner",
	)
	// The M3 button group's 15% expansion; the others give up the space.
	val weight by animateFloatAsState(
		targetValue = if (isPressed) 1.15f else 1f,
		animationSpec = motion.fastSpatialSpec(),
		label = "quickWeight",
	)
	val start = if (startCorner == QuickInnerCorner) inner else startCorner
	val end = if (endCorner == QuickInnerCorner) inner else endCorner
	val morph = remember(shape) { Morph(shape, MaterialShapes.Circle) }
	val progress = remember { Animatable(0f) }
	LaunchedEffect(isPressed) {
		progress.animateTo(if (isPressed) 1f else 0f, motion.fastSpatialSpec())
	}
	Surface(
		onClick = onClick,
		modifier = Modifier.weight(weight),
		shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
		color = MaterialTheme.colorScheme.surfaceContainer,
		interactionSource = interactionSource,
	) {
		val path = remember { Path() }
		val matrix = remember { Matrix() }
		val iconShape = @Composable {
			Box(
				modifier = Modifier
					.size(if (isWide) 46.dp else 52.dp)
					.drawBehind {
						path.rewind()
						morph.toPath(progress.value, path)
						matrix.reset()
						matrix.scale(size.width, size.height)
						path.transform(matrix)
						rotate(progress.value * 90f) { drawPath(path, badgeContainer) }
					},
				contentAlignment = Alignment.Center,
			) {
				Icon(
					painter = painterResource(icon),
					contentDescription = null,
					tint = badgeContent,
					modifier = Modifier.size(if (isWide) 24.dp else 25.dp),
				)
			}
		}
		if (isWide) {
			Row(
				modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
				horizontalArrangement = Arrangement.Center,
				verticalAlignment = Alignment.CenterVertically,
			) {
				iconShape()
				Spacer(Modifier.width(12.dp))
				Text(
					text = stringResource(title),
					style = MaterialTheme.typography.titleSmall,
					fontWeight = FontWeight.SemiBold,
					color = MaterialTheme.colorScheme.onSurface,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		} else {
			Column(
				modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 11.dp),
				horizontalAlignment = Alignment.CenterHorizontally,
			) {
				iconShape()
				Spacer(Modifier.height(8.dp))
				Text(
					text = stringResource(title),
					style = MaterialTheme.typography.labelMedium,
					fontWeight = FontWeight.SemiBold,
					color = MaterialTheme.colorScheme.onSurface,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
	}
}
