/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import moe.rukamori.archivetune.ui.component.SonoraContinuousShape
import moe.rukamori.archivetune.ui.component.sonoraLightweightGlass
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.AppFontPreference
import moe.rukamori.archivetune.constants.BackdropBlurAmountKey
import moe.rukamori.archivetune.constants.BackdropEnabledKey
import moe.rukamori.archivetune.constants.BlurRadiusKey
import moe.rukamori.archivetune.constants.ChipSortTypeKey
import moe.rukamori.archivetune.constants.CustomThemeColorKey
import moe.rukamori.archivetune.constants.CropThumbnailToSquareKey
import moe.rukamori.archivetune.constants.CustomFontNameKey
import moe.rukamori.archivetune.constants.CustomFontUriKey
import moe.rukamori.archivetune.constants.DarkModeKey
import moe.rukamori.archivetune.constants.DefaultLibraryFilterOrder
import moe.rukamori.archivetune.constants.DefaultLibraryFilterOrderPreference
import moe.rukamori.archivetune.constants.DefaultOpenTabKey
import moe.rukamori.archivetune.constants.DisableAnimationsKey
import moe.rukamori.archivetune.constants.DisableBlurKey
import moe.rukamori.archivetune.constants.LiquidGlassQuality
import moe.rukamori.archivetune.constants.LiquidGlassQualityKey
import moe.rukamori.archivetune.constants.DynamicThemeKey
import moe.rukamori.archivetune.constants.FontPreferenceKey
import moe.rukamori.archivetune.constants.ForceHighRefreshRateKey
import moe.rukamori.archivetune.constants.GridItemSize
import moe.rukamori.archivetune.constants.GridItemsSizeKey
import moe.rukamori.archivetune.constants.HidePlayerThumbnailKey
import moe.rukamori.archivetune.constants.LibraryChipOrderKey
import moe.rukamori.archivetune.constants.LibraryFilter
import moe.rukamori.archivetune.constants.LyricsBackgroundStyle
import moe.rukamori.archivetune.constants.LyricsBackgroundStyleKey
import moe.rukamori.archivetune.constants.MiniPlayerBackgroundStyle
import moe.rukamori.archivetune.constants.MiniPlayerBackgroundStyleKey
import moe.rukamori.archivetune.constants.NavigationBarBackgroundStyle
import moe.rukamori.archivetune.constants.NavigationBarBackgroundStyleKey
import moe.rukamori.archivetune.constants.NavigationBarMode
import moe.rukamori.archivetune.constants.NavigationBarModeKey
import moe.rukamori.archivetune.constants.PlayerBackgroundStyle
import moe.rukamori.archivetune.constants.PlayerBackgroundStyleKey
import moe.rukamori.archivetune.constants.PlayerButtonsStyle
import moe.rukamori.archivetune.constants.PlayerButtonsStyleKey
import moe.rukamori.archivetune.constants.PlayerDesignStyle
import moe.rukamori.archivetune.constants.PlayerDesignStyleKey
import moe.rukamori.archivetune.constants.PlaylistTagOrderKey
import moe.rukamori.archivetune.constants.PureBlackKey
import moe.rukamori.archivetune.constants.QuickPicksDisplayMode
import moe.rukamori.archivetune.constants.QuickPicksDisplayModeKey
import moe.rukamori.archivetune.constants.RandomThemeOnStartupKey
import moe.rukamori.archivetune.constants.ShowHomeCategoryChipsKey
import moe.rukamori.archivetune.constants.ShowPlayerVolumeBarKey
import moe.rukamori.archivetune.constants.ShowTagsInLibraryKey
import moe.rukamori.archivetune.constants.SliderStyle
import moe.rukamori.archivetune.constants.SliderStyleKey
import moe.rukamori.archivetune.constants.SwipeSensitivityKey
import moe.rukamori.archivetune.constants.SwipeThumbnailKey
import moe.rukamori.archivetune.constants.SwipeToSongKey
import moe.rukamori.archivetune.constants.ThumbnailCornerRadiusKey
import moe.rukamori.archivetune.constants.WallpaperExtractionFailedKey
import moe.rukamori.archivetune.constants.toLibraryFilterOrder
import moe.rukamori.archivetune.constants.toLibraryFilterPreference
import moe.rukamori.archivetune.constants.toPlaylistTagOrder
import moe.rukamori.archivetune.constants.toPlaylistTagPreference
import moe.rukamori.archivetune.ui.component.DefaultDialog
import moe.rukamori.archivetune.ui.component.EnumListPreference
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.LibraryChipOrderDialog
import moe.rukamori.archivetune.ui.component.ListPreference
import moe.rukamori.archivetune.ui.component.PlaylistTagOrderDialog
import moe.rukamori.archivetune.ui.component.PreferenceEntry
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.component.SwitchPreference
import moe.rukamori.archivetune.ui.component.TagsManagementDialog
import moe.rukamori.archivetune.ui.component.ThumbnailCornerRadiusSelectorButton
import moe.rukamori.archivetune.ui.player.StyledPlaybackSlider
import moe.rukamori.archivetune.ui.theme.CustomFontLoader
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.isLowRamDevice
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.GlassStyleConfirmationViewModel
import moe.rukamori.archivetune.viewmodels.GlassStyleTarget
import moe.rukamori.archivetune.viewmodels.PlaylistTagUiModel
import moe.rukamori.archivetune.viewmodels.PlaylistTagsScreenState
import moe.rukamori.archivetune.viewmodels.PlaylistTagsViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettings(navController: NavController) {
    val glassConfirmationViewModel: GlassStyleConfirmationViewModel = hiltViewModel()
    val pendingGlassTarget by glassConfirmationViewModel.pendingTarget.collectAsStateWithLifecycle()
    val playlistTagsViewModel: PlaylistTagsViewModel = hiltViewModel()
    val playlistTagsState by playlistTagsViewModel.screenState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val defaultDisableAnimations = remember(context) { context.isLowRamDevice() }
    val (customThemeColor, onCustomThemeColorChange) =
        rememberPreference(
            CustomThemeColorKey,
            defaultValue = "default",
        )
    val (dynamicTheme, onDynamicThemeChange) =
        rememberPreference(
            DynamicThemeKey,
            defaultValue = false,
        )
    val (wallpaperExtractionFailed) =
        rememberPreference(
            WallpaperExtractionFailedKey,
            defaultValue = false,
        )
    val (randomThemeOnStartup, onRandomThemeOnStartupChange) =
        rememberPreference(
            RandomThemeOnStartupKey,
            defaultValue = false,
        )
    val (darkMode, onDarkModeChange) =
        rememberEnumPreference(
            DarkModeKey,
            defaultValue = DarkMode.AUTO,
        )
    val (playerDesignStyle, onPlayerDesignStyleChange) =
        rememberEnumPreference(
            PlayerDesignStyleKey,
            defaultValue = PlayerDesignStyle.V8,
        )
    val (showPlayerVolumeBar, onShowPlayerVolumeBarChange) =
        rememberPreference(
            ShowPlayerVolumeBarKey,
            defaultValue = true,
        )
    val (hidePlayerThumbnail, onHidePlayerThumbnailChange) =
        rememberPreference(
            HidePlayerThumbnailKey,
            defaultValue = false,
        )
    val (thumbnailCornerRadius, onThumbnailCornerRadiusChange) =
        rememberPreference(
            key = ThumbnailCornerRadiusKey,
            defaultValue = 28f, // default dp
        )
    val (cropThumbnailToSquare, onCropThumbnailToSquareChange) =
        rememberPreference(
            CropThumbnailToSquareKey,
            defaultValue = false,
        )
    val (playerBackground, onPlayerBackgroundChange) =
        rememberEnumPreference(
            PlayerBackgroundStyleKey,
            defaultValue = PlayerBackgroundStyle.GLOW,
        )
    val (configuredLyricsBackground, onLyricsBackgroundChange) =
        rememberEnumPreference(
            LyricsBackgroundStyleKey,
            defaultValue = LyricsBackgroundStyle.DEFAULT,
        )
    val (miniPlayerBackground, onMiniPlayerBackgroundChange) =
        rememberEnumPreference(
            MiniPlayerBackgroundStyleKey,
            defaultValue = MiniPlayerBackgroundStyle.GLASS,
        )
    val (pureBlack, onPureBlackChange) = rememberPreference(PureBlackKey, defaultValue = false)
    val (navigationBarBackground, onNavigationBarBackgroundChange) =
        rememberEnumPreference(
            NavigationBarBackgroundStyleKey,
            defaultValue = NavigationBarBackgroundStyle.GLASS,
        )
    val (navigationBarMode, onNavigationBarModeChange) =
        rememberEnumPreference(
            NavigationBarModeKey,
            defaultValue = NavigationBarMode.CONNECTED,
        )
    val onMiniPlayerBackgroundSelected = remember(glassConfirmationViewModel, onMiniPlayerBackgroundChange) {
        { style: MiniPlayerBackgroundStyle ->
            if (style == MiniPlayerBackgroundStyle.GLASS) {
                glassConfirmationViewModel.requestConfirmation(GlassStyleTarget.MINI_PLAYER)
            } else {
                glassConfirmationViewModel.cancelConfirmation()
                onMiniPlayerBackgroundChange(style)
            }
        }
    }
    val onNavigationBarBackgroundSelected = remember(glassConfirmationViewModel, onNavigationBarBackgroundChange) {
        { style: NavigationBarBackgroundStyle ->
            if (style == NavigationBarBackgroundStyle.GLASS) {
                glassConfirmationViewModel.requestConfirmation(GlassStyleTarget.NAVIGATION_BAR)
            } else {
                glassConfirmationViewModel.cancelConfirmation()
                onNavigationBarBackgroundChange(style)
            }
        }
    }
    val onCancelGlass = remember(glassConfirmationViewModel) {
        glassConfirmationViewModel::cancelConfirmation
    }
    val onApplyGlass = remember(glassConfirmationViewModel, onMiniPlayerBackgroundChange, onNavigationBarBackgroundChange) {
        {
            when (glassConfirmationViewModel.confirmSelection()) {
                GlassStyleTarget.MINI_PLAYER -> onMiniPlayerBackgroundChange(MiniPlayerBackgroundStyle.GLASS)
                GlassStyleTarget.NAVIGATION_BAR -> onNavigationBarBackgroundChange(NavigationBarBackgroundStyle.GLASS)
                null -> Unit
            }
        }
    }
    val (disableBlur, onDisableBlurChange) = rememberPreference(DisableBlurKey, defaultValue = false)
    val (liquidGlassQuality, onLiquidGlassQualityChange) =
        rememberEnumPreference(
            key = LiquidGlassQualityKey,
            defaultValue = LiquidGlassQuality.AUTO,
        )
    val deviceTier = moe.rukamori.archivetune.ui.theme.LocalDevicePerformanceTier.current
    val (disableAnimations, onDisableAnimationsChange) =
        rememberPreference(
            DisableAnimationsKey,
            defaultValue = defaultDisableAnimations,
        )
    val (forceHighRefreshRate, onForceHighRefreshRateChange) =
        rememberPreference(
            ForceHighRefreshRateKey,
            defaultValue = false,
        )
    val (blurRadius, onBlurRadiusChange) = rememberPreference(BlurRadiusKey, defaultValue = 48f)
    val (backdropEnabled, onBackdropEnabledChange) = rememberPreference(BackdropEnabledKey, defaultValue = true)
    val (backdropBlurAmount, onBackdropBlurAmountChange) = rememberPreference(BackdropBlurAmountKey, defaultValue = 40)
    val (fontPreference, onFontPreferenceChange) =
        rememberEnumPreference(
            FontPreferenceKey,
            defaultValue = AppFontPreference.DEFAULT,
        )
    val (customFontUri, onCustomFontUriChange) = rememberPreference(CustomFontUriKey, defaultValue = "")
    val (customFontName, onCustomFontNameChange) = rememberPreference(CustomFontNameKey, defaultValue = "")
    val (defaultOpenTab, onDefaultOpenTabChange) =
        rememberEnumPreference(
            DefaultOpenTabKey,
            defaultValue = NavigationTab.HOME,
        )
    val (playerButtonsStyle, onPlayerButtonsStyleChange) =
        rememberEnumPreference(
            PlayerButtonsStyleKey,
            defaultValue = PlayerButtonsStyle.DEFAULT,
        )
    val (sliderStyle, onSliderStyleChange) =
        rememberEnumPreference(
            SliderStyleKey,
            defaultValue = SliderStyle.Standard,
        )
    val (swipeThumbnail, onSwipeThumbnailChange) =
        rememberPreference(
            SwipeThumbnailKey,
            defaultValue = true,
        )
    val (swipeSensitivity, onSwipeSensitivityChange) =
        rememberPreference(
            SwipeSensitivityKey,
            defaultValue = 0.73f,
        )
    val (gridItemSize, onGridItemSizeChange) =
        rememberEnumPreference(
            GridItemsSizeKey,
            defaultValue = GridItemSize.SMALL,
        )

    val (swipeToSong, onSwipeToSongChange) =
        rememberPreference(
            SwipeToSongKey,
            defaultValue = false,
        )

    val (showTagsInLibrary, onShowTagsInLibraryChange) =
        rememberPreference(
            ShowTagsInLibraryKey,
            defaultValue = true,
        )
    val (showHomeCategoryChips, onShowHomeCategoryChipsChange) =
        rememberPreference(
            ShowHomeCategoryChipsKey,
            defaultValue = true,
        )
    val (libraryChipOrderPreference, onLibraryChipOrderChange) =
        rememberPreference(
            LibraryChipOrderKey,
            defaultValue = DefaultLibraryFilterOrderPreference,
        )
    val libraryChipOrder =
        remember(libraryChipOrderPreference) {
            libraryChipOrderPreference.toLibraryFilterOrder()
        }
    val (playlistTagOrderPreference, onPlaylistTagOrderChange) =
        rememberPreference(
            PlaylistTagOrderKey,
            defaultValue = "",
        )
    val availablePlaylistTags =
        (playlistTagsState as? PlaylistTagsScreenState.Success)?.tags.orEmpty()
    val playlistTagOrder =
        remember(availablePlaylistTags, playlistTagOrderPreference) {
            val tagsById = availablePlaylistTags.associateBy(PlaylistTagUiModel::id)
            playlistTagOrderPreference
                .toPlaylistTagOrder(availablePlaylistTags.map(PlaylistTagUiModel::id))
                .mapNotNull { tagId -> tagsById[tagId] }
        }
    val (quickPicksDisplayMode, onQuickPicksDisplayModeChange) =
        rememberEnumPreference(
            QuickPicksDisplayModeKey,
            defaultValue = QuickPicksDisplayMode.CARD,
        )

    val customFontPickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            if (!CustomFontLoader.isSupportedTtf(context, uri)) {
                Toast.makeText(context, context.getString(R.string.custom_font_invalid), Toast.LENGTH_SHORT).show()
                return@rememberLauncherForActivityResult
            }

            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            if (customFontUri.isNotBlank() && customFontUri != uri.toString()) {
                runCatching {
                    context.contentResolver.releasePersistableUriPermission(
                        Uri.parse(customFontUri),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }

            onCustomFontUriChange(uri.toString())
            onCustomFontNameChange(CustomFontLoader.displayName(context, uri))
            onFontPreferenceChange(AppFontPreference.CUSTOM)
        }
    val pickCustomFont =
        remember(customFontPickerLauncher) {
            {
                customFontPickerLauncher.launch(CustomFontLoader.supportedMimeTypes)
            }
        }
    val onFontPreferenceSelected =
        remember(customFontUri, onFontPreferenceChange, pickCustomFont) {
            { value: AppFontPreference ->
                onFontPreferenceChange(value)
                if (value == AppFontPreference.CUSTOM && customFontUri.isBlank()) {
                    pickCustomFont()
                }
            }
        }

    val availableBackgroundStyles =
        PlayerBackgroundStyle.entries.filter {
            it != PlayerBackgroundStyle.BLUR || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        }
    val availableLyricsBackgroundStyles =
        remember {
            listOf(
                LyricsBackgroundStyle.DEFAULT,
                LyricsBackgroundStyle.FOLLOW_THEME,
                LyricsBackgroundStyle.COLORING,
            )
        }
    val lyricsBackground = configuredLyricsBackground.resolveFor(playerBackground)
    val isPlayerStyleCustomizationEnabled =
        when (playerDesignStyle) {
            PlayerDesignStyle.V7,
            PlayerDesignStyle.V8,
            PlayerDesignStyle.V9,
            PlayerDesignStyle.V10,
            -> false

            else -> true
        }
    val isVolumeBarSupported =
        playerDesignStyle == PlayerDesignStyle.V7 ||
            playerDesignStyle == PlayerDesignStyle.V8
    val isSystemInDarkTheme = isSystemInDarkTheme()
    val useDarkTheme =
        remember(darkMode, isSystemInDarkTheme) {
            if (darkMode == DarkMode.AUTO) isSystemInDarkTheme else darkMode == DarkMode.ON
        }

    val (defaultChip, onDefaultChipChange) =
        rememberEnumPreference(
            key = ChipSortTypeKey,
            defaultValue = LibraryFilter.LIBRARY,
        )
    val supportedHighestFps = rememberSupportedHighestFps()
    val isHighRefreshRateSupported = supportedHighestFps > HIGH_REFRESH_RATE_THRESHOLD_FPS

    ApplyRefreshRate(
        isEnabled = forceHighRefreshRate && isHighRefreshRateSupported,
        targetFps = supportedHighestFps,
    )

    var showSliderOptionDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showLibraryChipOrderDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showPlaylistTagOrderDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showTagsManagementDialog by rememberSaveable {
        mutableStateOf(false)
    }

    LaunchedEffect(isPlayerStyleCustomizationEnabled, playerBackground) {
        if (!isPlayerStyleCustomizationEnabled && playerBackground != PlayerBackgroundStyle.DEFAULT) {
            onPlayerBackgroundChange(PlayerBackgroundStyle.DEFAULT)
        }
    }

    LaunchedEffect(isPlayerStyleCustomizationEnabled) {
        if (!isPlayerStyleCustomizationEnabled) {
            showSliderOptionDialog = false
        }
    }

    if (pendingGlassTarget != null) {
        GlassPerformanceWarningDialog(
            onApply = onApplyGlass,
            onCancel = onCancelGlass,
        )
    }

    if (showSliderOptionDialog && isPlayerStyleCustomizationEnabled) {
        val sliderStyles =
            remember {
                listOf(
                    SliderStyle.Standard,
                    SliderStyle.Wavy,
                    SliderStyle.Thick,
                    SliderStyle.Circular,
                    SliderStyle.Simple,
                )
            }
        DefaultDialog(
            buttons = {
                TextButton(
                    onClick = { showSliderOptionDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
            onDismiss = {
                showSliderOptionDialog = false
            },
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sliderStyles.chunked(3).forEach { styleRow ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        styleRow.forEach { style ->
                            SliderStyleOptionCard(
                                sliderStyle = style,
                                selected = sliderStyle == style,
                                onClick = {
                                    onSliderStyleChange(style)
                                    showSliderOptionDialog = false
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(3 - styleRow.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (showLibraryChipOrderDialog) {
        LibraryChipOrderDialog(
            initialOrder = libraryChipOrder,
            onDismiss = { showLibraryChipOrderDialog = false },
            onConfirm = { newOrder ->
                onLibraryChipOrderChange(newOrder.toLibraryFilterPreference())
                showLibraryChipOrderDialog = false
            },
        )
    }

    if (showPlaylistTagOrderDialog) {
        PlaylistTagOrderDialog(
            state = playlistTagsState,
            initialOrder = playlistTagOrder,
            onDismiss = { showPlaylistTagOrderDialog = false },
            onConfirm = { newOrder ->
                onPlaylistTagOrderChange(
                    newOrder.map(PlaylistTagUiModel::id).toPlaylistTagPreference(),
                )
                showPlaylistTagOrderDialog = false
            },
        )
    }

    if (showTagsManagementDialog) {
        TagsManagementDialog(
            onDismiss = { showTagsManagementDialog = false },
        )
    }

    var selectedSection by rememberSaveable { mutableStateOf(0) }
    val sections = listOf(R.string.theme, R.string.player, R.string.misc)

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                title = { Text(stringResource(R.string.appearance)) },
                navigationIcon = {
                    IconButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                    ) {
                        Icon(
                            painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                        )
                    }
                },
                )
                PrimaryTabRow(selectedTabIndex = selectedSection) {
                    sections.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedSection == index,
                            onClick = { selectedSection = index },
                            text = { Text(stringResource(title)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        val topPadding = innerPadding.calculateTopPadding()

        Column(
            Modifier
                .padding(top = topPadding)
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .verticalScroll(androidx.compose.runtime.key(selectedSection) { rememberScrollState() })
                .padding(bottom = SettingsDimensions.ScreenBottomPadding),
        ) {
            if (selectedSection == 0) {
                PreferenceGroup {
                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.enable_dynamic_theme)) },
                            icon = { Icon(painterResource(R.drawable.palette), null) },
                            checked = dynamicTheme,
                            onCheckedChange = onDynamicThemeChange,
                        )
                    }

                    item(visible = dynamicTheme && Build.VERSION.SDK_INT < Build.VERSION_CODES.S && wallpaperExtractionFailed) {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.wallpaper_permission)) },
                            description = stringResource(R.string.wallpaper_permission_desc),
                            icon = { Icon(painterResource(R.drawable.storage), null) },
                            onClick = {
                                val intent =
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.fromParts("package", context.packageName, null),
                                    )
                                context.startActivity(intent)
                            },
                        )
                    }

                    item(visible = !dynamicTheme) {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.random_theme_on_startup)) },
                            description = stringResource(R.string.random_theme_on_startup_desc),
                            icon = { Icon(painterResource(R.drawable.shuffle), null) },
                            checked = randomThemeOnStartup,
                            onCheckedChange = onRandomThemeOnStartupChange,
                        )
                    }

                    item(visible = !dynamicTheme || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.color_palette)) },
                            description = stringResource(R.string.customize_theme_colors),
                            icon = { Icon(painterResource(R.drawable.format_paint), null) },
                            onClick = { navController.navigate("settings/appearance/palette_picker") },
                        )
                    }

                    item {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.app_icon)) },
                            description = stringResource(R.string.app_icon_description),
                            icon = { Icon(painterResource(R.drawable.app_icon_small), null) },
                            onClick = { navController.navigate("settings/appearance/icon") },
                        )
                    }

                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.dark_theme)) },
                            icon = { Icon(painterResource(R.drawable.dark_mode), null) },
                            selectedValue = darkMode,
                            onValueSelected = onDarkModeChange,
                            valueText = {
                                when (it) {
                                    DarkMode.ON -> stringResource(R.string.dark_theme_on)
                                    DarkMode.OFF -> stringResource(R.string.dark_theme_off)
                                    DarkMode.AUTO -> stringResource(R.string.dark_theme_follow_system)
                                }
                            },
                        )
                    }

                    item(visible = useDarkTheme) {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.pure_black)) },
                            icon = { Icon(painterResource(R.drawable.contrast), null) },
                            checked = pureBlack,
                            onCheckedChange = onPureBlackChange,
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.disable_blur)) },
                            description = stringResource(R.string.disable_blur_desc),
                            icon = { Icon(painterResource(R.drawable.blur_off), null) },
                            checked = disableBlur,
                            onCheckedChange = onDisableBlurChange,
                        )
                    }

                    item {
                        val tierLabel =
                            when (deviceTier) {
                                moe.rukamori.archivetune.ui.theme.DevicePerformanceTier.LOW -> "Power-Optimized"
                                moe.rukamori.archivetune.ui.theme.DevicePerformanceTier.BALANCED -> "Balanced"
                                moe.rukamori.archivetune.ui.theme.DevicePerformanceTier.HIGH -> "Flagship"
                            }
                        EnumListPreference(
                            title = { Text("Liquid Glass quality") },
                            icon = { Icon(painterResource(R.drawable.blur_on), null) },
                            selectedValue = liquidGlassQuality,
                            onValueSelected = onLiquidGlassQualityChange,
                            isEnabled = !disableBlur,
                            valueText = { quality ->
                                when (quality) {
                                    LiquidGlassQuality.AUTO -> "Auto ($tierLabel)"
                                    LiquidGlassQuality.OPTICAL -> "Optical (Max 120fps)"
                                    LiquidGlassQuality.FROSTED -> "Frosted Blur"
                                    LiquidGlassQuality.REFRACTIVE -> "Refractive Glass"
                                }
                            },
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.disable_animations)) },
                            description = stringResource(R.string.disable_animations_desc),
                            icon = { Icon(painterResource(R.drawable.animation), null) },
                            checked = disableAnimations,
                            onCheckedChange = onDisableAnimationsChange,
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.force_high_refresh_rate)) },
                            description =
                                stringResource(
                                    R.string.max_supported_refresh_rate,
                                    supportedHighestFps.roundToInt(),
                                ),
                            icon = { Icon(painterResource(R.drawable.speed), null) },
                            checked = forceHighRefreshRate,
                            onCheckedChange = onForceHighRefreshRateChange,
                            isEnabled = isHighRefreshRateSupported,
                        )
                    }

                    item {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.blur_intensity)) },
                            description = stringResource(R.string.blur_intensity_value, blurRadius.roundToInt()),
                            icon = { Icon(painterResource(R.drawable.blur_on), null) },
                            isEnabled = !disableBlur,
                            content = {
                                Spacer(modifier = Modifier.height(10.dp))
                                Slider(
                                    value = blurRadius,
                                    onValueChange = onBlurRadiusChange,
                                    valueRange = 0f..64f,
                                    steps = 63,
                                    enabled = !disableBlur,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.album_backdrop)) },
                            description = stringResource(R.string.album_backdrop_desc),
                            icon = { Icon(painterResource(R.drawable.blur_on), null) },
                            checked = backdropEnabled,
                            onCheckedChange = onBackdropEnabledChange,
                        )
                    }

                    item {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.backdrop_blur_amount)) },
                            description = stringResource(R.string.backdrop_blur_amount_value, backdropBlurAmount),
                            icon = { Icon(painterResource(R.drawable.blur_on), null) },
                            isEnabled = backdropEnabled,
                            content = {
                                Spacer(modifier = Modifier.height(10.dp))
                                Slider(
                                    value = backdropBlurAmount.toFloat(),
                                    onValueChange = { onBackdropBlurAmountChange(it.roundToInt()) },
                                    valueRange = 0f..100f,
                                    steps = 19,
                                    enabled = backdropEnabled,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                        )
                    }

                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.font_preference)) },
                            description = stringResource(R.string.font_preference_desc),
                            icon = { Icon(painterResource(R.drawable.text_fields), null) },
                            selectedValue = fontPreference,
                            onValueSelected = onFontPreferenceSelected,
                            valueText = {
                                when (it) {
                                    AppFontPreference.DEFAULT -> stringResource(R.string.font_preference_default)
                                    AppFontPreference.SYSTEM -> stringResource(R.string.font_preference_system)
                                    AppFontPreference.CUSTOM -> stringResource(R.string.font_preference_custom)
                                }
                            },
                        )
                    }

                    item(visible = fontPreference == AppFontPreference.CUSTOM) {
                        val customFontDescription =
                            if (customFontName.isNotBlank()) {
                                customFontName
                            } else if (customFontUri.isBlank()) {
                                stringResource(R.string.custom_font_desc)
                            } else {
                                customFontUri
                            }
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.custom_font)) },
                            description = customFontDescription,
                            icon = { Icon(painterResource(R.drawable.text_fields), null) },
                            onClick = pickCustomFont,
                        )
                    }
                }

                SonoraStylePresetsSection(
                    currentPlayerDesign = playerDesignStyle,
                    currentPlayerBackground = playerBackground,
                    currentMiniPlayerBackground = miniPlayerBackground,
                    currentNavBarBackground = navigationBarBackground,
                    currentNavBarMode = navigationBarMode,
                    currentCustomColor = customThemeColor,
                    onApplyPreset = { preset ->
                        onDynamicThemeChange(false)
                        onCustomThemeColorChange(preset.accentHex)
                        onPlayerDesignStyleChange(preset.playerDesignStyle)
                        onPlayerBackgroundChange(preset.playerBackgroundStyle)
                        onMiniPlayerBackgroundChange(preset.miniPlayerBackgroundStyle)
                        onNavigationBarBackgroundChange(preset.navigationBarBackgroundStyle)
                        onNavigationBarModeChange(preset.navigationBarMode)
                    },
                )
            }

            if (selectedSection == 1) {
                PreferenceGroup {
                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.player_design_style)) },
                            icon = { Icon(painterResource(R.drawable.palette), null) },
                            selectedValue = playerDesignStyle,
                            onValueSelected = onPlayerDesignStyleChange,
                            valueText = {
                                when (it) {
                                    PlayerDesignStyle.V1 -> stringResource(R.string.player_design_v1)
                                    PlayerDesignStyle.V2 -> stringResource(R.string.player_design_v2)
                                    PlayerDesignStyle.V3 -> stringResource(R.string.player_design_v3)
                                    PlayerDesignStyle.V4 -> stringResource(R.string.player_design_v4)
                                    PlayerDesignStyle.V5 -> stringResource(R.string.player_design_v5)
                                    PlayerDesignStyle.V6 -> stringResource(R.string.player_design_v6)
                                    PlayerDesignStyle.V7 -> stringResource(R.string.player_design_v7)
                                    PlayerDesignStyle.V8 -> stringResource(R.string.player_design_v8)
                                    PlayerDesignStyle.V9 -> stringResource(R.string.player_design_v9)
                                    PlayerDesignStyle.V10 -> stringResource(R.string.player_design_v10)
                                }
                            },
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.show_player_volume_bar)) },
                            description =
                                if (isVolumeBarSupported) {
                                    null
                                } else {
                                    stringResource(R.string.player_volume_bar_v7_v8_only)
                                },
                            icon = { Icon(painterResource(R.drawable.volume_up), null) },
                            checked = showPlayerVolumeBar,
                            onCheckedChange = onShowPlayerVolumeBarChange,
                            isEnabled = isVolumeBarSupported,
                        )
                    }

                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.player_background_style)) },
                            description =
                                if (isPlayerStyleCustomizationEnabled) {
                                    null
                                } else {
                                    stringResource(R.string.player_background_style_v8_v9_desc)
                                },
                            icon = { Icon(painterResource(R.drawable.gradient), null) },
                            selectedValue = playerBackground,
                            onValueSelected = { selectedBackground ->
                                onPlayerBackgroundChange(selectedBackground)
                                when {
                                    selectedBackground == PlayerBackgroundStyle.CUSTOM -> {
                                        onLyricsBackgroundChange(LyricsBackgroundStyle.CUSTOM)
                                    }

                                    configuredLyricsBackground == LyricsBackgroundStyle.CUSTOM -> {
                                        onLyricsBackgroundChange(LyricsBackgroundStyle.DEFAULT)
                                    }
                                }
                            },
                            isEnabled = isPlayerStyleCustomizationEnabled,
                            valueText = {
                                when (it) {
                                    PlayerBackgroundStyle.DEFAULT -> stringResource(R.string.follow_theme)
                                    PlayerBackgroundStyle.GRADIENT -> stringResource(R.string.gradient)
                                    PlayerBackgroundStyle.CUSTOM -> stringResource(R.string.custom)
                                    PlayerBackgroundStyle.BLUR -> stringResource(R.string.player_background_blur)
                                    PlayerBackgroundStyle.COLORING -> stringResource(R.string.coloring)
                                    PlayerBackgroundStyle.BLUR_GRADIENT -> stringResource(R.string.blur_gradient)
                                    PlayerBackgroundStyle.GLOW -> stringResource(R.string.glow)
                                    PlayerBackgroundStyle.GLOW_ANIMATED -> "Glow Animated"
                                }
                            },
                        )
                    }

                    item {
                        ListPreference(
                            title = { Text(stringResource(R.string.lyrics_background_style)) },
                            icon = { Icon(painterResource(R.drawable.lyrics), null) },
                            selectedValue = lyricsBackground,
                            values = availableLyricsBackgroundStyles,
                            onValueSelected = onLyricsBackgroundChange,
                            isEnabled = playerBackground != PlayerBackgroundStyle.CUSTOM,
                            valueText = {
                                when (it) {
                                    LyricsBackgroundStyle.DEFAULT -> stringResource(R.string.lyrics_background_default)
                                    LyricsBackgroundStyle.FOLLOW_THEME -> stringResource(R.string.follow_theme)
                                    LyricsBackgroundStyle.COLORING -> stringResource(R.string.coloring)
                                    LyricsBackgroundStyle.CUSTOM -> stringResource(R.string.custom)
                                }
                            },
                        )
                    }

                    item(visible = playerBackground == PlayerBackgroundStyle.CUSTOM) {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.customized_background)) },
                            icon = { Icon(painterResource(R.drawable.image), null) },
                            onClick = { navController.navigate("customize_background") },
                        )
                    }

                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.mini_player_background_style)) },
                            icon = { Icon(painterResource(R.drawable.gradient), null) },
                            selectedValue = miniPlayerBackground,
                            onValueSelected = onMiniPlayerBackgroundSelected,
                            valueText = {
                                when (it) {
                                    MiniPlayerBackgroundStyle.THEME -> stringResource(R.string.follow_theme)
                                    MiniPlayerBackgroundStyle.GRADIENT -> stringResource(R.string.gradient)
                                    MiniPlayerBackgroundStyle.GLOW -> stringResource(R.string.glow)
                                    MiniPlayerBackgroundStyle.ACRYLIC -> stringResource(R.string.acrylic)
                                    MiniPlayerBackgroundStyle.BLUR -> stringResource(R.string.blur)
                                    MiniPlayerBackgroundStyle.GLASS -> stringResource(R.string.glass)
                                }
                            },
                        )
                    }

                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.navigation_bar_background_style)) },
                            icon = { Icon(painterResource(R.drawable.gradient), null) },
                            selectedValue = navigationBarBackground,
                            isEnabled = navigationBarMode != NavigationBarMode.APPLE_MUSIC,
                            description = if (navigationBarMode == NavigationBarMode.APPLE_MUSIC) {
                                stringResource(R.string.navigation_bar_background_apple_music)
                            } else {
                                null
                            },
                            onValueSelected = onNavigationBarBackgroundSelected,
                            valueText = {
                                when (it) {
                                    NavigationBarBackgroundStyle.THEME -> stringResource(R.string.follow_theme)
                                    NavigationBarBackgroundStyle.BLUR -> stringResource(R.string.blur)
                                    NavigationBarBackgroundStyle.ACRYLIC -> stringResource(R.string.acrylic)
                                    NavigationBarBackgroundStyle.GLASS -> stringResource(R.string.glass)
                                }
                            },
                        )
                    }

                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.navigation_bar_mode)) },
                            icon = { Icon(painterResource(R.drawable.palette), null) },
                            selectedValue = navigationBarMode,
                            onValueSelected = onNavigationBarModeChange,
                            valueText = {
                                when (it) {
                                    NavigationBarMode.CONNECTED -> stringResource(R.string.navigation_bar_mode_connected)
                                    NavigationBarMode.STANDALONE -> stringResource(R.string.navigation_bar_mode_standalone)
                                    NavigationBarMode.APPLE_MUSIC -> stringResource(R.string.navigation_bar_mode_apple_music)
                                }
                            },
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.hide_player_thumbnail)) },
                            description = stringResource(R.string.hide_player_thumbnail_desc),
                            icon = { Icon(painterResource(R.drawable.hide_image), null) },
                            checked = hidePlayerThumbnail,
                            onCheckedChange = onHidePlayerThumbnailChange,
                        )
                    }

                    item {
                        ThumbnailCornerRadiusSelectorButton(
                            onRadiusSelected = {},
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.crop_thumbnail_to_square)) },
                            description = stringResource(R.string.crop_thumbnail_to_square_desc),
                            icon = { Icon(painterResource(R.drawable.image), null) },
                            checked = cropThumbnailToSquare,
                            onCheckedChange = onCropThumbnailToSquareChange,
                        )
                    }

                    item {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.aod_customize_title)) },
                            description = stringResource(R.string.aod_customize_entry_desc),
                            icon = { Icon(painterResource(R.drawable.bedtime), null) },
                            onClick = { navController.navigate("settings/appearance/aod_customized") },
                        )
                    }

                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.player_buttons_style)) },
                            description =
                                if (isPlayerStyleCustomizationEnabled) {
                                    null
                                } else {
                                    stringResource(R.string.player_background_style_v8_v9_desc)
                                },
                            icon = { Icon(painterResource(R.drawable.palette), null) },
                            selectedValue = playerButtonsStyle,
                            onValueSelected = onPlayerButtonsStyleChange,
                            isEnabled = isPlayerStyleCustomizationEnabled,
                            valueText = {
                                when (it) {
                                    PlayerButtonsStyle.DEFAULT -> stringResource(R.string.default_style)
                                    PlayerButtonsStyle.SECONDARY -> stringResource(R.string.secondary_color_style)
                                }
                            },
                        )
                    }

                    item {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.player_slider_style)) },
                            description = sliderStyleLabel(sliderStyle),
                            icon = { Icon(painterResource(R.drawable.sliders), null) },
                            onClick = {
                                showSliderOptionDialog = true
                            },
                            isEnabled = isPlayerStyleCustomizationEnabled,
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.enable_swipe_thumbnail)) },
                            icon = { Icon(painterResource(R.drawable.swipe), null) },
                            checked = swipeThumbnail,
                            onCheckedChange = onSwipeThumbnailChange,
                        )
                    }

                    item(visible = swipeThumbnail) {
                        var showSensitivityDialog by rememberSaveable { mutableStateOf(false) }

                        if (showSensitivityDialog) {
                            var tempSensitivity by remember { mutableFloatStateOf(swipeSensitivity) }

                            DefaultDialog(
                                onDismiss = {
                                    tempSensitivity = swipeSensitivity
                                    showSensitivityDialog = false
                                },
                                buttons = {
                                    TextButton(
                                        onClick = {
                                            tempSensitivity = 0.73f
                                        },
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text(stringResource(R.string.reset))
                                    }

                                    Spacer(modifier = Modifier.weight(1f))

                                    TextButton(
                                        onClick = {
                                            tempSensitivity = swipeSensitivity
                                            showSensitivityDialog = false
                                        },
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text(stringResource(android.R.string.cancel))
                                    }
                                    TextButton(
                                        onClick = {
                                            onSwipeSensitivityChange(tempSensitivity)
                                            showSensitivityDialog = false
                                        },
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text(stringResource(android.R.string.ok))
                                    }
                                },
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(16.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.swipe_sensitivity),
                                        style = MaterialTheme.typography.headlineSmall,
                                        modifier = Modifier.padding(bottom = 16.dp),
                                    )

                                    Text(
                                        text = stringResource(R.string.sensitivity_percentage, (tempSensitivity * 100).roundToInt()),
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.padding(bottom = 16.dp),
                                    )

                                    Slider(
                                        value = tempSensitivity,
                                        onValueChange = { tempSensitivity = it },
                                        valueRange = 0f..1f,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        PreferenceEntry(
                            title = { Text(stringResource(R.string.swipe_sensitivity)) },
                            description = stringResource(R.string.sensitivity_percentage, (swipeSensitivity * 100).roundToInt()),
                            icon = { Icon(painterResource(R.drawable.tune), null) },
                            onClick = { showSensitivityDialog = true },
                        )
                    }
                }
            }

            if (selectedSection == 2) {
                PreferenceGroup {
                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.quick_picks_display_mode)) },
                            icon = { Icon(painterResource(R.drawable.grid_view), null) },
                            selectedValue = quickPicksDisplayMode,
                            onValueSelected = onQuickPicksDisplayModeChange,
                            valueText = {
                                when (it) {
                                    QuickPicksDisplayMode.CARD -> stringResource(R.string.quick_picks_display_mode_card)
                                    QuickPicksDisplayMode.LIST -> stringResource(R.string.quick_picks_display_mode_list)
                                }
                            },
                        )
                    }

                    item {
                        EnumListPreference(
                            title = { Text(stringResource(R.string.default_open_tab)) },
                            icon = { Icon(painterResource(R.drawable.nav_bar), null) },
                            selectedValue = defaultOpenTab,
                            onValueSelected = onDefaultOpenTabChange,
                            valueText = {
                                when (it) {
                                    NavigationTab.HOME -> stringResource(R.string.home)
                                    NavigationTab.SEARCH -> stringResource(R.string.search)
                                    NavigationTab.LIBRARY -> stringResource(R.string.filter_library)
                                }
                            },
                        )
                    }

                    item {
                        ListPreference(
                            title = { Text(stringResource(R.string.default_lib_chips)) },
                            icon = { Icon(painterResource(R.drawable.tab), null) },
                            selectedValue = defaultChip,
                            values = DefaultLibraryFilterOrder,
                            valueText = {
                                when (it) {
                                    LibraryFilter.SONGS -> stringResource(R.string.songs)
                                    LibraryFilter.ARTISTS -> stringResource(R.string.artists)
                                    LibraryFilter.ALBUMS -> stringResource(R.string.albums)
                                    LibraryFilter.PLAYLISTS -> stringResource(R.string.playlists)
                                    LibraryFilter.PODCASTS -> stringResource(R.string.podcast)
                                    LibraryFilter.SPOTIFY -> stringResource(R.string.spotify_playlists)
                                    LibraryFilter.LIBRARY -> stringResource(R.string.filter_library)
                                }
                            },
                            onValueSelected = onDefaultChipChange,
                        )
                    }

                    item {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.arrange_library_chips)) },
                            description = stringResource(R.string.arrange_library_chips_desc),
                            icon = { Icon(painterResource(R.drawable.tab), null) },
                            onClick = { showLibraryChipOrderDialog = true },
                        )
                    }

                    item {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.arrange_playlist_tags)) },
                            description = stringResource(R.string.arrange_playlist_tags_desc),
                            icon = { Icon(painterResource(R.drawable.style), null) },
                            onClick = { showPlaylistTagOrderDialog = true },
                        )
                    }

                    item {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.manage_playlist_tags)) },
                            description = stringResource(R.string.manage_playlist_tags_desc),
                            icon = { Icon(painterResource(R.drawable.style), null) },
                            onClick = { showTagsManagementDialog = true },
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.show_home_category_chips)) },
                            description = stringResource(R.string.show_home_category_chips_desc),
                            icon = { Icon(painterResource(R.drawable.home_outlined), null) },
                            checked = showHomeCategoryChips,
                            onCheckedChange = onShowHomeCategoryChipsChange,
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.show_tags_in_library)) },
                            description = stringResource(R.string.show_tags_in_library_desc),
                            icon = { Icon(painterResource(R.drawable.filter_alt), null) },
                            checked = showTagsInLibrary,
                            onCheckedChange = onShowTagsInLibraryChange,
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.swipe_song_to_add)) },
                            icon = { Icon(painterResource(R.drawable.swipe), null) },
                            checked = swipeToSong,
                            onCheckedChange = onSwipeToSongChange,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassPerformanceWarningDialog(
    onApply: () -> Unit,
    onCancel: () -> Unit,
) {
    DefaultDialog(
        onDismiss = onCancel,
        title = { Text(stringResource(R.string.glass_performance_warning_title)) },
        buttons = {
            TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.cancel))
            }
            TextButton(onClick = onApply, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.apply))
            }
        },
    ) {
        Text(stringResource(R.string.glass_performance_warning))
    }
}

@Composable
fun ApplyRefreshRate(
    isEnabled: Boolean,
    targetFps: Float,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val requestedFps = if (isEnabled) targetFps else DEFAULT_REFRESH_RATE_REQUEST

    DisposableEffect(view, activity, requestedFps) {
        applyRefreshRate(
            view = view,
            activity = activity,
            requestedFps = requestedFps,
        )

        onDispose {
            applyRefreshRate(
                view = view,
                activity = activity,
                requestedFps = DEFAULT_REFRESH_RATE_REQUEST,
            )
        }
    }
}

@Composable
private fun rememberSupportedHighestFps(): Float {
    val view = LocalView.current

    return remember(view) {
        val display = view.display
        display
            ?.supportedModes
            ?.maxOfOrNull { mode -> mode.refreshRate }
            ?: display?.refreshRate
            ?: DEFAULT_STANDARD_REFRESH_RATE_FPS
    }
}

private fun applyRefreshRate(
    view: View,
    activity: Activity?,
    requestedFps: Float,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        view.setRequestedFrameRate(requestedFps)
        return
    }

    activity?.window?.let { window ->
        val attributes = window.attributes
        if (attributes.preferredRefreshRate != requestedFps) {
            attributes.preferredRefreshRate = requestedFps
            window.attributes = attributes
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

private const val HIGH_REFRESH_RATE_THRESHOLD_FPS = 60.5f
private const val DEFAULT_STANDARD_REFRESH_RATE_FPS = 60f
private const val DEFAULT_REFRESH_RATE_REQUEST = 0f

@Composable
private fun SliderStyleOptionCard(
    sliderStyle: SliderStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var sliderValue by remember {
        mutableFloatStateOf(0.5f)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .border(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(16.dp),
                ).clickable(onClick = onClick)
                .padding(16.dp),
    ) {
        StyledPlaybackSlider(
            sliderStyle = sliderStyle,
            value = sliderValue,
            valueRange = 0f..1f,
            onValueChange = { sliderValue = it },
            onValueChangeFinished = {},
            activeColor = MaterialTheme.colorScheme.primary,
            isPlaying = true,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
        )

        Text(
            text = sliderStyleLabel(sliderStyle),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun sliderStyleLabel(sliderStyle: SliderStyle): String =
    when (sliderStyle) {
        SliderStyle.Standard -> stringResource(R.string.slider_style_standard)
        SliderStyle.Wavy -> stringResource(R.string.slider_style_wavy)
        SliderStyle.Thick -> stringResource(R.string.slider_style_thick)
        SliderStyle.Circular -> stringResource(R.string.slider_style_circular)
        SliderStyle.Simple -> stringResource(R.string.slider_style_simple)
    }

enum class DarkMode {
    ON,
    OFF,
    AUTO,
}

enum class NavigationTab {
    HOME,
    SEARCH,
    LIBRARY,
}

enum class PlayerTextAlignment {
    SIDED,
    CENTER,
}

enum class LyricsPosition {
    LEFT,
    CENTER,
    RIGHT,
}

private data class SonoraAppearancePreset(
    val name: String,
    val subtitle: String,
    val accentHex: String,
    val primarySwatch: Color,
    val secondarySwatch: Color,
    val playerDesignStyle: PlayerDesignStyle,
    val playerBackgroundStyle: PlayerBackgroundStyle,
    val miniPlayerBackgroundStyle: MiniPlayerBackgroundStyle,
    val navigationBarBackgroundStyle: NavigationBarBackgroundStyle,
    val navigationBarMode: NavigationBarMode,
)

private val SonoraAppearancePresets =
    listOf(
        SonoraAppearancePreset(
            name = "Sonora Aurora",
            subtitle = "V8 Glass • Glow",
            accentHex = "#22D3EE",
            primarySwatch = Color(0xFF22D3EE),
            secondarySwatch = Color(0xFF818CF8),
            playerDesignStyle = PlayerDesignStyle.V8,
            playerBackgroundStyle = PlayerBackgroundStyle.GLOW,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.GLASS,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.GLASS,
            navigationBarMode = NavigationBarMode.CONNECTED,
        ),
        SonoraAppearancePreset(
            name = "BitChord Studio",
            subtitle = "V9 • Apple Dock",
            accentHex = "#38BDF8",
            primarySwatch = Color(0xFF38BDF8),
            secondarySwatch = Color(0xFF2DD4BF),
            playerDesignStyle = PlayerDesignStyle.V9,
            playerBackgroundStyle = PlayerBackgroundStyle.BLUR_GRADIENT,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.ACRYLIC,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.ACRYLIC,
            navigationBarMode = NavigationBarMode.APPLE_MUSIC,
        ),
        SonoraAppearancePreset(
            name = "Emerald Glass",
            subtitle = "V8 • Frosted Blur",
            accentHex = "#10B981",
            primarySwatch = Color(0xFF10B981),
            secondarySwatch = Color(0xFF14B8A6),
            playerDesignStyle = PlayerDesignStyle.V8,
            playerBackgroundStyle = PlayerBackgroundStyle.BLUR,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.GLASS,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.GLASS,
            navigationBarMode = NavigationBarMode.CONNECTED,
        ),
        SonoraAppearancePreset(
            name = "Sunset Amber",
            subtitle = "V7 • Warm Gradient",
            accentHex = "#FB923C",
            primarySwatch = Color(0xFFFB923C),
            secondarySwatch = Color(0xFFF43F5E),
            playerDesignStyle = PlayerDesignStyle.V7,
            playerBackgroundStyle = PlayerBackgroundStyle.GRADIENT,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.GRADIENT,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.ACRYLIC,
            navigationBarMode = NavigationBarMode.STANDALONE,
        ),
        SonoraAppearancePreset(
            name = "Obsidian Minimal",
            subtitle = "V8 • Clean Slate",
            accentHex = "#94A3B8",
            primarySwatch = Color(0xFF94A3B8),
            secondarySwatch = Color(0xFF475569),
            playerDesignStyle = PlayerDesignStyle.V8,
            playerBackgroundStyle = PlayerBackgroundStyle.DEFAULT,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.THEME,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.THEME,
            navigationBarMode = NavigationBarMode.STANDALONE,
        ),
        SonoraAppearancePreset(
            name = "Crimson Velvet",
            subtitle = "V8 • Animated Glow",
            accentHex = "#F43F5E",
            primarySwatch = Color(0xFFF43F5E),
            secondarySwatch = Color(0xFFFB7185),
            playerDesignStyle = PlayerDesignStyle.V8,
            playerBackgroundStyle = PlayerBackgroundStyle.GLOW_ANIMATED,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.GLOW,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.GLASS,
            navigationBarMode = NavigationBarMode.CONNECTED,
        ),
        SonoraAppearancePreset(
            name = "Arctic Frost",
            subtitle = "V9 • Ice Blur",
            accentHex = "#60A5FA",
            primarySwatch = Color(0xFF60A5FA),
            secondarySwatch = Color(0xFFE0F2FE),
            playerDesignStyle = PlayerDesignStyle.V9,
            playerBackgroundStyle = PlayerBackgroundStyle.BLUR,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.BLUR,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.BLUR,
            navigationBarMode = NavigationBarMode.APPLE_MUSIC,
        ),
        SonoraAppearancePreset(
            name = "Midnight Gold",
            subtitle = "V8 • Luxury Blur",
            accentHex = "#FBBF24",
            primarySwatch = Color(0xFFFBBF24),
            secondarySwatch = Color(0xFFF59E0B),
            playerDesignStyle = PlayerDesignStyle.V8,
            playerBackgroundStyle = PlayerBackgroundStyle.BLUR_GRADIENT,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.ACRYLIC,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.ACRYLIC,
            navigationBarMode = NavigationBarMode.APPLE_MUSIC,
        ),
        SonoraAppearancePreset(
            name = "Rose Quartz",
            subtitle = "V9 • Pastel Gradient",
            accentHex = "#F472B6",
            primarySwatch = Color(0xFFF472B6),
            secondarySwatch = Color(0xFFC084FC),
            playerDesignStyle = PlayerDesignStyle.V9,
            playerBackgroundStyle = PlayerBackgroundStyle.GRADIENT,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.GRADIENT,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.GLASS,
            navigationBarMode = NavigationBarMode.CONNECTED,
        ),
        SonoraAppearancePreset(
            name = "Forest Moss",
            subtitle = "V7 • Deep Blur",
            accentHex = "#34D399",
            primarySwatch = Color(0xFF34D399),
            secondarySwatch = Color(0xFF059669),
            playerDesignStyle = PlayerDesignStyle.V7,
            playerBackgroundStyle = PlayerBackgroundStyle.BLUR,
            miniPlayerBackgroundStyle = MiniPlayerBackgroundStyle.BLUR,
            navigationBarBackgroundStyle = NavigationBarBackgroundStyle.BLUR,
            navigationBarMode = NavigationBarMode.STANDALONE,
        ),
    )

@Composable
private fun SonoraStylePresetsSection(
    currentPlayerDesign: PlayerDesignStyle,
    currentPlayerBackground: PlayerBackgroundStyle,
    currentMiniPlayerBackground: MiniPlayerBackgroundStyle,
    currentNavBarBackground: NavigationBarBackgroundStyle,
    currentNavBarMode: NavigationBarMode,
    currentCustomColor: String,
    onApplyPreset: (SonoraAppearancePreset) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.sonora_appearance_presets),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(SonoraAppearancePresets, key = { it.name }) { preset ->
                val isSelected =
                    currentPlayerDesign == preset.playerDesignStyle &&
                        currentPlayerBackground == preset.playerBackgroundStyle &&
                        currentMiniPlayerBackground == preset.miniPlayerBackgroundStyle &&
                        currentNavBarBackground == preset.navigationBarBackgroundStyle &&
                        currentNavBarMode == preset.navigationBarMode &&
                        currentCustomColor.equals(preset.accentHex, ignoreCase = true)
                val shape = remember { SonoraContinuousShape(20.dp) }
                Column(
                    modifier =
                        Modifier
                            .width(142.dp)
                            .sonoraLightweightGlass(
                                shape = shape,
                                tintColor = if (isSelected) preset.primarySwatch.copy(alpha = 0.16f) else null,
                            ).then(
                                if (isSelected) {
                                    Modifier.border(1.5.dp, preset.primarySwatch, shape)
                                } else {
                                    Modifier
                                },
                            ).clip(shape)
                            .clickable { onApplyPreset(preset) }
                            .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(preset.primarySwatch, preset.secondarySwatch),
                                    ),
                                ),
                    )
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = preset.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
