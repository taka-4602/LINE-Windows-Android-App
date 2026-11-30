package com.taka4602.line_wnt.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.taka4602.line_wnt.R
import com.taka4602.line_wnt.data.LineRepository.MediaState
import com.taka4602.line_wnt.line.ContentType
import com.taka4602.line_wnt.line.Message
import com.taka4602.line_wnt.line.MessageRelationType
import com.taka4602.line_wnt.line.PredefinedReaction
import com.taka4602.line_wnt.line.StickerPack
import com.taka4602.line_wnt.ui.components.Avatar
import com.taka4602.line_wnt.ui.components.MediaBubble
import com.taka4602.line_wnt.ui.components.copyToClipboard
import com.taka4602.line_wnt.ui.components.shareText
import com.taka4602.line_wnt.ui.components.crossesDay
import com.taka4602.line_wnt.ui.components.dayStamp
import com.taka4602.line_wnt.ui.components.formatClock
import com.taka4602.line_wnt.ui.components.formatDayLabel
import com.taka4602.line_wnt.ui.components.LinkableText
import com.taka4602.line_wnt.ui.theme.LinkBlue

data class ChatTarget(
    val mid: String,
    val name: String,
    val isGroup: Boolean,
    val picturePath: String?,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatRoomScreen(
    target: ChatTarget,
    messages: List<Message>,
    /** readerMid -> the newest message id that reader has read, for this chat. */
    receipts: Map<String, String>,
    /** Group roster minus yourself — the "not read" side of a read list. */
    members: List<String>,
    selfMid: String,
    nameOf: (String?) -> String,
    pictureOf: (String?) -> String?,
    onBack: () -> Unit,
    onSend: (text: String, replyToId: String?) -> Unit,
    onSendSticker: (StickerPack, Int) -> Unit,
    onLoadStickerPacks: suspend () -> List<StickerPack>,
    onUnsend: (Message) -> Unit,
    onReact: (Long, PredefinedReaction) -> Unit,
    onMarkRead: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onSendImage: (Uri) -> Unit,
    sendingImage: Boolean,
    mediaState: (Message) -> MediaState?,
    onRequestMedia: (Message) -> Unit,
    onRetryMedia: (Message) -> Unit,
    onOpenMedia: (Message) -> Unit,
    onReload: () -> Unit,
    reloading: Boolean,
    onStatus: (String) -> Unit,
    /** Asked to fetch names for mids about to be listed — strangers in the roster. */
    onResolveNames: (List<String>) -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val copyMessage: (String) -> Unit = { text ->
        if (copyToClipboard(context, "Message", text)) onStatus("Copied")
    }
    val copyStickerUrl: (String) -> Unit = { url ->
        if (copyToClipboard(context, "Sticker URL", url)) onStatus("Copied sticker URL")
    }
    // Cleared when the chat changes: a reply drafted in one conversation
    // has no meaning in another.
    var replyingTo by remember(target.mid) { mutableStateOf<Message?>(null) }
    var stickerPanelOpen by remember { mutableStateOf(false) }
    var stickerPacks by remember { mutableStateOf<List<StickerPack>?>(null) }
    // Owned packs are fetched the first time the picker opens, not on every
    // chat visit — most conversations never open it.
    LaunchedEffect(stickerPanelOpen) {
        if (stickerPanelOpen && stickerPacks == null) {
            stickerPacks = onLoadStickerPacks()
        }
    }
    val byId = remember(messages) { messages.associateBy { it.id } }
    val readCounts = remember(messages, receipts, selfMid) {
        readCounts(messages, receipts, selfMid)
    }
    // Tapping a read count opens the list of who has actually read it.
    var readersFor by remember { mutableStateOf<List<String>?>(null) }
    // Opening a chat should land at the newest message outright; only later
    // arrivals are worth animating to.
    var landed by remember(target.mid) { mutableStateOf(false) }

    // The list is bottom-anchored, so the newest message is position 0.
    LaunchedEffect(target.mid, messages.size) {
        if (messages.isEmpty()) return@LaunchedEffect
        if (landed) {
            listState.animateScrollToItem(0)
        } else {
            listState.scrollToItem(0)
            landed = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onOpenProfile(target.mid) }
                            .padding(end = 8.dp),
                    ) {
                        Avatar(
                            name = target.name,
                            picturePath = target.picturePath,
                            mid = target.mid,
                            size = 36.dp,
                            isGroup = target.isGroup,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = target.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onReload, enabled = !reloading) {
                        if (reloading) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reload")
                        }
                    }
                    // Read receipts are visible to the other party, so they are
                    // never sent just because a chat was opened.
                    IconButton(onClick = onMarkRead, enabled = messages.isNotEmpty()) {
                        Icon(Icons.Filled.Done, contentDescription = "Mark as read")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
            )
        },
        bottomBar = {
            Composer(
                value = draft,
                onValueChange = { draft = it },
                sendingImage = sendingImage,
                onPickImage = onSendImage,
                replyingTo = replyingTo,
                replyingToName = nameOf(replyingTo?.sender),
                onCancelReply = { replyingTo = null },
                stickerPanelOpen = stickerPanelOpen,
                onToggleStickerPanel = { stickerPanelOpen = !stickerPanelOpen },
                stickerPacks = stickerPacks,
                // The panel stays open on send: sticker runs are normal, and
                // closing after one tap makes the second sticker three taps away.
                onSendSticker = onSendSticker,
                onSend = {
                    if (draft.isNotBlank()) {
                        onSend(draft, replyingTo?.id)
                        draft = ""
                        replyingTo = null
                    }
                },
            )
        },
        // Shares the host state with the tab screen, so a confirmation raised
        // in here appears in here rather than queueing up behind the back
        // navigation.
        snackbarHost = snackbarHost,
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 12.dp, vertical = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            // Anchored at the bottom, which is what keeps the newest messages in
            // view when the keyboard or the reply strip takes height off the
            // list: the content it is pinned to is the edge that moves.
            reverseLayout = true,
        ) {
            itemsIndexedStable(messages) { index, msg ->
                val previous = messages.getOrNull(index - 1)
                val readBy = readCounts[msg.id] ?: emptyList()
                // The day to compare against is the last one we actually know,
                // not whatever sits directly above: a message that arrived
                // without a timestamp would otherwise read as a day boundary
                // and push the separator down past the message it belongs to.
                // Nearly always that is the message above, so the walk stops at
                // the first step.
                val previousDay = (index - 1 downTo 0).firstNotNullOfOrNull {
                    dayStamp(messages[it].createdTime)
                }
                if (crossesDay(previousDay, msg.createdTime)) {
                    DaySeparator(formatDayLabel(msg.createdTime))
                }
                val mine = msg.sender == selfMid
                // In a group, only label the first message of a run — repeating
                // the name on every bubble is noise.
                val showSender = target.isGroup && !mine &&
                    previous?.sender != msg.sender
                MessageBubble(
                    message = msg,
                    mine = mine,
                    readBy = readBy,
                    onShowReaders = { readersFor = readBy },
                    isGroup = target.isGroup,
                    senderName = if (showSender) nameOf(msg.sender) else null,
                    senderPicture = pictureOf(msg.sender),
                    showAvatar = target.isGroup && !mine,
                    avatarVisible = showSender,
                    onOpenProfile = onOpenProfile,
                    mediaState = mediaState,
                    onRequestMedia = onRequestMedia,
                    onRetryMedia = onRetryMedia,
                    onOpenMedia = onOpenMedia,
                    onCopy = copyMessage,
                    onCopyStickerUrl = copyStickerUrl,
                    onShare = { shareText(context, it) },
                    onReply = { replyingTo = it },
                    onUnsend = onUnsend,
                    onReact = onReact,
                    originalOf = { id -> byId[id] },
                    nameOf = nameOf,
                )
            }
        }
    }

    readersFor?.let { readers ->
        // The roster can include non-friend members whose names are still
        // raw MIDs — fetch them so the dialog is not a wall of machine names.
        LaunchedEffect(readers) { onResolveNames(readers + members) }
        ReadersDialog(
            readers = readers,
            notRead = members.filter { it !in readers },
            nameOf = nameOf,
            pictureOf = pictureOf,
            onOpenProfile = {
                readersFor = null
                onOpenProfile(it)
            },
            onDismiss = { readersFor = null },
        )
    }
}

/**
 * itemsIndexed keyed on message id where one exists, laid out newest first.
 *
 * The list is reversed so it stays anchored to the bottom, which puts the
 * newest message at position 0.  That mapping is confined to here, so the
 * content lambda still gets the index a message actually has in [messages] —
 * oldest first — and can look back at the one before it.
 *
 * The [Column] is load-bearing, not tidiness.  Under `reverseLayout` a lazy
 * list flips each of an item's placeables about the viewport independently, so
 * an item that emits two of them gets them back in the opposite order — a day
 * separator emitted above its message lands below it, filing the first message
 * of a day under the previous one.  One placeable per item, laid out by a
 * Column that `reverseLayout` does not reach into, keeps the order written.
 */
private inline fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexedStable(
    messages: List<Message>,
    crossinline content: @Composable (Int, Message) -> Unit,
) = items(
    count = messages.size,
    key = { position ->
        val index = messages.lastIndex - position
        messages[index].id ?: "idx-$index"
    },
) { position ->
    val index = messages.lastIndex - position
    Column(Modifier.fillMaxWidth()) { content(index, messages[index]) }
}

/**
 * How many people have read each of my messages, keyed by message id.
 *
 * A receipt is cumulative — "read up to here" — so one reader counts for every
 * message of mine at or before their mark.  The comparison is numeric on the
 * message id rather than positional in [messages], because a mark often falls
 * outside the loaded window: someone who is further ahead than anything on
 * screen still counts for all of it, and someone still behind the top of the
 * window counts for none.  An id that is not a number cannot be placed either
 * way and is left out, which shows no label rather than a wrong one.
 *
 * Only my own messages get an entry; nobody is told who read theirs.
 */
internal fun readCounts(
    messages: List<Message>,
    receipts: Map<String, String>,
    selfMid: String,
): Map<String, List<String>> {
    if (receipts.isEmpty()) return emptyMap()
    val marks = receipts.mapNotNull { (mid, mark) ->
        mark.toLongOrNull()?.let { mid to it }
    }
    if (marks.isEmpty()) return emptyMap()

    val counts = HashMap<String, List<String>>()
    for (message in messages) {
        if (message.sender != selfMid) continue
        val id = message.id ?: continue
        val position = id.toLongOrNull() ?: continue
        // Group membership bounds this, so it stays a handful of comparisons.
        val readers = marks.filter { it.second >= position }.map { it.first }
        if (readers.isNotEmpty()) counts[id] = readers
    }
    return counts
}

@Composable
private fun DaySeparator(label: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(50),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: Message,
    mine: Boolean,
    readBy: List<String>,
    onShowReaders: () -> Unit,
    isGroup: Boolean,
    senderName: String?,
    senderPicture: String?,
    showAvatar: Boolean,
    avatarVisible: Boolean,
    onOpenProfile: (String) -> Unit,
    mediaState: (Message) -> MediaState?,
    onRequestMedia: (Message) -> Unit,
    onRetryMedia: (Message) -> Unit,
    onOpenMedia: (Message) -> Unit,
    onCopy: (String) -> Unit,
    onCopyStickerUrl: (String) -> Unit,
    onShare: (String) -> Unit,
    onReply: (Message) -> Unit,
    onUnsend: (Message) -> Unit,
    onReact: (Long, PredefinedReaction) -> Unit,
    originalOf: (String) -> Message?,
    nameOf: (String?) -> String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (showAvatar) {
            if (avatarVisible) {
                // In a group the avatar is the natural way in to who someone is.
                Box(Modifier.clickable { message.sender?.let(onOpenProfile) }) {
                    Avatar(
                        name = senderName ?: "?",
                        picturePath = senderPicture,
                        mid = message.sender ?: "",
                        size = 32.dp,
                    )
                }
            } else {
                // Keeps the run of bubbles aligned under the one avatar.
                Spacer(Modifier.size(32.dp))
            }
            Spacer(Modifier.width(8.dp))
        }

        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (senderName != null) {
                Text(
                    text = senderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
                )
            }

            Row(verticalAlignment = Alignment.Bottom) {
                if (mine) {
                    // The read label sits above the clock, both hugging the bubble, which
                    // is where LINE itself puts them.
                    Column(horizontalAlignment = Alignment.End) {
                        if (readBy.isNotEmpty()) {
                            Box(Modifier.clickable(onClick = onShowReaders)) {
                                ReadLabel(readBy.size, isGroup)
                            }
                        }
                        TimeLabel(message.createdTime)
                    }
                    Spacer(Modifier.width(6.dp))
                }

                // Only real text is worth copying — "[Sticker]" and "[Encrypted]"
                // are labels this app made up, not content.  Replying works on
                // anything, so the gestures sit on every kind of bubble.
                val body = message.text
                    ?.takeIf { message.contentType == ContentType.TEXT && it.isNotEmpty() }
                var menuOpen by remember(message.id) { mutableStateOf(false) }
                // An unsent message keeps rendering whatever we hold — the
                // flag only adds the marker strip below the bubble.
                val unsent = message.isUnsent
                val sticker = message.stickerUrl

                Box {
                    when {
                        message.isDownloadableMedia -> MediaBubble(
                            message = message,
                            state = mediaState(message),
                            onRequest = { onRequestMedia(message) },
                            onRetry = { onRetryMedia(message) },
                            onOpen = { onOpenMedia(message) },
                            onDoubleTap = { onReply(message) },
                            onLongPress = { menuOpen = true },
                        )

                        sticker != null -> Box(
                            Modifier.combinedClickable(
                                onClick = {},
                                onDoubleClick = { onReply(message) },
                                onLongClick = { menuOpen = true },
                            )
                        ) {
                            // Stickers carry their own shape and transparency,
                            // so a bubble behind one just boxes it in.
                            AsyncImage(
                                model = sticker,
                                contentDescription = "Sticker",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(140.dp),
                            )
                        }

                        else -> Surface(
                            color = if (mine) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = bubbleShape(mine),
                            // Still here for the bubble's padding, which the
                            // text's own handler does not cover.
                            modifier = Modifier
                                .widthIn(max = 280.dp)
                                .combinedClickable(
                                    onClick = {},
                                    onDoubleClick = { onReply(message) },
                                    onLongClick = { menuOpen = true },
                                ),
                        ) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                                if (message.relationType == MessageRelationType.REPLY) {
                                    QuotedMessage(
                                        original = message.relatedMessageId?.let(originalOf),
                                        nameOf = nameOf,
                                        mine = mine,
                                    )
                                }
                                LinkableText(
                                    text = message.preview,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                    linkStyle = LINK_STYLE,
                                    sticons = message.sticons,
                                    onDoubleTap = { onReply(message) },
                                    onLongPress = { menuOpen = true },
                                )
                            }
                        }
                    }

                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        val reactionId = message.id?.toLongOrNull()
                        if (!unsent && reactionId != null && reactionId > 0) {
                            PredefinedReaction.entries.chunked(3).forEach { row ->
                                Row {
                                    row.forEach { reaction ->
                                        IconButton(onClick = {
                                            menuOpen = false
                                            onReact(reactionId, reaction)
                                        }) {
                                            Image(
                                                painter = painterResource(reactionDrawable(reaction.iconKey)),
                                                contentDescription = "React: ${reaction.iconKey}",
                                                modifier = Modifier.size(28.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            text = { Text("Reply") },
                            onClick = { menuOpen = false; onReply(message) },
                        )
                        if (sticker != null) {
                            DropdownMenuItem(
                                text = { Text("Copy sticker URL") },
                                onClick = { menuOpen = false; onCopyStickerUrl(sticker) },
                            )
                        }
                        if (body != null) {
                            DropdownMenuItem(
                                text = { Text("Copy") },
                                onClick = { menuOpen = false; onCopy(body) },
                            )
                            DropdownMenuItem(
                                text = { Text("Share") },
                                onClick = { menuOpen = false; onShare(body) },
                            )
                        }
                        if (mine && message.id != null && !unsent) {
                            DropdownMenuItem(
                                text = { Text("Unsend") },
                                onClick = { menuOpen = false; onUnsend(message) },
                            )
                        }
                    }
                }

                if (!mine) {
                    Spacer(Modifier.width(6.dp))
                    TimeLabel(message.createdTime)
                }
            }

            if (message.isUnsent) {
                Text(
                    text = "unsent",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 1.dp, start = 4.dp, end = 4.dp),
                )
            }
            if (message.reactions.isNotEmpty()) {
                ReactionStrip(
                    reactions = message.reactions,
                    mine = mine,
                    nameOf = nameOf,
                )
            }
        }
    }
}

private fun reactionDrawable(key: String): Int = when (key) {
    "nice" -> R.drawable.reaction_nice
    "love" -> R.drawable.reaction_love
    "fun" -> R.drawable.reaction_fun
    "amazing" -> R.drawable.reaction_amazing
    "sad" -> R.drawable.reaction_sad
    else -> R.drawable.reaction_omg
}

/**
 * The icon strip under a reacted message. LINE groups reactors by reaction
 * kind, so we do the same — each chip shows the official reaction artwork
 * (or the paid sticon image) plus how many applied it.
 */
@Composable
private fun ReactionStrip(
    reactions: List<Message.Reaction>,
    mine: Boolean,
    nameOf: (String?) -> String,
) {
    Row(
        modifier = Modifier.padding(top = 2.dp, start = if (mine) 0.dp else 4.dp, end = if (mine) 4.dp else 0.dp),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val grouped = reactions.groupBy { it.iconKey ?: it.paidIconUrl ?: "?" }
        grouped.forEach { (key, rs) ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.padding(end = 4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    val iconSize = Modifier.size(18.dp)
                    when {
                        rs[0].iconKey != null -> Image(
                            painter = painterResource(reactionDrawable(rs[0].iconKey!!)),
                            contentDescription = key,
                            modifier = iconSize,
                        )
                        rs[0].paidIconUrl != null -> AsyncImage(
                            model = rs[0].paidIconUrl,
                            contentDescription = key,
                            modifier = iconSize,
                        )
                        else -> Text("♡", style = MaterialTheme.typography.labelSmall)
                    }
                    if (rs.size > 1) {
                        Spacer(Modifier.width(2.dp))
                        Text("${rs.size}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (reactions.size <= 3) {
            Text(
                text = reactions.joinToString("、") { nameOf(it.fromMid) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The message being replied to, shown inside the reply.
 *
 * A quoted original may not be loaded — replies reach far back, and only the
 * recent window is held — so say that rather than drawing an empty block.
 */
@Composable
private fun QuotedMessage(original: Message?, nameOf: (String?) -> String, mine: Boolean) {
    val onBubble = if (mine) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurface

    Row(
        Modifier
            .padding(bottom = 6.dp)
            .heightIn(max = 56.dp)
            .widthIn(max = 260.dp),
    ) {
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(onBubble.copy(alpha = 0.5f))
        )
        Column(Modifier.padding(start = 8.dp)) {
            Text(
                text = original?.sender?.let(nameOf) ?: "Reply",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = onBubble.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = original?.preview ?: "Original message not loaded",
                style = MaterialTheme.typography.bodySmall,
                color = onBubble.copy(alpha = 0.7f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Links, on both bubble colours.
 *
 * Underlined as well as blue, because colour alone is not something everyone
 * can see, and a link that only differs by hue is invisible to a good number of
 * readers.
 */
private val LINK_STYLE = SpanStyle(
    color = LinkBlue,
    textDecoration = TextDecoration.Underline,
)

/** The tail corner points at the sender, the rest stay generously rounded. */
private fun bubbleShape(mine: Boolean) = RoundedCornerShape(
    topStart = 20.dp,
    topEnd = 20.dp,
    bottomStart = if (mine) 20.dp else 6.dp,
    bottomEnd = if (mine) 6.dp else 20.dp,
)

/**
 * The "Read N" label tapped open: everyone the server says has read the
 * message, named.  LINE itself only ever shows the count — the membership of
 * the read range is the part this app knows that official clients keep to
 * themselves.
 */
@Composable
private fun ReadersDialog(
    readers: List<String>,
    notRead: List<String>,
    nameOf: (String?) -> String,
    pictureOf: (String?) -> String?,
    onOpenProfile: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text("Read by ${readers.size}") },
        text = {
            LazyColumn {
                readers.forEach { mid ->
                    item {
                        ReaderRow(mid, nameOf, pictureOf, onOpenProfile)
                    }
                }
                if (notRead.isNotEmpty()) {
                    item {
                        Text(
                            "Not read yet",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                        )
                    }
                    notRead.forEach { mid ->
                        item {
                            ReaderRow(mid, nameOf, pictureOf, onOpenProfile, dim = true)
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun ReaderRow(
    mid: String,
    nameOf: (String?) -> String,
    pictureOf: (String?) -> String?,
    onOpenProfile: (String) -> Unit,
    dim: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpenProfile(mid) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(
            name = nameOf(mid),
            picturePath = pictureOf(mid),
            mid = mid,
            size = 32.dp,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            nameOf(mid),
            style = MaterialTheme.typography.bodyMedium,
            color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * "Read" in a 1:1 chat, "Read N" in a group — LINE's 既読 and 既読N.
 *
 * A group counts readers because the number is the information — one person of
 * twenty having read is not the same as twenty.  A 1:1 has only one possible
 * reader, so the count would always be 1 and only adds noise.
 */
@Composable
private fun ReadLabel(count: Int, isGroup: Boolean) {
    Text(
        text = if (isGroup) "Read $count" else "Read",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun TimeLabel(ms: Long?) {
    Text(
        text = formatClock(ms),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 2.dp),
    )
}

@Composable
private fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    sendingImage: Boolean,
    onPickImage: (Uri) -> Unit,
    replyingTo: Message?,
    replyingToName: String,
    onCancelReply: () -> Unit,
    stickerPanelOpen: Boolean,
    onToggleStickerPanel: () -> Unit,
    stickerPacks: List<StickerPack>?,
    onSendSticker: (StickerPack, Int) -> Unit,
    onSend: () -> Unit,
) {
    // The system photo picker needs no storage permission and gives access to
    // exactly the one item chosen, so there is nothing to request here.  Two
    // launchers rather than one: the picker filters by what it is asked for,
    // and separate buttons say plainly which is which.
    // Choosing Reply should leave you able to type straight away.
    val composerFocus = remember { FocusRequester() }
    LaunchedEffect(replyingTo) {
        if (replyingTo != null) runCatching { composerFocus.requestFocus() }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onPickImage) }
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onPickImage) }

    Column(
        Modifier
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .navigationBarsPadding()
            .imePadding()
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (replyingTo != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(32.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(
                        text = "Replying to $replyingToName",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = replyingTo.preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onCancelReply) {
                    Icon(Icons.Filled.Clear, contentDescription = "Cancel reply")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // The spinner replaces whichever button is not in use, so an upload
            // in progress is obvious without the row jumping about.
            IconButton(
                onClick = {
                    imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = !sendingImage,
                modifier = Modifier.size(48.dp),
            ) {
                if (sendingImage) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    Icon(painterResource(R.drawable.ic_photo), contentDescription = "Send a photo")
                }
            }
            IconButton(
                onClick = {
                    videoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                },
                enabled = !sendingImage,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(painterResource(R.drawable.ic_videocam), contentDescription = "Send a video")
            }
            IconButton(
                onClick = onToggleStickerPanel,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Filled.Face,
                    contentDescription = "Stickers",
                    tint = if (stickerPanelOpen) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = { Text("Message") },
                maxLines = 5,
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .focusRequester(composerFocus),
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = onSend,
                enabled = value.isNotBlank(),
                modifier = Modifier.size(52.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }

        if (stickerPanelOpen) {
            StickerPanel(stickerPacks, onSendSticker)
        }
    }
}

/**
 * Owned sticker packs: a tab row of pack names over a grid of the pack's
 * stickers.  Sticker images come straight off LINE's CDN, so there is nothing
 * to download or cache locally.
 */
@Composable
private fun StickerPanel(
    packs: List<StickerPack>?,
    onSendSticker: (StickerPack, Int) -> Unit,
) {
    if (packs == null) {
        Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
        }
        return
    }
    if (packs.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            Text("No sticker packs", style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    var selected by remember { mutableStateOf(0) }
    val pack = packs[selected.coerceIn(0, packs.size - 1)]

    Column {
        // Pack icons, not names: collectors carry dozens of packs and a row
        // of text tabs squeezes to nothing, while icons stay one tap wide at
        // any count.
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            packs.forEachIndexed { i, p ->
                AsyncImage(
                    model = p.iconUrl,
                    contentDescription = p.name,
                    modifier = Modifier
                        .size(40.dp)
                        .padding(2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (i == selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer
                        )
                        .clickable { selected = i }
                        .padding(4.dp),
                )
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            modifier = Modifier.fillMaxWidth().height(220.dp),
        ) {
            items(pack.stickerIds) { id ->
                AsyncImage(
                    model = pack.imageUrl(id),
                    contentDescription = "Sticker",
                    modifier = Modifier
                        .size(64.dp)
                        .clickable { onSendSticker(pack, id) },
                )
            }
        }
    }
}
