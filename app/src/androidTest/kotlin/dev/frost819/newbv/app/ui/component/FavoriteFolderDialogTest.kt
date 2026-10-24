package dev.frost819.newbv.app.ui.component

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 收藏夹面板的真实确认/取消链路，所有回调均为本地假数据。 */
@RunWith(AndroidJUnit4::class)
class FavoriteFolderDialogTest {
    @get:Rule val composeRule = createComposeRule()
    private val folders =
        listOf(1L to "默认收藏夹", 2L to "学习", 3L to "音乐").map { (id, title) ->
            FavoriteFolderMetadata(id, id, 1L, title, null, false, 0)
        }
    private var confirmed: List<Long>? = null
    private var dismissed = 0

    private fun show(
        selected: Set<Long> = emptySet(),
        loading: Boolean = false,
        error: String? = null,
    ) {
        composeRule.setContent {
            MaterialTheme {
                FavoriteFolderDialog(folders, selected, loading, error, false, {}, { dismissed++ }, {
                    confirmed =
                        it
                })
            }
        }
    }

    @Test fun selectionIsDraftUntilExplicitConfirmationAndSupportsMultipleFolders() {
        show()
        composeRule.onNodeWithTag("favorite_confirm").assertIsNotEnabled()
        composeRule.onNodeWithTag("favorite_folder_2").performClick().assertIsSelected()
        composeRule.onNodeWithTag("favorite_folder_3").performClick().assertIsSelected()
        composeRule.onNodeWithTag("favorite_folder_1").assertIsNotSelected()
        assertThat(confirmed).isNull()
        composeRule.onNodeWithTag("favorite_confirm").performClick()
        assertThat(confirmed).containsExactly(2L, 3L)
    }

    @Test fun cancelDiscardsDraftWithoutSubmitting() {
        show(setOf(2L))
        composeRule.onNodeWithTag("favorite_folder_2").assertIsSelected().performClick()
        composeRule.onNodeWithTag("favorite_folder_3").performClick()
        composeRule.onNodeWithTag("favorite_cancel").performClick()
        assertThat(dismissed).isEqualTo(1)
        assertThat(confirmed).isNull()
    }

    @Test fun removingEveryExistingSelectionRequiresConfirmation() {
        show(setOf(2L, 3L))
        composeRule.onNodeWithTag("favorite_folder_2").performClick()
        composeRule.onNodeWithTag("favorite_folder_3").performClick()
        assertThat(confirmed).isNull()
        composeRule.onNodeWithTag("favorite_confirm").performClick()
        assertThat(confirmed).isEmpty()
    }

    @Test fun loadingOrFailedReadCannotSubmitOldSelections() {
        show(setOf(2L), loading = true)
        composeRule.onNodeWithTag("favorite_folders_loading").assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_confirm").assertIsNotEnabled()
        assertThat(confirmed).isNull()
    }

    @Test fun failedReadOffersRetryAndPreventsSubmission() {
        show(setOf(2L), error = "加载失败")
        composeRule.onNodeWithText("重试").assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_confirm").assertIsNotEnabled()
    }

    @Test fun failedSaveKeepsDraftAndPermitsRetryWithoutReselecting() {
        val submitting = mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme {
                FavoriteFolderDialog(folders, emptySet(), false, null, submitting.value, {}, {}, {
                    confirmed =
                        it
                })
            }
        }
        composeRule.onNodeWithTag("favorite_folder_2").performClick()
        composeRule.onNodeWithTag("favorite_confirm").performClick()
        composeRule.runOnIdle { submitting.value = true }
        composeRule.onNodeWithTag("favorite_confirm").assertIsNotEnabled()
        composeRule.runOnIdle { submitting.value = false }
        composeRule.onNodeWithTag("favorite_folder_2").assertIsSelected()
        composeRule.onNodeWithTag("favorite_confirm").performClick()
        assertThat(confirmed).containsExactly(2L)
    }

    @Test fun alreadyCoinedIsClearlyAnAdditionalIrreversiblePaymentAndCanBeCancelled() {
        var coins = 0
        composeRule.setContent { MaterialTheme { CoinConfirmationDialog(true, { coins++ }, { dismissed++ }) } }
        composeRule.onNodeWithText("追加投币").assertIsDisplayed()
        assertThat(coins).isEqualTo(0)
        composeRule.onNodeWithTag("coin_cancel").performClick()
        assertThat(coins).isEqualTo(0)
        assertThat(dismissed).isEqualTo(1)
    }
}
