package cn.sta1n.nai2android

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NaiApp(viewModel: NaiViewModel) {
    val notificationState = rememberNotificationHostState()
    val saveableStateHolder = rememberSaveableStateHolder()
    val tabScreens = remember {
        listOf(
            AppScreen.CREATE,
            AppScreen.GALLERY,
            AppScreen.PRESETS,
            AppScreen.SETTINGS
        )
    }
    val tabLabels = remember { listOf("创作", "图库", "预设", "设置") }

    val pagerState = rememberPagerState(
        initialPage = tabScreens.indexOf(viewModel.screen).coerceAtLeast(0),
        pageCount = { tabScreens.size }
    )

    LaunchedEffect(viewModel.screen) {
        val target = tabScreens.indexOf(viewModel.screen)
        if (target >= 0 && pagerState.currentPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val settled = tabScreens.getOrNull(page) ?: return@collect
            if (viewModel.screen != settled) viewModel.selectScreen(settled)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.notifications.collect { message ->
            notificationState.show(message)
        }
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    val hazeState = remember { HazeState() }

    CompositionLocalProvider(LocalHazeState provides hazeState) {
        Box(modifier = Modifier.fillMaxSize()) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = drawerState.isOpen || viewModel.screen == AppScreen.CREATE,
                drawerContent = {
                    AppToolDrawerContent(
                        viewModel = viewModel,
                        onSelectScreen = { screen ->
                            viewModel.selectScreen(screen)
                            drawerScope.launch { drawerState.close() }
                        }
                    )
                }
            ) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0.dp)
                ) { paddingValues ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .navigationBarsPadding()
                            .imePadding()
                    ) {
                        CompactTopBar(
                            tabLabels = tabLabels,
                            selectedIndex = tabScreens.indexOf(viewModel.screen).coerceAtLeast(0),
                            indicatorOffsetFraction = pagerState.currentPage + pagerState.currentPageOffsetFraction,
                            balance = viewModel.balance,
                            onSelectTab = { index ->
                                tabScreens.getOrNull(index)?.let(viewModel::selectScreen)
                            },
                            onOpenDrawer = { drawerScope.launch { drawerState.open() } }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clipToBounds()
                                .hazeSource(state = hazeState)
                        ) {
                            val parentOverscroll = LocalOverscrollConfiguration.current
                            CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier.fillMaxSize(),
                                    beyondViewportPageCount = 1
                                ) { page ->
                                    CompositionLocalProvider(LocalOverscrollConfiguration provides parentOverscroll) {
                                        val screen = tabScreens[page]
                                        val pageOffset = (
                                            (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                                        ).absoluteValue.coerceIn(0f, 1f)

                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    alpha = 1f - (pageOffset * 0.2f)
                                                    val scale = 1f - (pageOffset * 0.025f)
                                                    scaleX = scale
                                                    scaleY = scale
                                                }
                                        ) {
                                            saveableStateHolder.SaveableStateProvider(screen.name) {
                                                when (screen) {
                                                    AppScreen.CREATE -> CreateScreen(viewModel, Modifier.fillMaxSize())
                                                    AppScreen.GALLERY -> GalleryScreen(viewModel, Modifier.fillMaxSize())
                                                    AppScreen.PRESETS -> PresetsScreen(viewModel, Modifier.fillMaxSize())
                                                    AppScreen.SETTINGS -> SettingsScreen(viewModel, Modifier.fillMaxSize())
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            NotificationHost(
                state = notificationState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .zIndex(1f)
            )
        }
    }
}

/**
 * 极简顶栏（对齐 GptImagePlayground）：左侧抽屉按钮 + 分段导航 + 右侧余额徽章。
 */
@Composable
private fun CompactTopBar(
    tabLabels: List<String>,
    selectedIndex: Int,
    indicatorOffsetFraction: Float,
    balance: Int?,
    onSelectTab: (Int) -> Unit,
    onOpenDrawer: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HeaderIconButton(
            icon = Icons.Filled.Menu,
            contentDescription = "打开工具抽屉",
            onClick = onOpenDrawer
        )
        SegmentTabs(
            options = tabLabels,
            selectedIndex = selectedIndex,
            onSelect = onSelectTab,
            modifier = Modifier.weight(1f),
            indicatorOffsetFraction = indicatorOffsetFraction
        )
        if (balance != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = "$balance",
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun AppToolDrawerContent(
    viewModel: NaiViewModel,
    onSelectScreen: (AppScreen) -> Unit
) {
    ModalDrawerSheet(
        modifier = Modifier.width(288.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "Nai2 Studio",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp
            )
            val modelLabel = naiModelDisplayName(viewModel.effectiveModel)
            val balanceText = viewModel.balance?.let { "$it 点" } ?: "未查询"
            Text(
                "模型：$modelLabel\n余额：$balanceText",
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )

            val itemColors = NavigationDrawerItemDefaults.colors(
                selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                selectedIconColor = MaterialTheme.colorScheme.onSurface,
                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                unselectedContainerColor = MaterialTheme.colorScheme.surface
            )

            NavigationDrawerItem(
                label = { Text("创作工作台", fontSize = 14.sp) },
                selected = viewModel.screen == AppScreen.CREATE,
                onClick = { onSelectScreen(AppScreen.CREATE) },
                icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                colors = itemColors
            )
            NavigationDrawerItem(
                label = { Text("应用图库", fontSize = 14.sp) },
                selected = viewModel.screen == AppScreen.GALLERY,
                onClick = { onSelectScreen(AppScreen.GALLERY) },
                icon = { Icon(Icons.Filled.Collections, contentDescription = null) },
                colors = itemColors
            )
            NavigationDrawerItem(
                label = { Text("我的预设", fontSize = 14.sp) },
                selected = viewModel.screen == AppScreen.PRESETS,
                onClick = { onSelectScreen(AppScreen.PRESETS) },
                icon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                colors = itemColors
            )
            NavigationDrawerItem(
                label = { Text("连接与外观", fontSize = 14.sp) },
                selected = viewModel.screen == AppScreen.SETTINGS,
                onClick = { onSelectScreen(AppScreen.SETTINGS) },
                icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                colors = itemColors
            )
        }
    }
}
