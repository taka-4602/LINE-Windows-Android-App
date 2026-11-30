package com.taka4602.line_wnt.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.taka4602.line_wnt.line.Message
import com.taka4602.line_wnt.line.PredefinedReaction
import com.taka4602.line_wnt.ui.screens.ChatRoomScreen
import com.taka4602.line_wnt.ui.screens.ChatTarget
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageReactionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun longPressAndChooseReactionOnTheMessage() {
        val id = 4_294_967_296L
        val text = "Meet after class?"
        val message = Message.from(mapOf(1 to "peer", 2 to "me", 4 to id.toString(), 10 to text))
        val received = mutableListOf<Pair<Long, PredefinedReaction>>()
        compose.setContent {
            MaterialTheme {
                ChatRoomScreen(
                    target = ChatTarget("peer", "Friend", false, null),
                    messages = listOf(message),
                    receipts = emptyMap(),
                    members = emptyList(),
                    selfMid = "me",
                    nameOf = { it.orEmpty() },
                    pictureOf = { null },
                    onBack = {},
                    onSend = { _, _ -> },
                    onSendSticker = { _, _ -> },
                    onLoadStickerPacks = { emptyList() },
                    onUnsend = {},
                    onReact = { messageId, reaction -> received.add(messageId to reaction) },
                    onMarkRead = {},
                    onOpenProfile = {},
                    onSendImage = {},
                    sendingImage = false,
                    mediaState = { null },
                    onRequestMedia = {},
                    onRetryMedia = {},
                    onOpenMedia = {},
                    onReload = {},
                    reloading = false,
                    onStatus = {},
                    onResolveNames = {},
                )
            }
        }

        compose.onNodeWithText(text).performTouchInput { longClick() }
        compose.onNodeWithContentDescription("React: love").performClick()
        compose.runOnIdle { assertEquals(listOf(id to PredefinedReaction.LOVE), received) }
    }
}
