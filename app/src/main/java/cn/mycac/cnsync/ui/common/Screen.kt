package cn.mycac.cnsync.ui.common

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mycac.cnsync.app.AppContainer
import cn.mycac.cnsync.app.CnSyncApp
import cn.mycac.cnsync.ui.theme.Palette

/** 可滚动的页面主体：深色底、状态栏留白、区块间距 12dp。 */
@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            .background(Palette.Bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** 从上下文取应用级依赖。 */
val Context.container: AppContainer get() = (applicationContext as CnSyncApp).container

/** 在组合中取应用级依赖。 */
@Composable
fun appContainer(): AppContainer = LocalContext.current.container

/** 区服代码的中文名。 */
fun regionLabel(region: String): String = when (region) {
    "china" -> "国服"
    "international" -> "国际服"
    else -> region
}
