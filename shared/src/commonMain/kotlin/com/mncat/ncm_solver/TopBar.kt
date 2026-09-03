package com.mncat.ncm_solver

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

@Composable
fun TopBar(
    viewModel: UiViewModel
) {
    Surface(
        color = MainPurple,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding() // 避开手机顶部状态栏
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 音符图标
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            // 标题 "NCM Solver"
            Text(
                text = "NCM Solver",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )

            // 右侧总数量标签（例如："3 首"）
            if (viewModel.songs.isNotEmpty()) {
                Checkbox(
                    checked = viewModel.songs.all { it.isSelected },
                    modifier = Modifier.padding(vertical = 0.dp).size(16.dp).offset((-16).dp),
                    onCheckedChange = {
                        // 如果当前是全选状态，则全部取消；否则（部分选中或全未选中），则全部选中。
                        val isAllSelected = viewModel.songs.all { it.isSelected }
                        val targetState = !isAllSelected

                        for (index in viewModel.songs.indices) {
                            // 使用 copy() 创建新对象并替换原有对象，这会触发 Compose 重组
                            viewModel.songs[index] = viewModel.songs[index].copy(isSelected = targetState)
                        }
                    }
                )

                Surface(
                    color = Color.White.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "${viewModel.songs.size} 首",
                        fontSize = 13.sp,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            } else if (viewModel.page == Page.HOME) {
                IconButton(
                    onClick = {
                        viewModel.settingsIsUnsaved = false
                        viewModel.page = Page.SETTINGS
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        modifier = Modifier.size(24.dp),
                        tint = Color.White,
                        contentDescription = "设置"
                    )
                }
            } else if (viewModel.page == Page.SETTINGS) {
                IconButton(
                    onClick = {
                        viewModel.settingsIsUnsaved = false
                        viewModel.page = Page.HOME
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Home,
                        modifier = Modifier.size(24.dp),
                        tint = Color.White,
                        contentDescription = "主页"
                    )
                }
            }
        }
    }
}