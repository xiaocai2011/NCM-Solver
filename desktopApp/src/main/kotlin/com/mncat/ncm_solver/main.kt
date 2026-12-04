package com.mncat.ncm_solver

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.withTimeoutOrNull
import ncm_solver.shared.generated.resources.Res
import ncm_solver.shared.generated.resources.app_icon
import org.jetbrains.compose.resources.painterResource
import java.awt.AWTEvent
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.event.AWTEventListener
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import java.net.URI
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.math.roundToInt

/** 窗口重新获得焦点后等待多久再刷新壁纸色（毫秒）：快速切窗只取最后一次。 */
private const val FOCUS_REFRESH_DEBOUNCE_MS = 350

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    // 必须在任何 JNA / FileKit 类加载之前设置，否则不生效
    System.setProperty("jna.nosys", "true")

    application {
        val windowState = rememberWindowState()
        Window(
            onCloseRequest = ::exitApplication,
            state = windowState,
            title = "NCM Solver",
            icon = painterResource(Res.drawable.app_icon),
            // 无系统标题栏 + 无边框边缘可拖拽缩放，应用顶栏自己充当窗口顶栏；
            // 窗口透明以便绘制圆角外壳
            decoration = WindowDecoration.Companion.Undecorated(),
            transparent = true,
            resizable = true,
        ) {
            val viewModel = remember { UiViewModel() }
            // 窗口重新获得焦点时重读壁纸：在系统里换了壁纸，切回应用即可同步。
            // 350ms 防抖：快速 Alt-Tab 只在最后一次聚焦后取色一次，避免重复解码。
            DisposableEffect(window, viewModel) {
                val focusRefreshTimer = Timer(FOCUS_REFRESH_DEBOUNCE_MS) {
                    viewModel.refreshWallpaperColor()
                }.apply { isRepeats = false }
                val listener = object : WindowAdapter() {
                    override fun windowGainedFocus(e: WindowEvent?) {
                        // 350ms 内再次获得焦点会重新计时
                        focusRefreshTimer.restart()
                    }
                }
                window.addWindowFocusListener(listener)
                onDispose {
                    focusRefreshTimer.stop()
                    window.removeWindowFocusListener(listener)
                }
            }
            val maximized = windowState.placement == WindowPlacement.Maximized
            val windowShape = if (maximized) RectangleShape
            else RoundedCornerShape(WindowChrome.WindowRadius)
            CompositionLocalProvider(
                LocalWindowChrome provides rememberWindowChrome(window, windowState, ::exitApplication)
            ) {
                // 支持从资源管理器直接把 .ncm 文件拖进窗口解码（含透明边角区域）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 浮动时留出阴影空间；最大化时贴边铺满
                        .padding(if (maximized) 0.dp else 14.dp)
                        .dragAndDropTarget(
                            shouldStartDragAndDrop = { event -> event.isNcmFileDrag() },
                            target = object : DragAndDropTarget {
                                override fun onDrop(event: DragAndDropEvent): Boolean {
                                    val files = event.droppedNcmFiles()
                                    if (files.isEmpty()) return false
                                    viewModel.decodeFiles(files)
                                    return true
                                }
                            }
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .shadow(elevation = 16.dp, shape = windowShape, clip = false)
                            .clip(windowShape)
                            .background(ncmColorScheme(viewModel.wallpaperPrimary).surface)
                    ) {
                        App(viewModel)
                    }
                }
            }
        }
    }
}

/** 还原浮动窗口用的几何快照（CMP 1.12 还原时不会自动恢复原位置和大小） */
private data class SavedBounds(val position: WindowPosition, val size: DpSize)

/** 顶栏在窗口内的物理像素区域，供 AWT 拖动监听读取（无需触发重组） */
private class BoundsHolder {
    var value: Rectangle? = null
}

/** 桌面端窗口顶栏：整条可拖动、双击最大化，右侧是最小化/最大化/关闭三枚按钮。 */
@Composable
private fun rememberWindowChrome(
    window: ComposeWindow,
    state: WindowState,
    onClose: () -> Unit
): WindowChrome {
    // AWT 的坐标是密度无关的逻辑像素，Compose 的拖拽量要除以密度换算
    val density = LocalDensity.current.density
    var savedBounds by remember { mutableStateOf<SavedBounds?>(null) }
    fun toggleMaximized() {
        if (state.placement == WindowPlacement.Maximized) {
            state.placement = WindowPlacement.Floating
            // 手动把位置和大小放回最大化前
            savedBounds?.let { saved ->
                state.size = saved.size
                state.position = saved.position
            }
        } else {
            // 初始 WindowState 是 Unspecified/PlatformDefault，直接存会被忽略；
            // 此时退回 AWT 的实际几何（物理像素换算成 dp）
            savedBounds = SavedBounds(
                position = state.position.takeIf { it.isSpecified } ?: WindowPosition(
                    (window.location.x / density).dp,
                    (window.location.y / density).dp
                ),
                size = state.size.takeIf { it.isSpecified } ?: DpSize(
                    (window.width / density).dp,
                    (window.height / density).dp
                )
            )
            state.placement = WindowPlacement.Maximized
        }
    }
    // placement 是快照状态，直接读取即可驱动按钮图标/顶栏圆角刷新
    val maximized = state.placement == WindowPlacement.Maximized

    // 拖动窗口：不走 Compose 状态（逐帧写 state.position 会和 CMP 的位置写回互相
    // 打架造成抖动），而是直接监听 AWT 鼠标事件、用屏幕坐标差值移动窗口。
    // 顶栏区域用 dragBounds 记录（窗口物理像素坐标），按下位置在区域内才启动拖动。
    val dragBounds = remember { BoundsHolder() }
    DisposableEffect(window, density) {
        var pressScreen: Point? = null
        var pressWindowLocation: Point? = null
        val listener = AWTEventListener { event ->
            if (event !is MouseEvent) return@AWTEventListener
            // 只处理本窗口的事件（事件源可能是 ComposePanel 等子组件）
            val source = event.component ?: return@AWTEventListener
            if (SwingUtilities.getWindowAncestor(source) !== window) return@AWTEventListener
            when (event.id) {
                MouseEvent.MOUSE_PRESSED -> {
                    val bar = dragBounds.value?.let { bounds ->
                        val loc = window.location
                        Rectangle(loc.x + bounds.x, loc.y + bounds.y, bounds.width, bounds.height)
                    }
                    val onBar = bar?.contains(event.locationOnScreen.x, event.locationOnScreen.y) == true
                    if (onBar && state.placement != WindowPlacement.Maximized) {
                        pressScreen = event.locationOnScreen
                        pressWindowLocation = window.location
                    } else {
                        pressScreen = null
                        pressWindowLocation = null
                    }
                }
                MouseEvent.MOUSE_DRAGGED -> {
                    val press = pressScreen ?: return@AWTEventListener
                    val start = pressWindowLocation ?: return@AWTEventListener
                    // 拖拽途中被最大化（双击）或左键已松开就停
                    val leftDown = event.modifiersEx and MouseEvent.BUTTON1_DOWN_MASK != 0
                    if (state.placement == WindowPlacement.Maximized || !leftDown) {
                        pressScreen = null
                        pressWindowLocation = null
                        return@AWTEventListener
                    }
                    window.location = Point(
                        start.x + event.locationOnScreen.x - press.x,
                        start.y + event.locationOnScreen.y - press.y
                    )
                }
                MouseEvent.MOUSE_RELEASED -> {
                    pressScreen = null
                    pressWindowLocation = null
                }
            }
        }
        Toolkit.getDefaultToolkit().addAWTEventListener(
            listener,
            AWTEvent.MOUSE_EVENT_MASK or AWTEvent.MOUSE_MOTION_EVENT_MASK
        )
        onDispose {
            Toolkit.getDefaultToolkit().removeAWTEventListener(listener)
        }
    }

    // 每次重组重建一次 chrome，把最新的 maximized 值带给顶栏（只是几个 lambda，开销可忽略）
    return WindowChrome(
        roundedWindow = true,
        maximized = maximized,
        dragArea = { content ->
            Box(
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        // boundsInWindow 是 Compose 物理像素，与 AWT 像素一致，直接记录
                        val b = coords.boundsInWindow()
                        dragBounds.value = Rectangle(
                            b.left.roundToInt(),
                            b.top.roundToInt(),
                            b.width.roundToInt(),
                            b.height.roundToInt()
                        )
                    }
                    .pointerInput(window) {
                        // 双击切换最大化。不能直接用 detectTapGestures：
                        // 它会把点击消费掉，导致顶栏里的按钮收不到点击；
                        // 这里全程只观察、不消费，按钮自己的点击事件不受影响
                        awaitEachGesture {
                            withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis.toLong()) {
                                waitForUpOrCancellation()
                            } ?: return@awaitEachGesture
                            withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis.toLong()) {
                                awaitFirstDown(requireUnconsumed = false)
                            } ?: return@awaitEachGesture
                            withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis.toLong()) {
                                waitForUpOrCancellation()
                            } ?: return@awaitEachGesture
                            toggleMaximized()
                        }
                    }
            ) {
                content()
            }
        },
        trailingButtons = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WindowControlButton(
                    icon = Icons.Default.Remove,
                    contentDescription = "最小化",
                    onClick = { state.isMinimized = true }
                )
                WindowControlButton(
                    icon = if (maximized) Icons.Default.FilterNone else Icons.Default.CropSquare,
                    contentDescription = if (maximized) "还原" else "最大化",
                    onClick = { toggleMaximized() }
                )
                WindowControlButton(
                    icon = Icons.Default.Close,
                    contentDescription = "关闭",
                    // 关闭按钮悬停变红，符合 Windows 自绘标题栏的习惯
                    hoverColor = Color(0xFFE81123),
                    onClick = onClose
                )
            }
        }
    )
}

@Composable
private fun WindowControlButton(
    icon: ImageVector,
    contentDescription: String,
    // null = 用主题的 onPrimary 半透明做悬停底色；关闭按钮传红色
    hoverColor: Color? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val defaultHover = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.12f)
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(46.dp)
            .hoverable(interactionSource)
            .background(if (hovered) hoverColor ?: defaultHover else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(17.dp)
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun DragAndDropEvent.isNcmFileDrag(): Boolean {
    return runCatching { dragData() }.getOrNull() is DragData.FilesList
}

@OptIn(ExperimentalComposeUiApi::class)
private fun DragAndDropEvent.droppedNcmFiles(): List<PlatformFile> {
    val dragData = runCatching { dragData() }.getOrNull() ?: return emptyList()
    if (dragData !is DragData.FilesList) return emptyList()

    // readFiles() 返回 file:// URI 形式的路径
    val droppedFiles = runCatching { dragData.readFiles() }.getOrDefault(emptyList())
    return droppedFiles
        .mapNotNull { uri -> runCatching { File(URI(uri)) }.getOrNull() }
        .filter { it.extension.equals("ncm", ignoreCase = true) }
        .map { PlatformFile(it.absolutePath) }
}
