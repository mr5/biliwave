package dev.frost819.newbv.app.ui.screen.search

import android.view.View
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.design.BiliButton
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 验证固定遥控器键盘与系统输入法共存，保持编辑与提交语义。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SearchInputColumnTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun reportedImeVisibility_neverHidesRemoteKeyboardOrStealsFocus() {
        val imeVisible = mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = imeVisible.value,
                        keyword = "",
                        onKeywordChange = { 0L },
                        onSearch = {},
                    )
                }
            }
        }
        composeRule.onNodeWithText("A").assertIsDisplayed()

        composeRule.runOnIdle { imeVisible.value = true }
        composeRule.onNodeWithText("A").assertIsDisplayed()
        composeRule.onNodeWithTag("keyboard_space").assertIsDisplayed()
        composeRule.onNodeWithTag("search_input").assertIsDisplayed()

        composeRule.runOnIdle { imeVisible.value = false }
        composeRule.onNodeWithText("A").assertIsDisplayed()
    }

    @Test
    fun permanentImeInsetDismissesEditorOnce_thenAllowsRootBack() {
        var dispatcher: OnBackPressedDispatcher? = null
        var rootBacks = 0
        composeRule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            BackHandler { rootBacks++ }
            MaterialTheme {
                SearchInputColumn(
                    focusRequester = remember { FocusRequester() },
                    searchButtonModifier = Modifier,
                    imeVisible = true,
                    keyword = "中文",
                    onKeywordChange = { 0L },
                    onSearch = {},
                )
            }
        }
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.onNodeWithTag("search_input").assertIsFocused()
        composeRule.runOnIdle { checkNotNull(dispatcher).onBackPressed() }
        composeRule.runOnIdle { assertThat(rootBacks).isEqualTo(0) }
        composeRule.onNodeWithTag("search_input").assertIsNotFocused()
        composeRule.onNodeWithTag("keyboard_search").assertIsFocused()
        // The firmware keeps reporting true after hide(); the second Back must escape.
        composeRule.runOnIdle { checkNotNull(dispatcher).onBackPressed() }
        composeRule.runOnIdle { assertThat(rootBacks).isEqualTo(1) }
        composeRule.onNodeWithTag("search_keyboard").assertIsDisplayed()
    }

    @Test
    fun topAndBottomActionsHaveStableOrder_andEntryFocusUsesTopSearch() {
        val entryFocus = FocusRequester()
        composeRule.setContent {
            MaterialTheme {
                SearchInputColumn(
                    focusRequester = entryFocus,
                    searchButtonModifier = Modifier,
                    imeVisible = true,
                    keyword = "中文",
                    onKeywordChange = { 0L },
                    onSearch = {},
                )
            }
        }
        val clear = composeRule.onNodeWithTag("keyboard_clear").fetchSemanticsNode().boundsInRoot
        val delete = composeRule.onNodeWithTag("keyboard_delete").fetchSemanticsNode().boundsInRoot
        val space = composeRule.onNodeWithTag("keyboard_space").fetchSemanticsNode().boundsInRoot
        val search = composeRule.onNodeWithTag("keyboard_search").fetchSemanticsNode().boundsInRoot
        val letter = composeRule.onNodeWithTag("keyboard_key_A").fetchSemanticsNode().boundsInRoot
        assertThat(clear.left).isLessThan(delete.left)
        assertThat(delete.left).isLessThan(space.left)
        assertThat(space.left).isLessThan(search.left)
        assertThat(search.bottom).isAtMost(letter.top)
        val lastLetter = composeRule.onNodeWithTag("keyboard_key_0").fetchSemanticsNode().boundsInRoot
        val bottomClear = composeRule.onNodeWithTag("keyboard_bottom_clear").fetchSemanticsNode().boundsInRoot
        val bottomDelete = composeRule.onNodeWithTag("keyboard_bottom_delete").fetchSemanticsNode().boundsInRoot
        val bottomSpace = composeRule.onNodeWithTag("keyboard_bottom_space").fetchSemanticsNode().boundsInRoot
        val bottomSearch = composeRule.onNodeWithTag("keyboard_bottom_search").fetchSemanticsNode().boundsInRoot
        assertThat(lastLetter.bottom).isAtMost(bottomSearch.top)
        assertThat(bottomClear.left).isLessThan(bottomDelete.left)
        assertThat(bottomDelete.left).isLessThan(bottomSpace.left)
        assertThat(bottomSpace.left).isLessThan(bottomSearch.left)
        composeRule.runOnIdle { entryFocus.requestFocus() }
        composeRule.onNodeWithTag("keyboard_search").assertIsFocused()
    }

    @Test
    fun remoteActionsEditTheSelection_thenClearAndSearchRemainStable() {
        val submissions = mutableListOf<String>()
        var revision = 0L
        composeRule.setContent {
            MaterialTheme {
                SearchInputColumn(
                    focusRequester = remember { FocusRequester() },
                    searchButtonModifier = Modifier,
                    imeVisible = true,
                    keyword = "中文电视",
                    onKeywordChange = { ++revision },
                    onSearch = { submissions += it },
                    initialEditingValue = TextFieldValue("中文电视", selection = TextRange(1, 3)),
                )
            }
        }
        composeRule.onNodeWithTag("keyboard_space").performClick()
        composeRule.onNodeWithTag("search_input").assertTextEquals("中 视")
        composeRule.onNodeWithTag("keyboard_key_A").performClick()
        composeRule.onNodeWithTag("search_input").assertTextEquals("中 A视")
        composeRule.onNodeWithTag("keyboard_bottom_delete").performClick()
        composeRule.onNodeWithTag("search_input").assertTextEquals("中 视")
        composeRule.onNodeWithTag("keyboard_bottom_clear").performClick()
        composeRule.onNodeWithTag("keyboard_search").performClick()
        composeRule.runOnIdle { assertThat(submissions).isEmpty() }
        composeRule.onNodeWithTag("keyboard_key_B").performClick()
        composeRule.onNodeWithTag("keyboard_search").performClick()
        composeRule.runOnIdle { assertThat(submissions).containsExactly("B") }
    }

    @Test
    fun imeSearch_submitsTrimmedKeywordOnce() {
        val submissions = mutableListOf<String>()
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = false,
                        keyword = " 电视 ",
                        onKeywordChange = { 0L },
                        onSearch = { submissions += it },
                    )
                }
            }
        }
        composeRule.onNodeWithTag("search_input").performImeAction()

        composeRule.runOnIdle { assertThat(submissions).containsExactly("电视") }
    }

    @Test
    fun hardwareEnter_submitsSingleLineQuery() {
        val submissions = mutableListOf<String>()
        val deliveredKeys = mutableListOf<KeyEventType>()
        var keyboardController: SoftwareKeyboardController? = null
        var inputView: View? = null
        composeRule.setContent {
            val controller = LocalSoftwareKeyboardController.current
            val view = LocalView.current
            SideEffect {
                keyboardController = controller
                inputView = view
            }
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        inputModifier =
                            Modifier.onPreviewKeyEvent {
                                if (it.key == Key.Enter) deliveredKeys += it.type
                                false
                            },
                        searchButtonModifier = Modifier,
                        imeVisible = false,
                        keyword = "Android TV",
                        onKeywordChange = { 0L },
                        onSearch = { submissions += it },
                    )
                }
            }
        }
        composeRule
            .onNodeWithTag("search_input")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        // This scenario models a hardware keyboard, not the TV IME's separate window.
        composeRule.runOnIdle { keyboardController?.hide() }
        composeRule.waitUntil(timeoutMillis = 5_000) { inputView?.hasWindowFocus() == true }
        // A TV IME may mark the existing last word as composing when focus starts.
        // Replace it after dismissal to model committed hardware-keyboard input.
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("Android TV"))
        }
        composeRule
            .onNodeWithTag("search_input")
            .assertIsFocused()
            .performKeyInput {
                keyDown(Key.Enter)
            }
        composeRule.runOnIdle {
            assertThat(deliveredKeys).contains(KeyEventType.KeyDown)
            assertThat(submissions).isEmpty()
        }
        composeRule
            .onNodeWithTag("search_input")
            .performKeyInput {
                keyUp(Key.Enter)
            }

        composeRule.runOnIdle { assertThat(submissions).containsExactly("Android TV") }
    }

    @Test
    fun centerReleaseSubmitsOnce_withoutActivatingNewlyFocusedUserButton() {
        val submissions = mutableListOf<String>()
        val userButtonKeys = mutableListOf<KeyEventType>()
        val userButtonFocus = FocusRequester()
        var userButtonClicks = 0
        val keyboard =
            object : SoftwareKeyboardController {
                override fun show() = Unit

                override fun hide() = Unit
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                MaterialTheme {
                    Column {
                        BiliButton(
                            modifier =
                                Modifier
                                    .testTag("user_management")
                                    .focusRequester(userButtonFocus)
                                    .onPreviewKeyEvent {
                                        if (it.key == Key.DirectionCenter) userButtonKeys += it.type
                                        false
                                    },
                            onClick = { userButtonClicks++ },
                        ) { Text("用户管理") }
                        SearchInputColumn(
                            focusRequester = remember { FocusRequester() },
                            searchButtonModifier = Modifier,
                            imeVisible = false,
                            keyword = "电视搜索",
                            onKeywordChange = { 0L },
                            onSearch = {
                                submissions += it
                                userButtonFocus.requestFocus()
                            },
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.onNodeWithTag("search_input").performKeyInput { keyDown(Key.DirectionCenter) }
        composeRule.onNodeWithTag("search_input").assertIsFocused()
        composeRule.runOnIdle {
            assertThat(submissions).isEmpty()
            assertThat(userButtonClicks).isEqualTo(0)
        }
        composeRule.onNodeWithTag("search_input").performKeyInput { keyUp(Key.DirectionCenter) }
        composeRule.onNodeWithTag("user_management").assertIsFocused()
        composeRule.runOnIdle {
            assertThat(submissions).containsExactly("电视搜索")
            assertThat(userButtonClicks).isEqualTo(0)
            assertThat(userButtonKeys).isEmpty()
        }
    }

    @Test
    fun delayedPrefixEchoDoesNotDropCharactersFromRapidInput() {
        val echoedKeyword = mutableStateOf("")
        val echoedRevision = mutableStateOf(0L)
        var issuedRevision = 0L
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = false,
                        keyword = echoedKeyword.value,
                        keywordRevision = echoedRevision.value,
                        onKeywordChange = { ++issuedRevision },
                        onSearch = {},
                    )
                }
            }
        }
        // Deliver consecutive full editing values before the ViewModel has echoed any of them.
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.SetText) { setText ->
            setText(AnnotatedString("BV1qW4y"))
            setText(AnnotatedString("BV1qW4y1"))
            setText(AnnotatedString("BV1qW4y1a7fU"))
        }
        composeRule.runOnIdle {
            echoedKeyword.value = "BV1qW4y"
            echoedRevision.value = 1
        }
        composeRule.onNodeWithTag("search_input").assertTextEquals("BV1qW4y1a7fU")

        composeRule.runOnIdle {
            echoedKeyword.value = "BV1qW4y1a7fU"
            echoedRevision.value = issuedRevision
        }
        composeRule.onNodeWithTag("search_input").assertTextEquals("BV1qW4y1a7fU")
    }

    @Test
    fun newerExternalClearWinsOverPendingLocalInput() {
        val echoedKeyword = mutableStateOf("")
        val echoedRevision = mutableStateOf(0L)
        var issuedRevision = 0L
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = false,
                        keyword = echoedKeyword.value,
                        keywordRevision = echoedRevision.value,
                        onKeywordChange = { ++issuedRevision },
                        onSearch = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("中文搜索"))
        }
        composeRule.onNodeWithTag("search_input").assertTextEquals("中文搜索")
        composeRule.runOnIdle {
            // The keyword is still the original empty string; the revision signals a real clear.
            echoedRevision.value = ++issuedRevision
        }
        composeRule
            .onNodeWithTag("search_input")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange.Zero))
    }

    @Test
    fun returningFromSubmittedSearchRestoresTheCompleteQuery() {
        val keyword = mutableStateOf("")
        val revision = mutableStateOf(0L)
        val showingInput = mutableStateOf(true)
        val submissions = mutableListOf<String>()
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    if (showingInput.value) {
                        SearchInputColumn(
                            focusRequester = remember { FocusRequester() },
                            searchButtonModifier = Modifier,
                            imeVisible = false,
                            keyword = keyword.value,
                            keywordRevision = revision.value,
                            onKeywordChange = {
                                keyword.value = it
                                revision.value += 1
                                revision.value
                            },
                            onSearch = {
                                submissions += it
                                showingInput.value = false
                            },
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("BV1qW4y1a7fU"))
        }
        composeRule.onNodeWithTag("search_input").performImeAction()
        composeRule.onNodeWithTag("search_input").assertDoesNotExist()
        composeRule.runOnIdle {
            assertThat(submissions).containsExactly("BV1qW4y1a7fU")
            showingInput.value = true
        }
        composeRule.onNodeWithTag("search_input").assertTextEquals("BV1qW4y1a7fU")
    }

    @Test
    fun imeSearchFinishesCompositionAndSubmitsTheCompleteQueryOnce() {
        val query = "中文电视搜索"
        val submissions = mutableListOf<String>()
        var revision = 0L
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = true,
                        keyword = query,
                        onKeywordChange = { ++revision },
                        onSearch = { submissions += it },
                        initialEditingValue =
                            TextFieldValue(
                                text = query,
                                selection = TextRange(query.length),
                                composition = TextRange(0, query.length),
                            ),
                    )
                }
            }
        }
        // A Search action is an explicit submission, even if the TV IME still owns its underlined word.
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.OnImeAction) { action ->
            action()
            action()
        }

        composeRule.runOnIdle { assertThat(submissions).containsExactly(query) }
    }

    @Test
    fun ordinaryEnterDuringCandidateEditingDoesNotTriggerSearch() {
        val submissions = mutableListOf<String>()
        var keyboardController: SoftwareKeyboardController? = null
        var inputView: View? = null
        composeRule.setContent {
            val controller = LocalSoftwareKeyboardController.current
            val view = LocalView.current
            SideEffect {
                keyboardController = controller
                inputView = view
            }
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = true,
                        keyword = "zhong",
                        onKeywordChange = { 0L },
                        onSearch = { submissions += it },
                        initialEditingValue =
                            TextFieldValue(
                                text = "zhong",
                                selection = TextRange(5),
                                composition = TextRange(0, 5),
                            ),
                    )
                }
            }
        }
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        // Deliver to the app window while retaining the candidate-editing UI state.
        composeRule.runOnIdle { keyboardController?.hide() }
        composeRule.waitUntil(timeoutMillis = 5_000) { inputView?.hasWindowFocus() == true }
        composeRule.onNodeWithTag("search_input").performKeyInput {
            keyDown(Key.Enter)
            keyUp(Key.Enter)
        }

        composeRule.onNodeWithTag("search_input").assertTextEquals("zhong")
        composeRule.runOnIdle { assertThat(submissions).isEmpty() }
    }

    @Test
    fun dpad_center_submits_from_editor_with_phone_action_present() {
        var shows = 0
        var searches = 0
        val controller =
            object : SoftwareKeyboardController {
                override fun show() {
                    shows++
                }

                override fun hide() = Unit
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides controller) {
                MaterialTheme {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = false,
                        keyword = "原有文字",
                        onKeywordChange = { 0L },
                        onSearch = { searches++ },
                        onPhoneInput = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("keyboard_search").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.onNodeWithTag("keyboard_search").performKeyInput {
            keyDown(Key.DirectionUp)
            keyUp(Key.DirectionUp)
        }
        composeRule.onNodeWithTag("search_input").assertIsFocused()
        var before = 0
        composeRule.runOnIdle { before = shows }
        composeRule.onNodeWithTag("search_input").performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.runOnIdle {
            assertThat(shows).isEqualTo(before)
            assertThat(searches).isEqualTo(1)
        }
        composeRule.onNodeWithTag("search_input").assertTextEquals("原有文字")
    }

    @Test
    fun functionIconsExposeAccessibleLabels_whileCharacterKeysKeepText() {
        composeRule.setContent {
            MaterialTheme {
                SearchInputColumn(
                    focusRequester = remember { FocusRequester() },
                    searchButtonModifier = Modifier,
                    imeVisible = false,
                    keyword = "",
                    onKeywordChange = { 0L },
                    onSearch = {},
                    onPhoneInput = {},
                )
            }
        }
        val labels =
            mapOf(
                "clear" to "清空",
                "delete" to "删除",
                "space" to "空格",
                "system" to "键盘",
                "phone" to "手机",
                "search" to "搜索",
            )
        for (prefix in listOf("keyboard", "keyboard_bottom")) {
            labels.forEach { (action, label) ->
                composeRule
                    .onNodeWithTag("${prefix}_$action")
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(label)))
                    .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            }
        }
        composeRule.onNodeWithTag("keyboard_key_A").assertTextEquals("A")
        composeRule.onNodeWithTag("keyboard_key_0").assertTextEquals("0")
    }

    @Test
    fun systemActionsInBothRowsFocusEditorAndShowIme_withoutSubmittingOrEditing() {
        var shows = 0
        var searches = 0
        var edits = 0
        val keyboard =
            object : SoftwareKeyboardController {
                override fun show() {
                    shows++
                }

                override fun hide() = Unit
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                MaterialTheme {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = false,
                        keyword = "中文 原有内容",
                        onKeywordChange = {
                            edits++
                            1L
                        },
                        onSearch = { searches++ },
                        onPhoneInput = {},
                    )
                }
            }
        }
        for (prefix in listOf("keyboard", "keyboard_bottom")) {
            val space = composeRule.onNodeWithTag("${prefix}_space").fetchSemanticsNode().boundsInRoot
            val system = composeRule.onNodeWithTag("${prefix}_system").fetchSemanticsNode().boundsInRoot
            val phone = composeRule.onNodeWithTag("${prefix}_phone").fetchSemanticsNode().boundsInRoot
            val search = composeRule.onNodeWithTag("${prefix}_search").fetchSemanticsNode().boundsInRoot
            assertThat(space.right).isAtMost(system.left)
            assertThat(system.right).isAtMost(phone.left)
            assertThat(phone.right).isAtMost(search.left)
            var before = 0
            composeRule.runOnIdle { before = shows }
            composeRule
                .onNodeWithTag("${prefix}_system")
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            composeRule.onNodeWithTag("${prefix}_system").performKeyInput {
                keyDown(Key.DirectionCenter)
                keyUp(Key.DirectionCenter)
            }
            composeRule.onNodeWithTag("search_input").assertIsFocused().assertTextEquals("中文 原有内容")
            composeRule.runOnIdle {
                assertThat(shows).isGreaterThan(before)
                assertThat(searches).isEqualTo(0)
                assertThat(edits).isEqualTo(0)
            }
        }
        composeRule.onNodeWithTag("keyboard_key_A").assertIsDisplayed()
    }

    @Test
    fun ordinaryEditorFocusKeepsImeHidden_andSystemActionOpensAndReopensIt() {
        var shows = 0
        var hides = 0
        var searches = 0
        val keyboard =
            object : SoftwareKeyboardController {
                override fun show() {
                    shows++
                }

                override fun hide() {
                    hides++
                }
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                MaterialTheme {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = false,
                        keyword = "保留输入",
                        onKeywordChange = { 0L },
                        onSearch = { searches++ },
                    )
                }
            }
        }
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        var initialShows = 0
        composeRule.runOnIdle { assertThat(shows).isEqualTo(0) }
        // A semantics/touch action opens the IME without first moving editor focus.
        composeRule.onNodeWithTag("keyboard_system").performClick()
        composeRule.onNodeWithTag("search_input").assertIsFocused()
        composeRule.runOnIdle {
            assertThat(shows).isGreaterThan(0)
            initialShows = shows
            keyboard.hide()
        }
        // A repeated explicit action also reopens an IME hidden while the editor retained focus.
        composeRule.onNodeWithTag("keyboard_system").performClick()
        composeRule.onNodeWithTag("search_input").assertIsFocused().assertTextEquals("保留输入")
        composeRule.runOnIdle {
            assertThat(shows).isGreaterThan(initialShows)
            assertThat(hides).isEqualTo(1)
            assertThat(searches).isEqualTo(0)
        }
    }

    @Test
    fun verticalArrowsLeaveEditor_andDownTargetsTopSearch() {
        val focusChanges = mutableListOf<Boolean>()
        var hides = 0
        val keyboard =
            object : SoftwareKeyboardController {
                override fun show() = Unit

                override fun hide() {
                    hides++
                }
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                MaterialTheme {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = true,
                        keyword = "中文搜索",
                        onKeywordChange = { 0L },
                        onSearch = {},
                        onInputFocusChanged = { focusChanges += it },
                    )
                }
            }
        }
        for (key in listOf(Key.DirectionUp, Key.DirectionDown)) {
            composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            composeRule.onNodeWithTag("search_input").performKeyInput {
                keyDown(key)
                keyUp(key)
            }
            composeRule.onNodeWithTag("search_input").assertIsNotFocused().assertTextEquals("中文搜索")
            composeRule.onNodeWithTag("keyboard_search").assertIsFocused()
            composeRule.runOnIdle { assertThat(focusChanges.last()).isFalse() }
        }
        composeRule.runOnIdle { assertThat(hides).isEqualTo(2) }
    }

    @Test
    fun editorUpPrefersNavigationAboveTheInputColumn() {
        composeRule.setContent {
            MaterialTheme {
                Column {
                    Text("导航", Modifier.testTag("navigation_above").focusable())
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        searchButtonModifier = Modifier,
                        imeVisible = false,
                        keyword = "搜索",
                        onKeywordChange = { 0L },
                        onSearch = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("search_input").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.onNodeWithTag("search_input").performKeyInput {
            keyDown(Key.DirectionUp)
            keyUp(Key.DirectionUp)
        }
        composeRule.onNodeWithTag("navigation_above").assertIsFocused()
    }

    @Test
    fun remoteCancelOnlyMovesFocusWhenSignalChanges_andKeepsQuery() {
        val cancelSignal = mutableStateOf(5L)
        val inputFocus = FocusRequester()
        var hides = 0
        val keyboard =
            object : SoftwareKeyboardController {
                override fun show() = Unit

                override fun hide() {
                    hides++
                }
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                MaterialTheme {
                    SearchInputColumn(
                        focusRequester = remember { FocusRequester() },
                        inputModifier = Modifier.focusRequester(inputFocus),
                        searchButtonModifier = Modifier,
                        imeVisible = true,
                        keyword = "保留手机输入",
                        onKeywordChange = { 0L },
                        onSearch = {},
                        cancelInputSignal = cancelSignal.value,
                    )
                }
            }
        }
        composeRule.runOnIdle {
            assertThat(hides).isEqualTo(0)
            inputFocus.requestFocus()
        }
        composeRule.onNodeWithTag("search_input").assertIsFocused()
        composeRule.runOnIdle { cancelSignal.value++ }
        composeRule.onNodeWithTag("search_input").assertIsNotFocused().assertTextEquals("保留手机输入")
        composeRule.onNodeWithTag("keyboard_search").assertIsFocused()
        composeRule.runOnIdle { assertThat(hides).isEqualTo(1) }
    }
}
