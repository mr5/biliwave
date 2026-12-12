package dev.frost819.newbv.app.ui.screen.search

import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.remote.AppRemoteController
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.LocalTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.RegisterTabRefresh
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.design.BiliIconButton
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.search.SearchKeyword
import dev.frost819.newbv.app.ui.component.search.SoftKeyboard
import dev.frost819.newbv.app.viewmodel.search.SearchInputViewModel
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.launch

/**
 * 搜索输入页内容。
 *
 * 三列水平布局：搜索框+软键盘 | 热词/建议 | 搜索历史。
 * 注册热词刷新并支持菜单键，刷新不更改关键词、输入法编辑态或搜索历史。
 * 所有可聚焦元素接入 [FocusSaver]，从搜索结果页返回后恢复焦点。
 *
 * @param focusRequester 内容区入口焦点请求器（由 MainScreen 传入）。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 * @param onSearch 点击搜索回调。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchInputContent(
    modifier: Modifier = Modifier,
    viewModel: SearchInputViewModel,
    phoneInputController: AppRemoteController?,
    focusRequester: FocusRequester,
    focusSaver: FocusSaver,
    onSearch: (String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val phoneState =
        phoneInputController?.uiState?.collectAsStateWithLifecycle()?.value
            ?: dev.frost819.newbv.app.remote
                .PhoneInputUiState()
    val phoneButtonFocus = remember { FocusRequester() }
    var showPhoneInput by remember { mutableStateOf(false) }
    var showPhonePairings by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    var cancelInputSignal by remember { mutableLongStateOf(0) }
    DisposableEffect(viewModel, phoneInputController) {
        phoneInputController?.attachInput(
            onText = { viewModel.updateKeyword(it) },
            onCancel = { cancelInputSignal += 1 },
        )
        onDispose { phoneInputController?.detachInput() }
    }
    LaunchedEffect(phoneInputController, uiState.keyword, inputFocused) {
        phoneInputController?.updateInputState(uiState.keyword, inputFocused)
    }
    if (showPhoneInput) {
        PhoneInputDialog(
            state = phoneState,
            onRefresh = { phoneInputController?.refreshPairing() },
            onDismiss = { showPhoneInput = false },
            onManagePairings = {
                showPhoneInput = false
                showPhonePairings = true
            },
        )
    }
    if (showPhonePairings) {
        PhonePairingsDialog(
            state = phoneState,
            onRemove = { phoneInputController?.removePairing(it) },
            onDismiss = {
                showPhonePairings = false
                showPhoneInput = true
            },
        )
    }
    val imeVisible = WindowInsets.isImeVisible
    val ownerUid by Prefs.uidFlow.collectAsStateWithLifecycle()
    val refreshRegistry = LocalTabRefreshRegistry.current
    val refreshScope = rememberCoroutineScope()
    val hotwordListState = rememberLazyListState()
    val suggestListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    var showHotword by remember { mutableStateOf(Prefs.showHotword) }
    RegisterRootBackToTop(
        owner = LeftNaviItem.Search,
        contentKey = ownerUid,
        canScrollBack = {
            val inputList = if (uiState.keyword.isEmpty()) hotwordListState else suggestListState
            val inputListVisible = uiState.keyword.isNotEmpty() || showHotword
            (inputListVisible && inputList.canScrollBackward) || historyListState.canScrollBackward
        },
        scrollToTop = {
            if (uiState.keyword.isEmpty()) {
                if (showHotword) hotwordListState.scrollToItem(0)
            } else {
                suggestListState.scrollToItem(0)
            }
            historyListState.scrollToItem(0)
        },
    )
    RegisterTabRefresh(owner = LeftNaviItem.Search, contentKey = ownerUid) {
        viewModel.refreshForUser()
    }

    Row(
        modifier =
            modifier
                .fillMaxSize()
                .onKeyEvent { event ->
                    if (event.key == Key.Menu && event.type == KeyEventType.KeyUp) {
                        if (refreshRegistry != null) {
                            refreshRegistry.request(LeftNaviItem.Search, contentKey = ownerUid)
                        } else {
                            refreshScope.launch { viewModel.refreshForUser() }
                        }
                        true
                    } else {
                        false
                    }
                }.padding(start = 24.dp, top = 24.dp, end = 24.dp)
                .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 列 1：搜索框 + 软键盘
        SearchInputColumn(
            focusRequester = focusRequester,
            inputModifier = Modifier.focusSaverItem(focusSaver, "search_input"),
            searchButtonModifier = Modifier.focusSaverItem(focusSaver, "search_button"),
            imeVisible = imeVisible,
            keyword = uiState.keyword,
            keywordRevision = uiState.keywordRevision,
            onKeywordChange = {
                phoneInputController?.updateInputState(it, inputFocused)
                viewModel.updateKeyword(it)
            },
            onInputFocusChanged = {
                inputFocused = it
                phoneInputController?.updateInputState(viewModel.uiState.value.keyword, it)
            },
            cancelInputSignal = cancelInputSignal,
            onSearch = onSearch,
            phoneButtonModifier = Modifier.focusRequester(phoneButtonFocus).focusSaverItem(focusSaver, "phone_input"),
            onPhoneInput =
                if (phoneInputController == null) {
                    null
                } else {
                    {
                        phoneInputController.refreshPairing()
                        showPhoneInput = true
                    }
                },
        )

        // 列 2：热词或建议
        if (uiState.keyword.isEmpty()) {
            SearchHotwordsColumn(
                hotwords = uiState.hotwords,
                listState = hotwordListState,
                showHotword = showHotword,
                onToggleHotword = {
                    showHotword = !showHotword
                    Prefs.showHotword = showHotword
                },
                onSearch = onSearch,
                focusSaver = focusSaver,
            )
        } else {
            SearchSuggestsColumn(
                suggests = uiState.suggests,
                listState = suggestListState,
                onSearch = onSearch,
                focusSaver = focusSaver,
            )
        }

        // 列 3：搜索历史
        SearchHistoryColumn(
            histories = uiState.histories,
            listState = historyListState,
            onSearch = onSearch,
            onDelete = { viewModel.deleteHistory(it) },
            onDeleteAll = { viewModel.clearAllHistories() },
            focusSaver = focusSaver,
        )
    }
}

/**
 * Android 搜索编辑区，保留输入法的候选词、选区和 composing 状态。
 *
 * 遥控器键盘始终显示，避免电视设备误报 IME inset 导致键盘消失。
 * [imeVisible] 仅辅助系统输入法返回和候选确认，不控制遥控器键盘的可见性。
 * [onKeywordChange] 同步返回编辑修订号，避免滞后回显覆盖更晚的输入。
 * [initialEditingValue] 可恢复尚未提交的输入法编辑状态。
 * [onInputFocusChanged] 同步编辑器焦点，供手机输入会话判断编辑状态。
 * [cancelInputSignal] 变化时关闭输入法并将焦点移到顶部搜索键；初始值不触发取消。
 */
@Composable
internal fun SearchInputColumn(
    focusRequester: FocusRequester,
    inputModifier: Modifier = Modifier,
    searchButtonModifier: Modifier,
    imeVisible: Boolean,
    keyword: String,
    keywordRevision: Long = 0,
    onKeywordChange: (String) -> Long,
    onSearch: (String) -> Unit,
    initialEditingValue: TextFieldValue? = null,
    phoneButtonModifier: Modifier = Modifier,
    onPhoneInput: (() -> Unit)? = null,
    onInputFocusChanged: (Boolean) -> Unit = {},
    cancelInputSignal: Long = 0,
) {
    var fieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(initialEditingValue ?: TextFieldValue(keyword, TextRange(keyword.length)))
    }
    var latestLocalRevision by remember { mutableLongStateOf(-1) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputView = LocalView.current
    val editorFocusRequester = remember { FocusRequester() }
    var systemKeyboardRequest by remember { mutableLongStateOf(0) }
    var handledSystemKeyboardRequest by remember { mutableLongStateOf(0) }
    val focusManager = LocalFocusManager.current
    val submissionPolicy = remember { SearchSubmissionPolicy() }
    var imeWasVisible by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    var imeDismissRequested by remember { mutableStateOf(false) }
    var handledCancelInputSignal by remember { mutableLongStateOf(cancelInputSignal) }

    LaunchedEffect(inputFocused, systemKeyboardRequest, inputView) {
        val explicitRequest = systemKeyboardRequest != handledSystemKeyboardRequest
        if (inputFocused && explicitRequest) {
            handledSystemKeyboardRequest = systemKeyboardRequest
            // Keep ordinary editor focus available for phone input and direct TV search.
            // The keyboard action waits until the editor's text input session is installed.
            withFrameNanos { }
            if (inputFocused && !imeDismissRequested) {
                keyboardController?.show()
                // Compose queues show/restartInput asynchronously. Sony Android 10 can
                // reject a same-frame explicit show before that input connection exists.
                withFrameNanos { }
                if (inputFocused && !imeDismissRequested && inputView.hasWindowFocus()) {
                    ContextCompat
                        .getSystemService(inputView.context, InputMethodManager::class.java)
                        ?.showSoftInput(inputView, 0)
                }
            }
        }
    }

    LaunchedEffect(cancelInputSignal) {
        if (cancelInputSignal != handledCancelInputSignal) {
            handledCancelInputSignal = cancelInputSignal
            imeDismissRequested = true
            keyboardController?.hide()
            focusRequester.requestFocus()
        }
    }

    // InputConnection can deliver more edits between a state emission and this effect.
    // Only an acknowledgement of the latest edit, or a newer external edit, is authoritative.
    LaunchedEffect(keyword, keywordRevision) {
        fieldValue = reconcileSearchKeyword(fieldValue, latestLocalRevision, keyword, keywordRevision)
    }

    LaunchedEffect(imeVisible) {
        if (imeWasVisible && !imeVisible && inputFocused) {
            withFrameNanos { }
            focusRequester.requestFocus()
        }
        if (!imeVisible) imeDismissRequested = false
        imeWasVisible = imeVisible
    }

    // Some TV firmwares report IME visible permanently. Only consume one dismissal
    // while the editor owns focus, then allow the root back navigation to run.
    BackHandler(enabled = imeVisible && inputFocused && !imeDismissRequested) {
        imeDismissRequested = true
        keyboardController?.hide()
        // TV focus search can immediately choose this first editor again after clearFocus().
        // Move to a mounted remote key instead, so the next Back reaches the root handler.
        focusRequester.requestFocus()
    }

    fun submitSearch(finishComposition: Boolean = false) {
        if (finishComposition) fieldValue = fieldValue.copy(composition = null)
        val submittedKeyword =
            submissionPolicy.submit(
                keyword = fieldValue.text,
                isComposing = fieldValue.composition != null,
                timestampMillis = SystemClock.elapsedRealtime(),
            )
        if (submittedKeyword != null) {
            latestLocalRevision = onKeywordChange(submittedKeyword)
            keyboardController?.hide()
            focusManager.clearFocus()
            onSearch(submittedKeyword)
        }
    }

    androidx.compose.foundation.layout.Box(
        modifier =
            Modifier
                .width(280.dp)
                .fillMaxHeight()
                .focusGroup(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                modifier =
                    inputModifier
                        .focusRequester(editorFocusRequester)
                        .width(258.dp)
                        .testTag("search_input")
                        .onFocusChanged {
                            if (it.isFocused && !inputFocused) imeDismissRequested = false
                            inputFocused = it.isFocused
                            onInputFocusChanged(it.isFocused)
                        }.onPreviewKeyEvent { event ->
                            val submits =
                                event.key == Key.Enter ||
                                    event.key == Key.NumPadEnter ||
                                    event.key == Key.Search ||
                                    event.key == Key.DirectionCenter
                            when {
                                inputFocused &&
                                    (event.key == Key.DirectionUp || event.key == Key.DirectionDown) -> {
                                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                                        imeDismissRequested = true
                                        keyboardController?.hide()
                                        // TextField consumes vertical arrows even when its single line cannot
                                        // move the caret; route them before its editor handlers run.
                                        if (event.key == Key.DirectionDown ||
                                            !focusManager.moveFocus(FocusDirection.Up)
                                        ) {
                                            focusRequester.requestFocus()
                                        }
                                    }
                                    true
                                }
                                !submits -> false
                                // IMEs handle candidates before keys reach the view. Consume any remaining
                                // Enter here so TextField cannot translate candidate confirmation into Search.
                                event.key != Key.Search &&
                                    event.key != Key.DirectionCenter &&
                                    fieldValue.composition != null -> true
                                // Submission may navigate and focus a different control. Keep focus
                                // here until release so that control cannot receive this key's KeyUp.
                                event.type == KeyEventType.KeyDown -> true
                                event.type == KeyEventType.KeyUp -> {
                                    submitSearch(
                                        finishComposition =
                                            event.key == Key.Search || event.key == Key.DirectionCenter,
                                    )
                                    true
                                }
                                else -> false
                            }
                        },
                value = fieldValue,
                onValueChange = {
                    val textChanged = it.text != fieldValue.text
                    fieldValue = it
                    if (textChanged) latestLocalRevision = onKeywordChange(it.text)
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch(finishComposition = true) }),
                shape = MaterialTheme.shapes.large,
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.border,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        cursorColor = MaterialTheme.colorScheme.primary,
                    ),
                placeholder = { Text("搜索视频、UP 主") },
            )
            Text(
                text = "键盘图标打开系统输入法 · 确认搜索 · 上下键离开",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(258.dp),
            )
            SoftKeyboard(
                firstButtonFocusRequester = focusRequester,
                searchButtonModifier = searchButtonModifier,
                phoneButtonModifier = phoneButtonModifier,
                onSystemInput = {
                    imeDismissRequested = false
                    systemKeyboardRequest += 1
                    editorFocusRequester.requestFocus()
                },
                onPhoneInput =
                    onPhoneInput?.let { open ->
                        {
                            keyboardController?.hide()
                            open()
                        }
                    },
                onClick = {
                    fieldValue = insertSearchText(fieldValue, it)
                    latestLocalRevision = onKeywordChange(fieldValue.text)
                },
                onClear = {
                    fieldValue = TextFieldValue("")
                    latestLocalRevision = onKeywordChange("")
                },
                onDelete = {
                    fieldValue = deleteSearchText(fieldValue)
                    latestLocalRevision = onKeywordChange(fieldValue.text)
                },
                onSearch = { submitSearch(finishComposition = true) },
            )
        }
    }
}

@Composable
private fun SearchHotwordsColumn(
    hotwords: List<dev.frost819.newbv.biliapi.entity.search.Hotword>,
    listState: LazyListState,
    showHotword: Boolean,
    onToggleHotword: () -> Unit,
    onSearch: (String) -> Unit,
    focusSaver: FocusSaver,
) {
    Column(
        modifier =
            Modifier
                .width(250.dp)
                .fillMaxHeight()
                .focusGroup(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                text = "热搜",
                style = MaterialTheme.typography.titleLarge,
            )
            BiliIconButton(
                onClick = onToggleHotword,
            ) {
                if (showHotword) {
                    Icon(
                        imageVector = TvIcons.ChevronUp,
                        contentDescription = "收起热搜",
                    )
                } else {
                    Icon(
                        imageVector = TvIcons.ChevronDown,
                        contentDescription = "展开热搜",
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = showHotword,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                itemsIndexed(hotwords) { _, hotword ->
                    SearchKeyword(
                        modifier = Modifier.focusSaverItem(focusSaver, "search_hotword_${hotword.keyword}"),
                        keyword = hotword.showName,
                        onClick = { onSearch(hotword.showName) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSuggestsColumn(
    suggests: List<String>,
    listState: LazyListState,
    onSearch: (String) -> Unit,
    focusSaver: FocusSaver,
) {
    Column(
        modifier =
            Modifier
                .width(250.dp)
                .fillMaxHeight()
                .focusGroup(),
    ) {
        Text(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            text = "搜索建议",
            style = MaterialTheme.typography.titleLarge,
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            itemsIndexed(suggests) { _, suggest ->
                SearchKeyword(
                    modifier = Modifier.focusSaverItem(focusSaver, "search_suggest_$suggest"),
                    keyword = suggest,
                    onClick = { onSearch(suggest) },
                )
            }
        }
    }
}

@Composable
private fun SearchHistoryColumn(
    histories: List<dev.frost819.newbv.data.db.entity.SearchHistoryEntity>,
    listState: LazyListState,
    onSearch: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteAll: () -> Unit,
    focusSaver: FocusSaver,
) {
    var deleteMode by remember { mutableStateOf(false) }

    Column(
        modifier =
            Modifier
                .width(250.dp)
                .fillMaxHeight()
                .focusGroup(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                text = "搜索历史",
                style = MaterialTheme.typography.titleLarge,
            )
            Row {
                if (deleteMode && histories.isNotEmpty()) {
                    BiliIconButton(
                        onClick = onDeleteAll,
                    ) {
                        Icon(
                            imageVector = TvIcons.Clear,
                            contentDescription = "清空全部",
                        )
                    }
                }
                BiliIconButton(
                    onClick = { deleteMode = !deleteMode },
                ) {
                    if (deleteMode) {
                        Icon(
                            imageVector = TvIcons.Close,
                            contentDescription = "退出删除模式",
                        )
                    } else {
                        Icon(
                            imageVector = TvIcons.Trash,
                            contentDescription = "进入删除模式",
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            itemsIndexed(histories) { _, history ->
                SearchKeyword(
                    modifier = Modifier.focusSaverItem(focusSaver, "search_history_${history.id ?: history.keyword}"),
                    keyword = history.keyword,
                    onClick = {
                        if (deleteMode) {
                            onDelete(history.keyword)
                        } else {
                            onSearch(history.keyword)
                        }
                    },
                    trailingIcon =
                        if (deleteMode) {
                            {
                                Icon(
                                    imageVector = TvIcons.Trash,
                                    contentDescription = null,
                                )
                            }
                        } else {
                            null
                        },
                )
            }
        }
    }
}
