package org.koitharu.kotatsu.main.ui.welcome

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.ColorScheme
import org.koitharu.kotatsu.sync.backend.SyncProvider
import org.koitharu.kotatsu.sync.backend.github.GithubDeviceChallenge
import org.koitharu.kotatsu.sync.ui.GithubCodeDialog
import org.koitharu.kotatsu.sync.ui.WebDavDialog
import org.koitharu.kotatsu.sync.ui.summaryRes
import org.koitharu.kotatsu.sync.ui.titleRes
import org.koitharu.kotatsu.settings.compose.ColorSchemePickerRow

private const val PAGE_COUNT = 7
private const val SYNC_PAGE = 4
private val CARD_SHAPE get() = RoundedCornerShape(org.koitharu.kotatsu.core.prefs.UiPackRuntime.radius.dp)
private val SCREEN_PADDING = 20.dp

// Back-gesture preview, matching the View-side PredictiveBackCallback so both read as one gesture.
private const val BACK_PREVIEW_SHRINK = 0.1f
private val BACK_PREVIEW_SHIFT = 8.dp
private val BACK_PREVIEW_CORNER = 28.dp

data class OnboardingPermissions(
    val hasInstall: Boolean,
    val hasNotifications: Boolean,
    val hasBattery: Boolean,
)

data class OnboardingActions(
    val onThemeChange: (Int) -> Unit,
    val onColorSchemeChange: (String) -> Unit,
    val onAmoledChange: (Boolean) -> Unit,
    val onAmoledReset: () -> Unit,
    val onSelectDestination: () -> Unit,
    val onPermissionInstall: () -> Unit,
    val onPermissionNotifications: () -> Unit,
    val onPermissionBattery: () -> Unit,
    val onSignInProvider: (SyncProvider) -> Unit,
    val onConnectWebDav: (address: String, user: String, password: String) -> Unit,
    val webDavPrefill: () -> Pair<String?, String?>,
    val onCancelGithub: () -> Unit,
    val onRestoreDropSauce: () -> Unit,
    val onRestoreTachiyomi: () -> Unit,
    val onOpenGithub: () -> Unit,
    val onOpenDiscord: () -> Unit,
    val onVisitWebsite: () -> Unit,
    val onFinish: () -> Unit,
)

@Composable
fun OnboardingScreen(
    preferences: org.koitharu.kotatsu.core.prefs.AppSettings,
    onStyleChanged: () -> Unit,
    selectedTheme: Int,
    selectedColorScheme: ColorScheme,
    isAmoledEnabled: Boolean,
    storageSummary: String?,
    isLoading: Boolean,
    permissions: OnboardingPermissions,
    syncStepDone: Int,
    syncProviders: List<SyncProvider>,
    githubChallenge: GithubDeviceChallenge?,
    actions: OnboardingActions,
) {
    val angular = org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularNavigation
    val pagerState = rememberPagerState(pageCount = { PAGE_COUNT })
    val scope = rememberCoroutineScope()
    // A successful sign-in or restore finishes the sync slide, so move on to the next one.
    LaunchedEffect(syncStepDone) {
        if (syncStepDone > 0 && pagerState.currentPage == SYNC_PAGE) {
            pagerState.animateScrollToPage(SYNC_PAGE + 1)
        }
    }
    val isLastPage by remember { derivedStateOf { pagerState.currentPage == PAGE_COUNT - 1 } }
    val backEnabled by remember { derivedStateOf { pagerState.currentPage > 0 } }

    // Back here steps to the previous slide, so it gets the same follow-the-finger preview the rest
    // of the app's in-app back gestures use: the slide shrinks and rounds off as you drag, and
    // springs back if you let go early.
    var backProgress by remember { mutableFloatStateOf(0f) }
    var isBackFromLeftEdge by remember { mutableStateOf(true) }
    val backPreview by animateFloatAsState(
        targetValue = backProgress,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "backPreview",
    )
    PredictiveBackHandler(enabled = backEnabled) { events ->
        try {
            events.collect { event ->
                isBackFromLeftEdge = event.swipeEdge == BackEventCompat.EDGE_LEFT
                backProgress = event.progress
            }
            pagerState.animateScrollToPage(pagerState.currentPage - 1)
        } finally {
            backProgress = 0f
        }
    }

    val palette = MaterialTheme.colorScheme
    val fade by animateColorAsState(
        androidx.compose.ui.graphics.lerp(palette.surface, palette.primary, .16f),
        label = "Interface tint")
    // Text with no colour of its own reads LocalContentColor, which is black outside a Surface. Set it for the
    // whole flow so no slide shows black letters on the dark background.
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides palette.onSurface) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to fade, .32f to palette.surface, 1f to palette.surface))
            .graphicsLayer {
                val progress = backPreview
                scaleX = 1f - BACK_PREVIEW_SHRINK * progress
                scaleY = scaleX
                translationX = (if (isBackFromLeftEdge) 1f else -1f) * BACK_PREVIEW_SHIFT.toPx() * progress
                transformOrigin = TransformOrigin(if (isBackFromLeftEdge) 1f else 0f, 0.5f)
                shape = RoundedCornerShape(BACK_PREVIEW_CORNER * progress)
                clip = progress > 0f
            },
    ) {
        HorizontalPager(
            state = pagerState,
            // Leave room at the bottom for the navigation row (dots + FAB)
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 84.dp),
        ) { pageIndex ->
            val heading = when (pageIndex) {
                0 -> "Choose an interface"
                1 -> "Choose a theme"
                2 -> "Dock & Continue strip"
                3 -> "Storage and access"
                4 -> "Sync or restore"
                5 -> "Find your way around"
                else -> "Ready to explore"
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val distance = kotlin.math.abs(pagerState.currentPage - pageIndex + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                        alpha = 1f - distance
                        scaleX = 1f - distance * .065f
                        scaleY = scaleX
                        translationY = distance * 22.dp.toPx()
                    }
                    .verticalScroll(rememberScrollState())
                    // Push content below the status bar (notch-safe)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(
                        top = 32.dp,
                        start = SCREEN_PADDING,
                        end = SCREEN_PADDING,
                        bottom = 24.dp,
                    ),
                horizontalAlignment = Alignment.Start,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(PAGE_COUNT) { i ->
                        val progress by animateColorAsState(
                            if (i <= pageIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = .24f),
                            label = "Setup progress")
                        Spacer(Modifier.weight(1f).height(4.dp).background(progress, CARD_SHAPE))
                    }
                }
                Spacer(Modifier.height(36.dp))
                Text((preferences.activeStyle?.name ?: preferences.uiPack.name) + "    /    0" + (pageIndex + 1) + "   OF   0$PAGE_COUNT",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                Spacer(Modifier.height(12.dp))
                Text(if (angular) heading.uppercase() else heading,
                    fontFamily = if (angular) androidx.compose.ui.text.font.FontFamily.Monospace else null,
                    style = MaterialTheme.typography.headlineMedium, fontSize = 33.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(18.dp))
                when (pageIndex) {
                    0 -> {
                        Text("Your interface sets the layout, shapes and navigation. Pick a style or import one of your own.",
                            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 18.sp, lineHeight = 26.sp, modifier = Modifier.fillMaxWidth().padding(bottom = 26.dp))
                        org.koitharu.kotatsu.settings.plugins.StyleChooser(preferences, true, false, onStyleChanged, onboarding = true)
                    }
                    1 -> WelcomeSlide(
                        selectedTheme = selectedTheme,
                        selectedColorScheme = selectedColorScheme,
                        isAmoledEnabled = isAmoledEnabled,
                        actions = actions,
                    )
                    2 -> {
                        Text(if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.grounded)
                            "The dock sits at the bottom of the screen. Its solid background follows your display mode."
                            else "Try the tabs below. Frosted glass picks up your theme colour and can also be used on the top controls and the reader. Solid follows your display mode.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 24.dp))
                        org.koitharu.kotatsu.settings.plugins.StyleChooser(preferences, false, true, onStyleChanged, onboarding = true)
                    }
                    3 -> StorageSlide(
                        storageSummary = storageSummary,
                        permissions = permissions,
                        actions = actions,
                    )
                    4 -> SyncSlide(
                        isLoading = isLoading,
                        providers = syncProviders,
                        githubChallenge = githubChallenge,
                        actions = actions,
                    )
                    5 -> FeatureTour()
                    else -> {
                        Surface(shape = CARD_SHAPE, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(preferences.activeStyle?.name ?: preferences.uiPack.name, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text(stringResource(selectedColorScheme.titleResId) + "  ·  " + if (preferences.dockFinish == org.koitharu.kotatsu.core.prefs.DockFinish.GLASS) "Frosted glass" else "Solid dock")
                                Text(storageSummary ?: stringResource(R.string.onboarding_default_destination), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        FinishSlide(actions)
                    }
                }
            }
        }

        // Bottom navigation: animated pill dots + FAB
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = SCREEN_PADDING, end = SCREEN_PADDING, bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(enabled = backEnabled, onClick = {
                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
            }) { Text("Back") }
            Spacer(Modifier.width(14.dp))
            Button(modifier = Modifier.weight(1f).height(56.dp), shape = CARD_SHAPE, enabled = !pagerState.isScrollInProgress, onClick = {
                if (isLastPage) actions.onFinish()
                else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
            }) {
                Text(if (isLastPage) "Open Yugen" else if (pagerState.currentPage == SYNC_PAGE) "Skip for now" else "Continue", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                Icon(painterResource(if (isLastPage) R.drawable.ic_check else R.drawable.ic_arrow_forward), null, Modifier.size(18.dp))
            }
        }
    }
    }
}

// ── Slide 0: Welcome ─────────────────────────────────────────────────────────

@Composable
private fun WelcomeSlide(
    selectedTheme: Int,
    selectedColorScheme: ColorScheme,
    isAmoledEnabled: Boolean,
    actions: OnboardingActions,
) {
    val isSystemDark = isSystemInDarkTheme()
    val isDarkEnabled = when (selectedTheme) {
        AppCompatDelegate.MODE_NIGHT_YES -> true
        AppCompatDelegate.MODE_NIGHT_NO -> false
        else -> isSystemDark
    }

    LaunchedEffect(isDarkEnabled) {
        if (!isDarkEnabled && isAmoledEnabled) {
            actions.onAmoledReset()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Pick a colour scheme and choose light, dark or system mode. In dark mode, turn on Black for AMOLED screens.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Color scheme picker (has its own surfaceContainer card)
        ColorSchemePickerRow(
            title = stringResource(R.string.color_theme),
            selectedValue = selectedColorScheme.name,
            onValueChange = { actions.onColorSchemeChange(it) },
        )

        // Appearance card: M3-Expressive pill toggle + AMOLED switch
        Surface(
            shape = CARD_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.theme),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ThemeButtonGroup(
                    selectedTheme = selectedTheme,
                    onThemeChange = actions.onThemeChange,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                // AMOLED row
                val contentAlpha = if (isDarkEnabled) 1f else 0.38f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            enabled = isDarkEnabled,
                            onClick = { actions.onAmoledChange(!isAmoledEnabled) },
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_eye_off),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = stringResource(R.string.onboarding_full_black_oled),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                        )
                    }
                    Switch(
                        checked = isAmoledEnabled && isDarkEnabled,
                        onCheckedChange = { if (isDarkEnabled) actions.onAmoledChange(it) },
                        enabled = isDarkEnabled,
                    )
                }
            }
        }
    }
}

// M3 Expressive connected button group — replaces segmented button per the M3E spec.
// 2dp spacing, 8dp inner corners, fully rounded outer corners, fixed height to prevent wrapping.
@Composable
private fun ThemeButtonGroup(selectedTheme: Int, onThemeChange: (Int) -> Unit) {
    val items = listOf(
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM to R.string.follow_system,
        AppCompatDelegate.MODE_NIGHT_NO to R.string.light,
        AppCompatDelegate.MODE_NIGHT_YES to R.string.dark,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEachIndexed { index, (mode, labelRes) ->
            val isSelected = selectedTheme == mode
            val isFirst = index == 0
            val isLast = index == items.lastIndex
            val shape = if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularNavigation) CARD_SHAPE else RoundedCornerShape(
                topStart = if (isFirst) 50.dp else 8.dp,
                bottomStart = if (isFirst) 50.dp else 8.dp,
                topEnd = if (isLast) 50.dp else 8.dp,
                bottomEnd = if (isLast) 50.dp else 8.dp,
            )
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                              else MaterialTheme.colorScheme.surfaceVariant,
                label = "theme_btn_bg_$index",
            )
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                              else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "theme_btn_fg_$index",
            )
            Surface(
                onClick = { onThemeChange(mode) },
                modifier = Modifier.weight(1f).height(48.dp),
                shape = shape,
                color = bgColor,
                contentColor = contentColor,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

// ── Slide 1: Storage & Permissions ───────────────────────────────────────────

@Composable
private fun StorageSlide(
    storageSummary: String?,
    permissions: OnboardingPermissions,
    actions: OnboardingActions,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Choose where to save downloads. You can grant optional permissions now or when you need them.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Storage destination card
        Surface(
            shape = CARD_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.manga_save_location),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = storageSummary ?: stringResource(R.string.onboarding_default_destination),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ThemedActionButton(
                    iconRes = R.drawable.ic_storage,
                    labelRes = R.string.onboarding_select_destination,
                    onClick = actions.onSelectDestination,
                )
            }
        }
        // Permissions card
        Surface(
            shape = CARD_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                val granted = listOf(permissions.hasInstall, permissions.hasNotifications, permissions.hasBattery).count { it }
                Text("Optional permissions  ·  $granted of 3 allowed", modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                PermissionRow(
                    iconRes = R.drawable.ic_plug_large,
                    titleRes = R.string.onboarding_permission_install,
                    isGranted = permissions.hasInstall,
                    onClick = actions.onPermissionInstall,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
                )
                PermissionRow(
                    iconRes = R.drawable.ic_notification,
                    titleRes = R.string.onboarding_permission_notifications,
                    isGranted = permissions.hasNotifications,
                    onClick = actions.onPermissionNotifications,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
                )
                PermissionRow(
                    iconRes = R.drawable.ic_battery_outline,
                    titleRes = R.string.onboarding_permission_battery,
                    isGranted = permissions.hasBattery,
                    onClick = actions.onPermissionBattery,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    @DrawableRes iconRes: Int,
    @StringRes titleRes: Int,
    isGranted: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isGranted, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (isGranted) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.bodyLarge,
            color = if (isGranted) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (isGranted) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_forward),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// ── Slide 2: Restore & cloud sync ─────────────────────────────────────────────

@Composable
private fun SyncSlide(
    isLoading: Boolean,
    providers: List<SyncProvider>,
    githubChallenge: GithubDeviceChallenge?,
    actions: OnboardingActions,
) {
    var showWebDav by remember { mutableStateOf(false) }
    val enabled = !isLoading
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Connect a cloud account or import a backup. You can also start with an empty library.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        var local by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(providers.isEmpty()) }
        if (providers.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Cloud sync", "Backup file").forEachIndexed { i, label ->
                    androidx.compose.material3.FilterChip(selected = local == (i == 1), onClick = { local = i == 1 },
                        label = { Text(label) }, shape = CARD_SHAPE)
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(!local) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Section 1: cloud storage. Only providers configured in this build are offered.
        if (providers.isNotEmpty()) {
            SyncSectionHeader(
                iconRes = R.drawable.ic_cloud_outline,
                titleRes = R.string.onboarding_section_cloud,
                accent = MaterialTheme.colorScheme.primary,
            )
            providers.forEach { provider ->
                SyncRowCard(
                    iconRes = provider.iconRes(),
                    multiColorIcon = provider == SyncProvider.DRIVE,
                    accent = provider.accent(),
                    title = stringResource(provider.titleRes()),
                    subtitle = stringResource(provider.summaryRes()),
                    badge = if (provider == SyncProvider.WEBDAV) stringResource(R.string.onboarding_self_hosted) else null,
                    enabled = enabled,
                    onClick = {
                        if (provider == SyncProvider.WEBDAV) showWebDav = true else actions.onSignInProvider(provider)
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        }
        }
        androidx.compose.animation.AnimatedVisibility(local) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Section 2: local backup files.
        Spacer(Modifier.height(4.dp))
        SyncSectionHeader(
            iconRes = R.drawable.ic_backup_restore,
            titleRes = R.string.onboarding_section_local,
            accent = LOCAL_ACCENT,
        )
        SyncRowCard(
            iconRes = R.drawable.ic_backup_restore,
            accent = LOCAL_ACCENT,
            title = stringResource(R.string.onboarding_restore_dropsauce),
            subtitle = stringResource(R.string.onboarding_restore_dropsauce_summary),
            enabled = enabled,
            onClick = actions.onRestoreDropSauce,
        ) { ImportPill(LOCAL_ACCENT) }
        // Both rows use the file picker and the same format-detecting backup manager.
        SyncRowCard(
            iconRes = R.drawable.ic_play_circle,
            accent = MaterialTheme.colorScheme.primary,
            title = stringResource(R.string.onboarding_import_anime),
            subtitle = stringResource(R.string.onboarding_import_anime_summary),
            enabled = enabled,
            onClick = actions.onRestoreTachiyomi,
        ) { ImportPill(MaterialTheme.colorScheme.primary) }
        SyncRowCard(
            iconRes = R.drawable.ic_explore_normal,
            accent = TACHI_ACCENT,
            title = stringResource(R.string.onboarding_import_manga),
            subtitle = stringResource(R.string.onboarding_import_manga_summary),
            enabled = enabled,
            onClick = actions.onRestoreTachiyomi,
        ) { ImportPill(TACHI_ACCENT) }

        }
        }
        // Footer: reassurance + skip.
        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_shield),
                contentDescription = null,
                tint = Color(0xFF34D399),
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.onboarding_sync_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }

    }
    if (showWebDav) {
        WebDavDialog(
            prefill = remember { actions.webDavPrefill() },
            onConnect = { address, user, password ->
                showWebDav = false
                actions.onConnectWebDav(address, user, password)
            },
            onDismiss = { showWebDav = false },
        )
    }
    if (githubChallenge != null) {
        GithubCodeDialog(challenge = githubChallenge, onCancel = actions.onCancelGithub)
    }
}

private val LOCAL_ACCENT = Color(0xFFF97316)
private val TACHI_ACCENT = Color(0xFFEC4899)

@DrawableRes
private fun SyncProvider.iconRes(): Int = when (this) {
    SyncProvider.DRIVE -> R.drawable.ic_google_color
    SyncProvider.GITHUB -> R.drawable.ic_github
    SyncProvider.DROPBOX -> R.drawable.ic_dropbox
    SyncProvider.ONEDRIVE -> R.drawable.ic_cloud_outline
    SyncProvider.WEBDAV -> R.drawable.ic_server
}

// The accent only tints the icon tile so the rows are easy to tell apart.
private fun SyncProvider.accent() = when (this) {
    SyncProvider.DRIVE -> Color(0xFF4285F4)
    SyncProvider.GITHUB -> Color(0xFFA855F7)
    SyncProvider.DROPBOX -> Color(0xFF3B82F6)
    SyncProvider.ONEDRIVE -> Color(0xFF38BDF8)
    SyncProvider.WEBDAV -> Color(0xFF2DD4BF)
}

/** Small uppercase label with an icon and a hairline under it, like the section headers of the design. */
@Composable
private fun SyncSectionHeader(@DrawableRes iconRes: Int, @StringRes titleRes: Int, accent: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(titleRes).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    }
}

/** One full-width row: icon tile, title + summary, and a trailing chevron or action pill. */
@Composable
private fun SyncRowCard(
    @DrawableRes iconRes: Int,
    accent: Color,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    multiColorIcon: Boolean = false,
    badge: String? = null,
    trailing: @Composable () -> Unit,
) {
    val shape = CARD_SHAPE
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = if (multiColorIcon) Color.Unspecified else accent,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (badge != null) {
                        Text(
                            text = badge.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            trailing()
        }
    }
}

/** Visual only: the whole row is the button, the pill just says what tapping it does. */
@Composable
private fun ImportPill(accent: Color) {
    Text(
        text = stringResource(R.string.onboarding_import),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = accent,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

// ── Slide 3: Finish ───────────────────────────────────────────────────────────

@Composable
private fun FeatureTour() {
    val colors = MaterialTheme.colorScheme
    val tips = listOf(
        "Start in Explore" to "Open Sources and choose Manage extensions. Install a source you trust for the current mode, then tap it to browse.",
        "Make Home yours" to "Open Home preferences to choose sources, filters and featured rows. Tap a cover to see details or save it to Favourites.",
        "Switch modes" to "Tap the mode name at the top of Home, or hold the mode control in the dock and slide to another mode.",
        "Discover and Catalogue" to "Tap the Explore heading to change feeds. Discover uses trackers. Catalogue searches your selected extensions.",
        "Read and watch offline" to "Hold a chapter or episode for actions. Open Local in Favourites to find downloads and imported files.",
        "Plugins and shortcuts" to "Open Settings → Plugins to change your interface, dock and Continue strip. Try holding a reader control for more options.",
        "Community" to "Open Community to browse posts. Tap the plus to post or type @ in a reply to mention someone.",
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tips.forEachIndexed { index, (title, detail) ->
            Row(Modifier.fillMaxWidth().background(colors.surfaceContainer, CARD_SHAPE).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("0${index + 1}", color = colors.primary, style = MaterialTheme.typography.titleMedium)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun FinishSlide(actions: OnboardingActions) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "You can change your interface in Plugins and your theme in Appearance. Find help and updates below.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ActionCard(
            items = listOf(
                ActionItem(R.drawable.ic_discord, R.string.onboarding_discord, true, actions.onOpenDiscord),
                ActionItem(R.drawable.ic_github, R.string.source_code, true, actions.onOpenGithub),
                ActionItem(R.drawable.ic_web, R.string.onboarding_visit_website, true, actions.onVisitWebsite),
            ),
        )
    }
}

// ── Shared components ─────────────────────────────────────────────────────────

private data class ActionItem(
    @DrawableRes val icon: Int,
    @StringRes val label: Int,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

@Composable
private fun ActionCard(items: List<ActionItem>) {
    Surface(
        shape = CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items.forEach { item ->
                ThemedActionButton(
                    iconRes = item.icon,
                    labelRes = item.label,
                    enabled = item.enabled,
                    onClick = item.onClick,
                )
            }
        }
    }
}

// Full-width button styled with primaryContainer so it visibly reacts to theme changes.
@Composable
private fun ThemedActionButton(
    @DrawableRes iconRes: Int,
    @StringRes labelRes: Int,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = CARD_SHAPE,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            disabledContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
            disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.38f),
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(labelRes))
    }
}
