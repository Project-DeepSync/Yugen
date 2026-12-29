// Adapted from DropSauce MainTopBar.kt, HuzaifaKhalid1311/DropSauce b93ff594 (GPL-3.0).
// Uses the host theme and search routing. Banners remain in the activity layout.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.koitharu.kotatsu.main.ui.topbar

import android.graphics.Rect as AndroidRect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.util.ext.HapticEffect
import org.koitharu.kotatsu.core.util.ext.rememberHapticEffect
import kotlin.math.roundToInt

/**
 * Main screen inactive top bar rebuilt in Compose:
 * - Phone: [Settings (+update dot)] — [Floating Search Pill] — [Overflow]
 * - Wide / tablet: [Bold Tab Title] —— [Settings (+update dot)] [Search Pill] [Overflow]
 *
 * Visually matches the existing top bar while reporting exact window bounds for the search pill
 * morph transition, the overflow expressive menu anchor, and the update bubble pointer tail.
 */
@Composable
fun MainTopBar(
	isWide: Boolean,
	tabTitle: String,
	hasAppUpdate: Boolean,
	hideSearchPill: Boolean,
	startInset: Dp,
	endInset: Dp,
	onSettingsClick: () -> Unit,
	onSearchClick: (pillBoundsInWindow: AndroidRect) -> Unit,
	onOverflowClick: (anchorBoundsInWindow: AndroidRect) -> Unit,
	onSearchPillBoundsChanged: (AndroidRect) -> Unit,
	profilePhoto: android.graphics.Bitmap?,
	profileLeft: Boolean,
	preferencesOpen: Boolean,
	modifier: Modifier = Modifier,
) {
	val haptic = rememberHapticEffect()
	val pillBoundsHolder = remember { arrayOf(AndroidRect()) }
	val overflowCoordsHolder = remember { arrayOf<LayoutCoordinates?>(null) }

	val rowModifier = modifier
		.fillMaxWidth()
		.padding(
			start = startInset + if (isWide) 16.dp else 8.dp,
			end = endInset + if (isWide) 12.dp else 8.dp,
			top = 4.dp,
			bottom = if (isWide) 0.dp else 4.dp,
		)

	BoxWithConstraints(modifier = rowModifier) {
		val widePillWidth = (maxWidth - 260.dp).coerceIn(180.dp, 256.dp)
		val iconGap = if (isWide) 8.dp else 16.dp
		Row(
			modifier = Modifier.fillMaxWidth(),
			verticalAlignment = Alignment.CenterVertically,
		) {
			if (isWide) {
				val motion = MaterialTheme.motionScheme
				AnimatedContent(
					targetState = tabTitle,
					transitionSpec = {
						fadeIn(motion.fastEffectsSpec()) togetherWith
							fadeOut(motion.fastEffectsSpec())
					},
					label = "wideTabTitle",
					modifier = Modifier.weight(1f),
				) { title ->
					Text(
						text = title,
						style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
						color = MaterialTheme.colorScheme.onSurface,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
				Spacer(Modifier.width(12.dp))
			}

			val gear: @Composable () -> Unit = {
			TopBarIconButton(
				icon = R.drawable.ic_settings,
				contentDescription = R.string.settings,
				showBadge = hasAppUpdate,
				onClick = {
					haptic(HapticEffect.LIGHT_CLICK)
					onSettingsClick()
				},
			)

			}
			val menu: @Composable () -> Unit = {
			TopBarIconButton(
				icon = R.drawable.ic_more_horiz,
				menuImage = { ProfileMenuImage(profilePhoto, if (profileLeft) 0f else 1f, preferencesOpen, Modifier.size(38.dp)) },
				contentDescription = R.string.more,
				showBadge = false,
				onClick = {
					haptic(HapticEffect.LIGHT_CLICK)
					val coords = overflowCoordsHolder[0]
					val bounds = if (coords != null && coords.isAttached) {
						val pos = coords.positionInWindow()
						AndroidRect(
							pos.x.roundToInt(),
							pos.y.roundToInt(),
							(pos.x + coords.size.width).roundToInt(),
							(pos.y + coords.size.height).roundToInt(),
						)
					} else {
						AndroidRect()
					}
					onOverflowClick(bounds)
				},
				modifier = Modifier.onGloballyPositioned { coords ->
					overflowCoordsHolder[0] = coords
				},
			)
			}
			if (profileLeft) menu() else gear()

			Spacer(Modifier.width(iconGap))

			Box(
				modifier = if (isWide) Modifier else Modifier.weight(1f),
				contentAlignment = Alignment.Center,
			) {
				InactiveSearchPill(
					onClick = {
						haptic(HapticEffect.LIGHT_CLICK)
						onSearchClick(AndroidRect(pillBoundsHolder[0]))
					},
					modifier = (if (isWide) {
						Modifier.width(widePillWidth)
					} else {
						Modifier
							.widthIn(max = 276.dp)
							.fillMaxWidth()
					}).graphicsLayer {
						alpha = if (hideSearchPill) 0f else 1f
					}.onGloballyPositioned { coords ->
						if (coords.isAttached) {
							val pos = coords.positionInWindow()
							val rect = AndroidRect(
								pos.x.roundToInt(),
								pos.y.roundToInt(),
								(pos.x + coords.size.width).roundToInt(),
								(pos.y + coords.size.height).roundToInt(),
							)
							if (rect != pillBoundsHolder[0]) {
								pillBoundsHolder[0] = rect
								onSearchPillBoundsChanged(rect)
							}
						}
					},
				)
			}

			Spacer(Modifier.width(iconGap))

			if (profileLeft) gear() else menu()
		}
	}
}

@Composable
private fun TopBarIconButton(
	icon: Int,
	contentDescription: Int,
	showBadge: Boolean,
	menuImage: (@Composable () -> Unit)? = null,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val interactionSource = remember { MutableInteractionSource() }
	val isPressed by interactionSource.collectIsPressedAsState()
	val scale by animateFloatAsState(
		targetValue = if (isPressed) 0.88f else 1f,
		animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
		label = "topBarIconScale",
	)
	val iconTint = MaterialTheme.colorScheme.onSurface
	Box(
		modifier = modifier
			.size(48.dp)
			.graphicsLayer {
				scaleX = scale
				scaleY = scale
			}
			.clip(CircleShape)
			.clickable(
				interactionSource = interactionSource,
				indication = ripple(bounded = true),
				role = Role.Button,
				onClick = onClick,
			),
		contentAlignment = Alignment.Center,
	) {
		if (menuImage != null) menuImage() else Icon(
			painter = painterResource(icon),
			contentDescription = stringResource(contentDescription),
			tint = iconTint,
			modifier = Modifier.size(24.dp),
		)
		AnimatedVisibility(
			visible = showBadge,
			enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
			exit = scaleOut(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
			modifier = Modifier
				.align(Alignment.TopEnd)
				.padding(top = 11.dp, end = 10.dp),
		) {
			Box(
				modifier = Modifier
					.size(9.dp)
					.background(MaterialTheme.colorScheme.error, CircleShape),
			)
		}
	}
}

@Composable
private fun InactiveSearchPill(
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val tint = MaterialTheme.colorScheme.onSurface
	val interactionSource = remember { MutableInteractionSource() }
	val isPressed by interactionSource.collectIsPressedAsState()
	val scale by animateFloatAsState(
		targetValue = if (isPressed) 0.985f else 1f,
		animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
		label = "searchPillScale",
	)
	Surface(
		onClick = onClick,
		shape = CircleShape,
		color = colors.surfaceContainer,
		shadowElevation = 2.dp,
		interactionSource = interactionSource,
		modifier = modifier
			.height(54.dp)
			.graphicsLayer {
				scaleX = scale
				scaleY = scale
			},
	) {
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 20.dp),
			horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(
				painter = painterResource(R.drawable.ic_search),
				contentDescription = null,
				tint = tint,
				modifier = Modifier.size(20.dp),
			)
			Text(
				text = stringResource(R.string.search_manga),
				style = MaterialTheme.typography.bodyLarge.copy(
					fontSize = 16.sp,
					fontWeight = FontWeight.Normal,
				),
				color = tint,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}
