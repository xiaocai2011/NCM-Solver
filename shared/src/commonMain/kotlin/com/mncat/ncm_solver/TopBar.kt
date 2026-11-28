package com.mncat.ncm_solver

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun TopBar(
    viewModel: UiViewModel
) {
    // 桌面端提供（拖动窗口 + 最小化/最大化/关闭按钮 + 圆角窗口），Android 为 None 空实现
    val chrome = LocalWindowChrome.current

    Surface(
        // 桌面端圆角窗口：上侧两角随窗口裁圆；Android 保持旧的底部圆角样式；
        // 最大化时贴边铺满，全部直角
        shape = when {
            chrome.maximized -> RoundedCornerShape(0.dp)
            chrome.roundedWindow -> RoundedCornerShape(
                topStart = WindowChrome.WindowRadius,
                topEnd = WindowChrome.WindowRadius,
            )
            else -> RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
        },
        color = MaterialTheme.colorScheme.primary,
        shadowElevation = 4.dp,
    ) {
        chrome.dragArea {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .statusBarsPadding(), // 避开手机顶部状态栏（桌面端为 0 不生效）
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 音符图标放在半透明圆泡里，比裸图标更精致
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    // 标题 "NCM Solver"（手写体来自全局 Typography，随主题自动应用）
                    Text(
                        text = "NCM Solver",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.weight(1f)
                    )

                    // 右侧全选/取消全选 + 总数量标签（例如："3 首"）
                    if (viewModel.songs.isNotEmpty()) {
                        val allSelected = viewModel.songs.all { it.isSelected }
                        IconButton(
                            onClick = { viewModel.selectAll(!allSelected) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = if (allSelected) "取消全选" else "全选",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "${viewModel.songs.size} 首",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    } else if (viewModel.page == Page.HOME) {
                        IconButton(
                            onClick = {
                                viewModel.page = Page.SETTINGS
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                contentDescription = "设置"
                            )
                        }
                    } else if (viewModel.page == Page.SETTINGS) {
                        IconButton(
                            onClick = {
                                viewModel.page = Page.HOME
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Home,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                contentDescription = "主页"
                            )
                        }
                    }
                }

                // 桌面端：最小化/最大化/关闭；Android：空
                chrome.trailingButtons()
            }
        }
    }
}
