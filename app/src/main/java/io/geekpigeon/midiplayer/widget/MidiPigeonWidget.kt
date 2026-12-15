// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.DrawableCompat
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.geekpigeon.midiplayer.MainActivity
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.model.SongDisplayName
import kotlinx.coroutines.flow.first

/** 未在播放时的占位曲名（plan §9：曲名回退）。 */
private const val IDLE_TITLE = "未在播放"

/**
 * 曲名回退规则：[PlaybackState.currentSongUri] 末段；content URI 经 [Uri.decode]
 * 还原（`%2F` → `/`）再取末段，`primary:xxx` 形式取冒号后段；空白回退 [IDLE_TITLE]。
 */
internal fun displayTitle(
    uri: String?,
    songTitle: String? = null,
    showFilename: Boolean = true,
): String {
    if (uri.isNullOrBlank()) return IDLE_TITLE
    return SongDisplayName.resolve(uri = uri, songTitle = songTitle, showFilename = showFilename)
        .ifBlank { IDLE_TITLE }
}

/** 小部件 UI 快照：provideGlance 从 [PlaybackController.state] 取样后传入组合。 */
private data class WidgetView(
    val title: String,
    val isPlaying: Boolean,
    val prevIcon: ImageProvider,
    val toggleIcon: ImageProvider,
    val nextIcon: ImageProvider,
    val contentColor: ColorProvider,
)

/**
 * MIDIPigeon 桌面小部件（plan §9 / T6.2）：曲名 + 播放/暂停/上一首/下一首。
 * 每次 [provideGlance] 从 PlaybackController 状态流取快照渲染；状态驱动的
 * 刷新由 [MidiPigeonWidgetReceiver] 启动的 [WidgetStateObserver] 负责——
 * 只在存在实例时触发 update（见观察器），本类不自行订阅流。
 *
 * 图标用 framework `android.R.drawable.ic_media_*` 矢量图染成主题色后转位图：
 * 小部件包内不新增 drawable 资源（资源文件非本任务范围），位图在 update 时
 * 即时生成（4 张 36dp 小图，开销可忽略）。
 */
class MidiPigeonWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = widgetController(context).state.first()
        val showFilename = DisplayPrefs.isShowFilename(context)
        val songTitle = if (!showFilename && !snapshot.currentSongUri.isNullOrBlank()) {
            runCatching {
                LibraryRepository.create(context).observeSong(snapshot.currentSongUri!!).first()?.title
            }.getOrNull()
        } else {
            null
        }
        val isNightMode = isNight(context)
        val tint = if (isNightMode) NightContent else DayContent
        val accentTint = if (isNightMode) NightAccent else DayAccent
        val view = WidgetView(
            title = displayTitle(
                uri = snapshot.currentSongUri,
                songTitle = songTitle,
                showFilename = showFilename,
            ),
            isPlaying = snapshot.status == PlaybackStatus.PLAYING,
            prevIcon = context.tintedIcon(android.R.drawable.ic_media_previous, tint),
            toggleIcon = context.tintedIcon(
                if (snapshot.status == PlaybackStatus.PLAYING) {
                    android.R.drawable.ic_media_pause
                } else {
                    android.R.drawable.ic_media_play
                },
                accentTint,
            ),
            nextIcon = context.tintedIcon(android.R.drawable.ic_media_next, tint),
            contentColor = ColorProvider(tint),
        )
        provideContent { WidgetContent(context, view) }
    }

    @Composable
    private fun WidgetContent(context: Context, view: WidgetView) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(
                    // day/night 双参工厂在 androidx.glance.color（unit 包只有单色工厂）
                    androidx.glance.color.ColorProvider(DayBackground, NightBackground),
                )
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = view.title,
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(
                        actionStartActivity(
                            Intent(context.applicationContext, MainActivity::class.java),
                        ),
                    ),
                style = TextStyle(
                    color = view.contentColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
            ControlButton(view.prevIcon, WidgetStrings.PREVIOUS, WidgetActions.previous())
            Spacer(modifier = GlanceModifier.width(4.dp))
            ControlButton(
                view.toggleIcon,
                if (view.isPlaying) WidgetStrings.PAUSE else WidgetStrings.PLAY,
                WidgetActions.toggle(),
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            ControlButton(view.nextIcon, WidgetStrings.NEXT, WidgetActions.next())
        }
    }

    @Composable
    private fun androidx.glance.layout.RowScope.ControlButton(
        icon: ImageProvider,
        label: String,
        action: androidx.glance.action.Action,
    ) {
        Image(
            provider = icon,
            contentDescription = label,
            modifier = GlanceModifier
                .size(36.dp)
                .clickable(action),
        )
    }

    private fun isNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** framework 媒体图标 → 主题色位图（[ImageProvider] 接受 bitmap）。 */
    private fun Context.tintedIcon(resId: Int, tint: Color): ImageProvider {
        val source: Drawable = androidx.core.content.ContextCompat.getDrawable(this, resId)
            ?: return ImageProvider(resId)
        val drawable = DrawableCompat.wrap(source)
        drawable.mutate()
        DrawableCompat.setTint(drawable, tint.toArgb())
        val sizePx = (36 * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return ImageProvider(bitmap)
    }

    private companion object {
        val DayBackground = Color(0xFFF2F1FA)
        val NightBackground = Color(0xFF191B24)
        val DayContent = Color(0xFF191B24)
        val NightContent = Color(0xFFE5E5F0)
        val DayAccent = Color(0xFF3653A5)
        val NightAccent = Color(0xFFB2C5FF)
    }
}
