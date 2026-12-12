package dev.frost819.newbv.app.ui.screen.settings.content

import android.app.ActivityManager
import android.content.Context
import android.graphics.Point
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import java.text.DecimalFormat
import kotlin.math.pow

/**
 * 设备信息页。
 *
 * 显示设备型号、系统版本、屏幕分辨率、SOC、内存、存储等信息，
 * 底部按钮跳转编解码信息页。
 *
 * @param onOpenMediaCodec 点击"编解码信息"按钮的回调。
 */
@Composable
fun InfoSetting(
    modifier: Modifier = Modifier,
    onOpenMediaCodec: () -> Unit = {},
    screenFocusSaver: FocusSaver? = null,
) {
    val context = LocalContext.current

    val memoryInfo =
        remember {
            runCatching {
                val memoryInfo = ActivityManager.MemoryInfo()
                (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
                    .getMemoryInfo(memoryInfo)
                val df = DecimalFormat("###.##")
                Pair(
                    "${df.format(memoryInfo.availMem / 1024.0.pow(3))} GB",
                    "${df.format(memoryInfo.totalMem / 1024.0.pow(3))} GB",
                )
            }.getOrDefault(Pair("Unknown", "Unknown"))
        }

    val storageInfo =
        remember {
            runCatching {
                val statFs = StatFs(Environment.getExternalStorageDirectory().absolutePath)
                val df = DecimalFormat("###.##")
                Pair(
                    "${df.format(statFs.availableBytes / 1024.0.pow(3))} GB",
                    "${df.format(statFs.totalBytes / 1024.0.pow(3))} GB",
                )
            }.getOrDefault(Pair("Unknown", "Unknown"))
        }

    val screenInfo =
        remember {
            runCatching {
                val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

                @Suppress("DEPRECATION")
                val display =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        context.display ?: windowManager?.defaultDisplay
                    } else {
                        windowManager?.defaultDisplay
                    }
                checkNotNull(display)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val mode = display.mode
                    Triple(mode.physicalWidth, mode.physicalHeight, mode.refreshRate)
                } else {
                    val size = Point()
                    @Suppress("DEPRECATION")
                    display.getRealSize(size)
                    Triple(size.x, size.y, display.refreshRate)
                }
            }.getOrNull()
        }

    SettingsColumn(modifier) {
        SettingSectionTitle("设备信息")
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "厂商：${Build.MANUFACTURER}")
            Text(text = "型号：${Build.MODEL} (${Build.PRODUCT})")
            Text(text = "系统：Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            val screenDescription =
                screenInfo?.let { "${it.first}x${it.second} @ ${String.format("%.1f", it.third)}fps" } ?: "无法读取"
            Text(text = "屏幕：$screenDescription")
            if (Build.VERSION.SDK_INT >= 31) {
                Text(text = "SOC：${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}")
            }
            Text(text = "内存：可用 ${memoryInfo.first} / 总共 ${memoryInfo.second}")
            Text(text = "存储：可用 ${storageInfo.first} / 总共 ${storageInfo.second}")
        }
        val buttonModifier = screenFocusSaver?.let { Modifier.focusSaverItem(it, "content_media_codec") } ?: Modifier
        SettingListItem(
            modifier = buttonModifier,
            title = "编解码信息",
            supportText = "查看设备支持的视频与音频解码器",
            onClick = onOpenMediaCodec,
        )
    }
}
