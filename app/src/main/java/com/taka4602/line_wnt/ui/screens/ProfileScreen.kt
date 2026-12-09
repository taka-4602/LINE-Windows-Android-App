package com.taka4602.line_wnt.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.taka4602.line_wnt.data.LineRepository.ProfileInfo
import com.taka4602.line_wnt.ui.components.Avatar
import com.taka4602.line_wnt.ui.components.QrImage
import com.taka4602.line_wnt.ui.components.lineProfileUrl

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    mid: String,
    profile: ProfileInfo?,
    participants: List<String>,
    nameOf: (String?) -> String,
    pictureOf: (String?) -> String?,
    onLoad: (String) -> Unit,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    /** Asked to fetch names for mids about to be listed — strangers in the roster. */
    onResolveNames: (List<String>) -> Unit,
) {
    LaunchedEffect(mid) { onLoad(mid) }
    // A group's roster can name non-friend members who never resolved —
    // fetch them so the list is not a wall of machine names.
    LaunchedEffect(participants) { onResolveNames(participants) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Profile") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
            )
        },
    ) { padding ->
        if (profile == null) {
            Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))

            // Tapping the face opens it full-screen — a profile picture is
            // meant to be looked at, and 128dp is not looking.
            var showPicture by rememberSaveable { mutableStateOf(false) }
            val fullPictureUrl = lineProfileUrl(profile.picturePath)

            Box(Modifier.clickable(enabled = fullPictureUrl != null) {
                showPicture = true
            }) {
                Avatar(
                    name = profile.name,
                    picturePath = profile.picturePath,
                    mid = profile.mid,
                    size = 128.dp,
                    isGroup = profile.isGroup,
                )
            }

            if (showPicture && fullPictureUrl != null) {
                ProfilePictureViewer(
                    url = fullPictureUrl,
                    name = profile.name,
                    onDismiss = { showPicture = false },
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = profile.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )

            // LINE shows a nickname you set over the name they chose, which is
            // confusing when the two differ — so say both.
            val realName = profile.realName
            if (profile.nickname != null && realName != null && realName != profile.name) {
                Text(
                    text = "Their own name: $realName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (profile.isSelf) {
                Text(
                    text = "This is you",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            profile.statusMessage?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            Spacer(Modifier.height(24.dp))

            if (!profile.isSelf) {
                Button(
                    onClick = { onOpenChat(profile.mid) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Email, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (profile.isGroup) "Open chat" else "Send message")
                }
            }

            Spacer(Modifier.height(24.dp))
            MidRow(profile.mid)

            if (profile.isSelf && profile.details.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                SelfDetailsCard(profile.details)
            }

            profile.userTicket?.let { ticket ->
                Spacer(Modifier.height(8.dp))
                FriendQrCard(ticket)
            }

            if (profile.isGroup) {
                Spacer(Modifier.height(8.dp))
                Participants(
                    participants = participants,
                    nameOf = nameOf,
                    pictureOf = pictureOf,
                    onOpenProfile = onOpenProfile,
                )
            }

            Spacer(Modifier.height(48.dp))
        }
    }
}

/**
 * The profile picture at full size, over black, with pinch-to-zoom.  LINE's
 * CDN serves the original at the bare path (adding `/preview` would ask for a
 * thumbnail, which is the opposite of what we want here).
 */
@Composable
private fun ProfilePictureViewer(url: String, name: String, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val transformState = rememberTransformableState { zoom, pan, _ ->
            scale = (scale * zoom).coerceIn(1f, 6f)
            offset += pan
            if (scale == 1f) offset = Offset.Zero
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .transformable(transformState)
                // Plain taps pass through transformable, so the picture itself
                // still closes the viewer — no hunting for a tiny X.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = url,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
            }
        }
    }
}

/**
 * Your add-friend QR.  The ticket comes from `getUserTicket`; `line.me/R/ti/p/~`
 * is the URL LINE's own "My QR code" screen encodes, so anything that can read
 * a LINE QR can read this one.
 */
@Composable
private fun FriendQrCard(ticket: String) {
    val context = LocalContext.current
    val url = "https://line.me/R/ti/p/~$ticket"

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Your friend QR",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            QrImage(url, Modifier.size(200.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Anyone who scans this can add you as a friend.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Friend link", url))
            }) {
                Text("Copy link")
            }
        }
    }
}

@Composable
private fun MidRow(mid: String) {
    val context = LocalContext.current

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "MID",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = mid,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("MID", mid))
            }) {
                Text("Copy")
            }
        }
    }
}

/**
 * The rows only your own profile gets — session and key internals pulled from
 * the login state rather than from the server.
 */
@Composable
private fun SelfDetailsCard(details: List<Pair<String, String>>) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            details.forEachIndexed { i, (label, value) ->
                if (i > 0) HorizontalDivider(
                    Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(130.dp),
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun Participants(
    participants: List<String>,
    nameOf: (String?) -> String,
    pictureOf: (String?) -> String?,
    onOpenProfile: (String) -> Unit,
) {
    if (participants.isEmpty()) return

    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        Text(
            text = "People in this conversation",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "Everyone in this conversation.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
        )

        participants.forEach { mid ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onOpenProfile(mid) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
            ) {
                Avatar(
                    name = nameOf(mid),
                    picturePath = pictureOf(mid),
                    mid = mid,
                    size = 40.dp,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = nameOf(mid),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
