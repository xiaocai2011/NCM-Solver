import flet as ft
import asyncio
import os
from core import dump, embed_cover

def main(page: ft.Page):
    page.title = "NCM Solver"
    page.theme_mode = ft.ThemeMode.LIGHT
    page.padding = 0
    page.spacing = 0
    page.fonts = {
        "custom": "./src/assets/font.ttf"
    }
    page.theme = ft.Theme(font_family='custom')

    main_color = ft.Colors.DEEP_PURPLE_300
    second_color = ft.Colors.DEEP_PURPLE_200

    if page.platform.is_desktop():
        page.window.height = 720
        page.window.width = 360
        page.window.aspect_ratio = 0.5

    # ── 状态 ──────────────────────────────────────────────
    songs: list[dict] = []          # 已解码的歌曲列表
    selected_indices: set[int] = set()

    # ── 控件引用 ──────────────────────────────────────────
    file_picker = ft.FilePicker()
    page.services.append(file_picker)

    # 歌曲列表 ListView
    song_list = ft.ListView(expand=True, spacing=8, padding=ft.Padding(12, 8, 12, 80))

    # 空状态占位
    empty_view = ft.Container(
        expand=True,
        alignment=ft.Alignment.CENTER,
        content=ft.Column(
            [
                ft.Icon(ft.Icons.MUSIC_OFF, size=64, color=ft.Colors.GREY_400),
                ft.Text("暂无歌曲", size=18, color=ft.Colors.GREY_500, weight=ft.FontWeight.W_500),
                ft.Text("点击右下角按钮选择 .ncm 文件", size=13, color=ft.Colors.GREY_400),
            ],
            horizontal_alignment=ft.CrossAxisAlignment.CENTER,
            alignment=ft.MainAxisAlignment.CENTER,
            spacing=8,
        ),
    )

    progressing_notice = ft.Container(
        expand=True,
        visible=False,
        content=ft.Text("正在解码歌曲，请稍候...", size=16, color=ft.Colors.GREY_500, weight=ft.FontWeight.W_500),
        padding=ft.Padding(16, 12, 16, 12),
        alignment=ft.Alignment.CENTER,
    )

    # 进度条（解码时显示）
    progress_bar = ft.ProgressBar(width=None, color=second_color)
    progress_container = ft.Container(
        content=progress_bar,
        visible=False,
    )

    # 顶部标题栏
    app_bar = ft.Container(
        bgcolor=main_color,
        padding=ft.Padding(16, 12, 16, 12),
        content=ft.Row(
            [
                ft.Icon(ft.Icons.MUSIC_NOTE, size=28, color=ft.Colors.WHITE),
                ft.Text("NCM Solver", size=22, weight=ft.FontWeight.BOLD, color=ft.Colors.WHITE, expand=True),
                ft.Container(
                    content=ft.Text("0 首", size=13, color=ft.Colors.WHITE_70, weight=ft.FontWeight.W_500),
                    data="count_label",
                ),
            ],
            alignment=ft.MainAxisAlignment.START,
            vertical_alignment=ft.CrossAxisAlignment.CENTER,
        ),
    )

    # 底部操作栏（选中歌曲后显示）
    bottom_bar = ft.Container(
        visible=False,
        bgcolor=ft.Colors.WHITE,
        border=ft.Border(top=ft.BorderSide(1, ft.Colors.GREY_300)),
        padding=ft.Padding(12, 8, 12, 8),
        content=ft.Row(
            [
                ft.Text("已选 0 首", size=14, color=ft.Colors.GREY_700, expand=True, data="select_label"),
                ft.TextButton("全选", on_click=lambda e: select_all()),
                ft.FilledButton(
                    content=ft.Row([ft.Icon(ft.Icons.SAVE_ALT, size=18), ft.Text("保存")], spacing=4),
                    on_click=lambda e: asyncio.create_task(save_selected()),
                ),
            ],
            vertical_alignment=ft.CrossAxisAlignment.CENTER,
        ),
    )

    # ── 工具函数 ──────────────────────────────────────────
    def get_count_label():
        for c in app_bar.content.controls:
            if getattr(c, "data", None) == "count_label":
                return c.content
        return None

    def get_select_label():
        for c in bottom_bar.content.controls:
            if getattr(c, "data", None) == "select_label":
                return c
        return None

    def refresh_list():
        """刷新歌曲列表 UI"""
        song_list.controls.clear()
        if not songs:
            empty_view.visible = True
            bottom_bar.visible = False
        else:
            empty_view.visible = False
            for idx, song in enumerate(songs):
                song_list.controls.append(build_song_card(idx, song))
        count_label = get_count_label()
        if count_label:
            count_label.value = f"{len(songs)} 首"
        update_select_label()
        if selected_indices != set():
            page.floating_action_button.visible = False
        else:
            page.floating_action_button.visible = True
        page.update()

    def update_select_label():
        label = get_select_label()
        if label:
            label.value = f"已选 {len(selected_indices)} 首"
        bottom_bar.visible = len(selected_indices) > 0
        page.update()

    def toggle_select(idx: int):
        if idx in selected_indices:
            selected_indices.discard(idx)
        else:
            selected_indices.add(idx)
        refresh_list()

    def select_all():
        if len(selected_indices) == len(songs):
            selected_indices.clear()
        else:
            selected_indices.update(range(len(songs)))
        refresh_list()

    def format_size(size_bytes: int) -> str:
        if size_bytes < 1024:
            return f"{size_bytes} B"
        elif size_bytes < 1024 * 1024:
            return f"{size_bytes / 1024:.1f} KB"
        else:
            return f"{size_bytes / (1024 * 1024):.1f} MB"

    def get_artist(song: dict) -> str:
        """从 metadata 中提取艺术家名称"""
        meta = song.get("metadata", {})
        artists = meta.get("artist", [])
        if isinstance(artists, list) and artists:
            return " / ".join(a[0] if isinstance(a, list) else str(a) for a in artists)
        return "未知艺术家"

    def get_song_title(song: dict) -> str:
        meta = song.get("metadata", {})
        return meta.get("musicName", song.get("filename", "未知歌曲"))

    def build_song_card(idx: int, song: dict) -> ft.Container:
        """构建单个歌曲卡片"""
        is_selected = idx in selected_indices
        title = get_song_title(song)
        artist = get_artist(song)
        audio_fmt = song.get("audio_format", "").upper()
        size_str = format_size(len(song.get("audio_data", b"")))
        has_cover = song.get("cover_data") is not None

        # 封面或占位
        if has_cover:
            cover = ft.Image(
                src=song["cover_data"],
                width=56,
                height=56,
                border_radius=ft.BorderRadius.all(8),
                fit=ft.BoxFit.COVER,
            )
        else:
            cover = ft.Container(
                width=56,
                height=56,
                border_radius=ft.BorderRadius.all(8),
                bgcolor=ft.Colors.GREY_200,
                alignment=ft.Alignment.CENTER,
                content=ft.Icon(ft.Icons.MUSIC_NOTE, size=28, color=ft.Colors.GREY_500),
            )

        # 选中标记
        check_icon = ft.Icon(
            ft.Icons.CHECK_CIRCLE if is_selected else ft.Icons.RADIO_BUTTON_UNCHECKED,
            size=24,
            color=main_color if is_selected else ft.Colors.GREY_400,
        )

        card = ft.Container(
            padding=ft.Padding(12, 10, 12, 10),
            margin=ft.Margin(0, 0, 0, 0),
            border_radius=ft.BorderRadius.all(12),
            bgcolor=ft.Colors.DEEP_PURPLE_50 if is_selected else ft.Colors.WHITE,
            border=ft.Border.all(1, ft.Colors.DEEP_PURPLE_300 if is_selected else ft.Colors.GREY_200),
            shadow=ft.BoxShadow(
                spread_radius=0,
                blur_radius=4,
                color=ft.Colors.GREY_200,
                offset=ft.Offset(0, 2),
            ),
            on_click=lambda e, i=idx: toggle_select(i),
            content=ft.Row(
                [
                    check_icon,
                    cover,
                    ft.Column(
                        [
                            ft.Text(title, size=15, weight=ft.FontWeight.W_600, max_lines=1, overflow=ft.TextOverflow.ELLIPSIS),
                            ft.Text(artist, size=12, color=ft.Colors.GREY_600, max_lines=1, overflow=ft.TextOverflow.ELLIPSIS),
                            ft.Row(
                                [
                                    ft.Container(
                                        content=ft.Text(audio_fmt, size=10, color=main_color, weight=ft.FontWeight.BOLD),
                                        bgcolor=ft.Colors.DEEP_PURPLE_50,
                                        padding=ft.Padding(4, 2, 4, 2),
                                        border_radius=ft.BorderRadius.all(4),
                                    ),
                                    ft.Text(size_str, size=11, color=ft.Colors.GREY_500),
                                ],
                                spacing=6,
                            ),
                        ],
                        spacing=4,
                        expand=True,
                    ),
                    ft.IconButton(
                        icon=ft.Icons.SAVE_ALT,
                        icon_size=22,
                        icon_color=main_color,
                        tooltip="保存",
                        on_click=lambda e, i=idx: asyncio.create_task(save_single(i)),
                    ),
                ],
                vertical_alignment=ft.CrossAxisAlignment.CENTER,
                spacing=10,
            ),
        )
        return card

    # ── 文件选择 ──────────────────────────────────────────
    async def pick_ncm_files(e):
        try:
            files = await file_picker.pick_files(
                allow_multiple=True,
                file_type=ft.FilePickerFileType.CUSTOM,
                allowed_extensions=["ncm"],
                dialog_title="选择 NCM 文件",
            )
            if not files:
                return

            # 显示进度条并让 UI 先渲染
            progress_bar.value = 0
            empty_view.visible = False
            progress_container.visible = True
            progressing_notice.visible = True
            page.update()
            await asyncio.sleep(0.1)

            total = len(files)
            success_count = 0
            for i, f in enumerate(files):
                try:
                    # 用线程池执行 CPU 密集型操作，避免阻塞事件循环
                    result = await asyncio.to_thread(dump, f.path)
                    songs.append(result)
                    success_count += 1
                except Exception as ex:
                    snackbar = ft.SnackBar(
                        content=ft.Text(f"解码失败: {f.name} - {str(ex)[:60]}"),
                        bgcolor=ft.Colors.RED_700,
                    )
                    page.overlay.append(snackbar)
                    snackbar.open = True

                # 更新进度条
                progress_bar.value = (i + 1) / total
                page.update()

            selected_indices.clear()
            refresh_list()

            progress_bar.value = 0
            progress_container.visible = False
            progressing_notice.visible = False
            if success_count >= 0:
                snackbar = ft.SnackBar(
                    content=ft.Text(f"成功解码 {success_count} 个文件"),
                    bgcolor=ft.Colors.GREEN_700,
                )
                page.overlay.append(snackbar)
                snackbar.open = True
            page.update()

        except Exception as ex:
            progress_bar.value = 0
            progress_container.visible = False
            snackbar = ft.SnackBar(
                content=ft.Text(f"选择文件出错: {str(ex)[:80]}"),
                bgcolor=ft.Colors.RED_700,
            )
            page.overlay.append(snackbar)
            snackbar.open = True
            page.update()

    # ── 保存功能 ──────────────────────────────────────────
    async def save_single(idx: int):
        song = songs[idx]
        title = get_song_title(song)
        ext = song.get("audio_format", "flac")
        try:
            if page.platform or page.web in [ft.PagePlatform.ANDROID, ft.PagePlatform.IOS]:
                await file_picker.save_file(
                    file_name=f"{title}.{ext}",
                    file_type=ft.FilePickerFileType.CUSTOM,
                    allowed_extensions=[ext],
                    src_bytes=embed_cover(
                        song['audio_data'],
                        song.get("cover_data"),
                        ext,
                        song.get("cover_format"),
                    )
                )
            else:
                path = await file_picker.save_file(
                    file_name=f"{title}.{ext}",
                    file_type=ft.FilePickerFileType.CUSTOM,
                    allowed_extensions=[ext],
                )
                if path:
                    # 先将封面嵌入音频数据
                    audio_data = embed_cover(
                        song["audio_data"],
                        song.get("cover_data"),
                        ext,
                        song.get("cover_format"),
                    )
                    with open(path, "wb") as f:
                        f.write(audio_data)
                snackbar = ft.SnackBar(
                    content=ft.Text(f"已保存: {title}"),
                    bgcolor=ft.Colors.GREEN_700,
                )
                page.overlay.append(snackbar)
                snackbar.open = True
                page.update()
        except Exception as ex:
            snackbar = ft.SnackBar(
                content=ft.Text(f"保存失败: {str(ex)[:80]}"),
                bgcolor=ft.Colors.RED_700,
            )
            page.overlay.append(snackbar)
            snackbar.open = True
            page.update()

    async def save_selected():
        if not selected_indices:
            return
        try:
            dir_path = await file_picker.get_directory_path(dialog_title="选择保存目录")
            if not dir_path:
                return

            saved = 0
            for idx in selected_indices:
                song = songs[idx]
                title = get_song_title(song)
                ext = song.get("audio_format", "flac")
                safe_title = "".join(c for c in title if c not in '\\/:*?"<>|')
                audio_path = os.path.join(dir_path, f"{safe_title}.{ext}")
                # 先将封面嵌入音频数据
                audio_data = embed_cover(
                    song["audio_data"],
                    song.get("cover_data"),
                    ext,
                    song.get("cover_format"),
                )
                with open(audio_path, "wb") as f:
                    f.write(audio_data)
                saved += 1

            snackbar = ft.SnackBar(
                content=ft.Text(f"已保存 {saved} 首歌曲"),
                bgcolor=ft.Colors.GREEN_700,
            )
            page.overlay.append(snackbar)
            snackbar.open = True
            selected_indices.clear()
            refresh_list()
        except Exception as ex:
            snackbar = ft.SnackBar(
                content=ft.Text(f"批量保存失败: {str(ex)[:80]}" if page.platform or page.web in [ft.PagePlatform.ANDROID, ft.PagePlatform.IOS] else "移动端暂不支持批量保存"),
                bgcolor=ft.Colors.RED_700,
            )
            page.overlay.append(snackbar)
            snackbar.open = True
            page.update()

    # ── 页面组装 ──────────────────────────────────────────
    page.add(
        ft.SafeArea(
            expand=True,
            content=ft.Column(
                [
                    app_bar,
                    progress_container,
                    ft.Stack(
                        [
                            empty_view,
                            progressing_notice,
                            song_list,
                        ],
                        expand=True,
                    ),
                    bottom_bar,
                ],
                spacing=0,
                expand=True,
            ),
        )
    )

    # 浮动操作按钮：选择文件
    page.floating_action_button = ft.FloatingActionButton(
        icon=ft.Icons.ADD,
        bgcolor=main_color,
        foreground_color=ft.Colors.WHITE,
        on_click=lambda e: asyncio.create_task(pick_ncm_files(e)),
    )
    page.floating_action_button_location = ft.FloatingActionButtonLocation.END_FLOAT


ft.run(main)
