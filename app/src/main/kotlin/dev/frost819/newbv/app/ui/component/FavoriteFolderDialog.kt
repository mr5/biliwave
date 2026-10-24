package dev.frost819.newbv.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import dev.frost819.newbv.core.focus.touchClickable

/** 收藏与管理收藏共用的收藏夹面板；勾选仅修改草稿，确认才提交，返回不执行写操作。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FavoriteFolderDialog(
    folders: List<FavoriteFolderMetadata>,
    selectedFolderIds: Set<Long>,
    loading: Boolean,
    error: String?,
    submitting: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (List<Long>) -> Unit,
) {
    var draft by remember(selectedFolderIds, folders) { mutableStateOf(selectedFolderIds) }
    val firstFocus = remember { FocusRequester() }
    val dismissFocus = remember { FocusRequester() }
    val canConfirm = !loading && error == null && !submitting && draft != selectedFolderIds
    Dialog(onDismissRequest = { if (!submitting) onDismiss() }) {
        LaunchedEffect(loading, error, folders) {
            if (!loading &&
                error == null &&
                folders.isNotEmpty()
            ) {
                firstFocus.requestFocus()
            } else {
                dismissFocus.requestFocus()
            }
        }
        val dismiss = { if (!submitting) onDismiss() }
        val confirm = { if (canConfirm) onConfirm(draft.toList()) }
        val retry = { if (!submitting) onRetry() }
        Column(
            Modifier
                .width(500.dp)
                .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.large)
                .padding(24.dp)
                .testTag("favorite_folder_dialog"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("选择收藏夹", style = MaterialTheme.typography.titleLarge)
            Text("勾选收藏夹后确认；取消全部勾选可移除收藏。", style = MaterialTheme.typography.bodyMedium)
            when {
                loading -> CircularProgressIndicator(Modifier.testTag("favorite_folders_loading"))
                error != null -> {
                    Text(error)
                    Button(
                        onClick = retry,
                        enabled = !submitting,
                        modifier = Modifier.touchClickable(onClick = retry),
                    ) { Text("重试") }
                }
                folders.isEmpty() -> Text("暂无收藏夹")
                else ->
                    FlowRow(
                        Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        folders.forEachIndexed { index, folder ->
                            val toggle = {
                                if (!submitting) {
                                    draft =
                                        if (folder.id in draft) draft - folder.id else draft + folder.id
                                }
                            }
                            FilterChip(
                                selected = folder.id in draft,
                                enabled = !submitting,
                                onClick = toggle,
                                modifier =
                                    Modifier
                                        .testTag("favorite_folder_${folder.id}")
                                        .touchClickable(onClick = toggle)
                                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                            ) { Text(folder.title) }
                        }
                    }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = dismiss,
                    enabled = !submitting,
                    modifier =
                        Modifier
                            .focusRequester(
                                dismissFocus,
                            ).testTag("favorite_cancel")
                            .touchClickable(onClick = dismiss),
                ) { Text("取消") }
                Button(
                    onClick = confirm,
                    enabled = canConfirm,
                    modifier = Modifier.testTag("favorite_confirm").touchClickable(onClick = confirm),
                ) { Text(if (submitting) "保存中…" else "确认") }
            }
        }
    }
}
