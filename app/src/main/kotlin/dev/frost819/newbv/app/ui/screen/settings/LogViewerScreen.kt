package dev.frost819.newbv.app.ui.screen.settings

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.viewmodel.settings.LogViewerViewModel
import dev.frost819.newbv.core.focus.touchClickable
import io.github.g0dkar.qrcode.QRCode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@Composable
fun LogViewerScreen(
    onBack: () -> Unit,
    viewModel: LogViewerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val qrImage = remember(uiState.shareUrl) { uiState.shareUrl?.let(::generateQrCode) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    BackHandler {
        viewModel.stopSharing()
        onBack()
    }

    LifecycleResumeEffect(viewModel) {
        onPauseOrDispose { viewModel.stopSharing() }
    }

    Scaffold(
        topBar = {
            Box(
                modifier =
                    Modifier.padding(
                        start = 48.dp,
                        top = 24.dp,
                        bottom = 8.dp,
                        end = 48.dp,
                    ),
            ) {
                Text(
                    text = "日志管理",
                    fontSize = 24.sp,
                )
            }
        },
    ) { innerPadding ->
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
        ) {
            Box(
                modifier = Modifier.weight(1f),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 36.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        ListItem(
                            modifier =
                                Modifier
                                    .focusRequester(focusRequester)
                                    .touchClickable(onClick = { viewModel.refreshLogs(createManual = true) }),
                            selected = false,
                            onClick = { viewModel.refreshLogs(createManual = true) },
                            headlineContent = {
                                Text(text = "生成设备信息摘要")
                            },
                        )
                    }

                    items(items = uiState.logFiles, key = { it.name }) { file ->
                        val sharing = uiState.sharedFile == file
                        val toggle = { viewModel.toggleSharing(file) }
                        ListItem(
                            modifier = Modifier.touchClickable(onClick = toggle),
                            selected = sharing,
                            onClick = toggle,
                            headlineContent = {
                                Text(text = file.name)
                            },
                            supportingContent = {
                                Text(text = if (sharing) "停止分享" else "按确定分享此摘要")
                            },
                        )
                    }

                    if (uiState.logFiles.isEmpty()) {
                        item {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(200.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = "无日志")
                            }
                        }
                    }
                }
            }

            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        modifier = Modifier.padding(16.dp),
                        text =
                            when {
                                qrImage != null -> "同一局域网扫码下载此摘要\n两分钟后或离开本页时停止分享"
                                uiState.shareUrl != null -> "二维码生成失败，请停止分享后重试"
                                uiState.sharedFile != null -> "正在开启分享……"
                                uiState.shareFailed -> "无法分享，请检查网络后重试"
                                uiState.createFailed -> "生成摘要失败，请检查存储空间"
                                else -> "选择一份摘要，按确定开启两分钟分享\n链接持有者均可下载，请仅在可信局域网使用"
                            },
                        fontSize = 20.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (qrImage != null) {
                        Image(
                            modifier =
                                Modifier
                                    .size(240.dp)
                                    .clip(MaterialTheme.shapes.large)
                                    .background(Color.White)
                                    .padding(20.dp),
                            bitmap = qrImage,
                            contentDescription = "扫码下载当前分享的摘要",
                        )
                    }
                }
            }
        }
    }
}

/**
 * 生成二维码图片。
 *
 * @param content 二维码内容 URL。
 * @return 生成的 [ImageBitmap]，失败返回 null。
 */
private fun generateQrCode(content: String): ImageBitmap? =
    runCatching {
        val output = ByteArrayOutputStream()
        QRCode(content).render().writeImage(output)
        val input = ByteArrayInputStream(output.toByteArray())
        BitmapFactory.decodeStream(input).asImageBitmap()
    }.getOrNull()
