package local.stegovault.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.stegovault.MainViewModel
import local.stegovault.R

private class Tab(val title: String, val icon: Int)

private val Tabs = listOf(
    Tab("加密藏入", R.drawable.ic_hide),
    Tab("解密提取", R.drawable.ic_reveal),
    Tab("安全与原理", R.drawable.ic_info),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StegoVaultApp(vm: MainViewModel) {
    Scaffold(
        topBar = { TopBar(vm.isNative) },
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                Tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = vm.tab == index,
                        onClick = { vm.tab = index },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(tab.title) },
                    )
                }
            }
        },
    ) { padding ->
        // 每个页签独立的滚动位置。
        key(vm.tab) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (vm.tab) {
                    0 -> HideScreen(vm)
                    1 -> RevealScreen(vm)
                    else -> InfoScreen(vm.isNative)
                }
            }
        }
    }
}

@Composable
private fun TopBar(isNative: Boolean) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "STEGOVAULT",
                color = Emerald,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                fontSize = 22.sp,
                letterSpacing = 3.sp,
            )
            if (isNative) Badge("Native Crypto", Emerald) else Badge("Demo Mode", Amber)
        }
        Text(
            if (isNative) "Argon2id + ChaCha20" else "演示算法 PBKDF2 + AES-GCM（非 Argon2id + ChaCha20）",
            color = if (isNative) Amethyst else Amber,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
        )
    }
}
