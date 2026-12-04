package com.mncat.ncm_solver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.ViewModelProvider

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: UiViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 与 Compose 的 viewModel() 共用同一个 ViewModelStore，onResume 里也能直接刷新
        viewModel = ViewModelProvider(this)[UiViewModel::class.java]

        setContent {
            // 设置页按系统返回键回到主页，而不是直接退出应用
            BackHandler(enabled = viewModel.page == Page.SETTINGS) {
                viewModel.page = Page.HOME
            }
            App(viewModel)
        }
    }

    override fun onResume() {
        super.onResume()
        // 回到前台时重新读取系统壁纸（首次启动也走这里，重复请求会自动取消上一次）
        viewModel.refreshWallpaperColor()
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
