package cn.mycac.cnsync.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import cn.mycac.cnsync.ui.common.appContainer
import cn.mycac.cnsync.ui.components.BottomNav
import cn.mycac.cnsync.ui.components.NavTab
import cn.mycac.cnsync.ui.detail.DetailScreen
import cn.mycac.cnsync.ui.detail.DetailViewModel
import cn.mycac.cnsync.ui.home.HomeScreen
import cn.mycac.cnsync.ui.home.HomeViewModel
import cn.mycac.cnsync.ui.records.RecordsScreen
import cn.mycac.cnsync.ui.records.RecordsViewModel
import cn.mycac.cnsync.ui.settings.SettingsScreen
import cn.mycac.cnsync.ui.settings.SettingsViewModel
import cn.mycac.cnsync.ui.setup.SetupScreen
import cn.mycac.cnsync.ui.setup.SetupViewModel
import cn.mycac.cnsync.ui.theme.Palette
import cn.mycac.cnsync.ui.sync.ScheduleScreen
import cn.mycac.cnsync.ui.sync.ProgressScreen
import cn.mycac.cnsync.sync.SyncService
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext

/** 页面路由。 */
object Routes {
    const val SETUP = "setup"
    const val HOME = "home"
    const val RECORDS = "records"
    const val SETTINGS = "settings"
    const val SCHEDULE = "schedule"
    const val PROGRESS = "progress"
    const val DETAIL = "detail/{id}"

    /** 记录详情路由。 */
    fun detail(id: String) = "detail/$id"
}

/** 外部（悬浮窗）要求打开的页面。 */
sealed interface Destination {
    /** 某条记录详情。 */
    data class Record(val id: String) : Destination

    /** 设置页。 */
    data object Settings : Destination

    /** 首次设置。 */
    data object Setup : Destination

    /** 当前自动同步进度。 */
    data object Progress : Destination
}

/** 应用页面与底部导航；起始页由是否已保存凭证决定。 */
@Composable
fun AppNavigation(startAtSetup: Boolean, request: Destination?, onRequestHandled: () -> Unit) {
    val nav = rememberNavController()
    val container = appContainer()
    val context = LocalContext.current
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tab = when (route) {
        Routes.HOME -> NavTab.HOME
        Routes.RECORDS, Routes.DETAIL -> NavTab.RECORDS
        Routes.SETTINGS -> NavTab.SETTINGS
        else -> null
    }

    LaunchedEffect(request) {
        when (request) {
            is Destination.Record -> {
                nav.switchTab(Routes.RECORDS)
                nav.navigate(Routes.detail(request.id))
            }
            Destination.Settings -> nav.switchTab(Routes.SETTINGS)
            Destination.Setup -> nav.navigate(Routes.SETUP)
            Destination.Progress -> nav.navigate(Routes.PROGRESS) { launchSingleTop = true }
            null -> return@LaunchedEffect
        }
        onRequestHandled()
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        Box(Modifier.weight(1f)) {
            NavHost(nav, startDestination = if (startAtSetup) Routes.SETUP else Routes.HOME) {
                composable(Routes.SETUP) {
                    SetupScreen(viewModel { SetupViewModel(container) }) {
                        nav.navigate(Routes.HOME) { popUpTo(Routes.SETUP) { inclusive = true } }
                    }
                }
                composable(Routes.HOME) {
                    HomeScreen(
                        viewModel { HomeViewModel(container) },
                        onSetup = { nav.navigate(Routes.SETUP) },
                        onRecords = { nav.switchTab(Routes.RECORDS) },
                        onSchedule = { nav.navigate(Routes.SCHEDULE) },
                        onSettings = { nav.switchTab(Routes.SETTINGS) },
                        onProgress = { nav.navigate(Routes.PROGRESS) { launchSingleTop = true } },
                        onSync = { preview ->
                            if (!container.sync.state.value.running) {
                                try {
                                    SyncService.start(context, preview)
                                } catch (_: IllegalStateException) {
                                    Toast.makeText(context, "系统未允许启动同步服务", Toast.LENGTH_LONG).show()
                                }
                            }
                            nav.navigate(Routes.PROGRESS) { launchSingleTop = true }
                        },
                    )
                }
                composable(Routes.SCHEDULE) {
                    ScheduleScreen(onBack = { nav.popBackStack() }, onSetup = { nav.navigate(Routes.SETUP) })
                }
                composable(Routes.PROGRESS) {
                    ProgressScreen(onBack = { nav.popBackStack() }, onRecords = { nav.switchTab(Routes.RECORDS) })
                }
                composable(Routes.RECORDS) {
                    RecordsScreen(viewModel { RecordsViewModel(container) }) { nav.navigate(Routes.detail(it)) }
                }
                composable(Routes.DETAIL, arguments = listOf(navArgument("id") { type = NavType.StringType })) { backStack ->
                    val id = backStack.arguments?.getString("id").orEmpty()
                    DetailScreen(viewModel(key = id) { DetailViewModel(container, id) }) { nav.popBackStack() }
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(viewModel { SettingsViewModel(container) })
                }
            }
        }
        if (tab != null) {
            BottomNav(tab) { selected ->
                nav.switchTab(
                    when (selected) {
                        NavTab.HOME -> Routes.HOME
                        NavTab.RECORDS -> Routes.RECORDS
                        NavTab.SETTINGS -> Routes.SETTINGS
                    },
                )
            }
        }
    }
}

/** 切换底部标签：回到首页之上，不重复堆叠同一页。 */
private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = route != Routes.HOME }
        launchSingleTop = true
        restoreState = false
    }
}
