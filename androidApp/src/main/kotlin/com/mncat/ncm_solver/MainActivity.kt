package com.mncat.ncm_solver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val viewModel: UiViewModel = viewModel()
            // 设置页按系统返回键回到主页，而不是直接退出应用
            BackHandler(enabled = viewModel.page == Page.SETTINGS) {
                viewModel.page = Page.HOME
            }
            App(viewModel)
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
