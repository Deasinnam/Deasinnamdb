package com.duetroom.app

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

private val REACTION_EMOJIS = listOf("❤️", "👍", "😂", "😮", "😢")
private const val POLL_MS = 5_000L

/** Holds one room's messages and keeps them in step with the server. */
class ChatController(private val api: DuetApi, val roomId: String, private val appCtx: Context) {
    val messages = mutableStateListOf<Message>()
    var status by mutableStateOf<RoomStatus?>(null)
    var pinnedId by mutableStateOf<Long?>(null)
    var loaded by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private var cursor = 0L
    private val mutex = Mutex()

    /** Pulls new messages (this marks them read, like the web chat) and the room status. */
    suspend fun refresh() {
        mutex.withLock { refreshLocked() }
    }

    private suspend fun refreshLocked() {
        try {
            var more = true
            while (more) {
                val s = api.sync(roomId, cursor)
                apply(s)
                if (s.nextCursor > cursor) cursor = s.nextCursor
                more = s.hasMore && s.messages.isNotEmpty()
            }
            val st = api.status(roomId)
            status = st
            Prefs.setSeen(appCtx, roomId, st.messageCount)
            Notifier.cancelRoom(appCtx, roomId)
            error = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "연결 오류"
        } finally {
            loaded = true
        }
    }

    private fun apply(s: SyncResponse) {
        val known = messages.mapTo(HashSet()) { it.id }
        messages.addAll(s.messages.filter { it.id !in known })
        pinnedId = s.pinnedMessageId
        for (i in messages.indices) {
            val m = messages[i]
            val r = s.reactions[m.id.toString()] ?: emptyList()
            val p = m.id == s.pinnedMessageId
            if (m.reactions != r || m.pinned != p) messages[i] = m.copy(reactions = r, pinned = p)
        }
    }

    fun unreadFor(m: Message): Int {
        val st = status ?: return 0
        return st.participants.count { it.id != m.authorId && it.lastReadMessageId < m.id }
    }
}

private sealed interface ChatItem {
    val key: String

    data class Day(val date: LocalDate) : ChatItem {
        override val key get() = "day-$date"
    }

    data class Msg(val m: Message) : ChatItem {
        override val key get() = "m-${m.id}"
    }
}

private fun buildItems(messages: List<Message>): List<ChatItem> {
    val out = ArrayList<ChatItem>(messages.size + 8)
    var lastDay: LocalDate? = null
    for (m in messages) {
        val d = dayKey(m.createdAt)
        if (d != null && d != lastDay) {
            out.add(ChatItem.Day(d))
            lastDay = d
        }
        out.add(ChatItem.Msg(m))
    }
    return out
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(api: DuetApi, me: Participant, room: Room, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(room.id) { ChatController(api, room.id, ctx.applicationContext) }
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    var input by remember { mutableStateOf(TextFieldValue("")) }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    val pending = remember { mutableStateListOf<Attachment>() }
    var uploading by remember { mutableStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<Message?>(null) }
    var viewer by remember { mutableStateOf<Attachment?>(null) }

    var searchOpen by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var filterLabel by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Message>?>(null) }

    fun toast(msg: String) {
        scope.launch { snackbar.showSnackbar(msg) }
    }

    fun runFilter(query: String?, tag: String?) {
        filterLabel = if (tag != null) "#$tag" else "“$query”"
        results = null
        scope.launch {
            try {
                results = api.search(room.id, query, tag)
            } catch (e: Exception) {
                results = emptyList()
                toast(e.message ?: "검색 실패")
            }
        }
    }

    fun clearFilter() {
        filterLabel = null
        results = null
    }

    // Poll every 5 seconds while the screen is visible (same as the web chat).
    LaunchedEffect(room.id) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                controller.refresh()
                delay(POLL_MS)
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        val free = MAX_FILES_PER_MESSAGE - pending.size - uploading
        if (uris.size > free) toast("한 메시지에 파일은 ${MAX_FILES_PER_MESSAGE}개까지 보낼 수 있어요.")
        uris.take(free.coerceAtLeast(0)).forEach { uri ->
            uploading++
            scope.launch {
                try {
                    val f = readPickedFile(ctx, uri)
                    pending.add(api.uploadFile(room.id, f.name, f.type, f.bytes))
                } catch (e: Exception) {
                    toast(e.message ?: "업로드 실패")
                } finally {
                    uploading--
                }
            }
        }
    }

    fun send() {
        val text = input.text.trim()
        if ((text.isEmpty() && pending.isEmpty()) || sending || uploading > 0) return
        sending = true
        scope.launch {
            try {
                api.sendMessage(room.id, text, replyTo?.id, pending.map { it.id })
                input = TextFieldValue("")
                replyTo = null
                pending.clear()
                controller.refresh()
            } catch (e: Exception) {
                toast(e.message ?: "전송 실패")
            } finally {
                sending = false
            }
        }
    }

    val status = controller.status
    val participants = status?.participants ?: emptyList()
    val items = buildItems(controller.messages)

    // Follow new messages when already at the bottom, on first load, or after I send.
    var lastCount by remember { mutableStateOf(0) }
    LaunchedEffect(items.size) {
        val total = items.size
        if (total == 0) return@LaunchedEffect
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        val mineLast = controller.messages.lastOrNull()?.authorId == me.id
        if (lastCount == 0 || lastVisible >= lastCount - 2 || mineLast) {
            listState.scrollToItem(total - 1)
        }
        lastCount = total
    }

    fun jumpTo(id: Long) {
        clearFilter()
        val idx = items.indexOfFirst { it is ChatItem.Msg && it.m.id == id }
        if (idx >= 0) scope.launch { listState.animateScrollToItem(idx) } else toast("원문이 아직 로드되지 않았어요.")
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
                },
                title = {
                    Column {
                        Text(room.name.ifBlank { room.id }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (participants.isNotEmpty()) {
                            Text(
                                participants.joinToString(" · ") { it.displayName },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) clearFilter()
                    }) { Icon(if (searchOpen) Icons.Default.Close else Icons.Default.Search, "검색") }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .imePadding(),
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    placeholder = { Text("메시지 검색 (#태그도 가능)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        val q = searchText.trim()
                        if (q.startsWith("#") && q.length > 1) runFilter(null, q.drop(1))
                        else if (q.isNotEmpty()) runFilter(q, null)
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            status?.pinnedMessage?.let { pin ->
                Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { jumpTo(pin.id) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("📢", modifier = Modifier.padding(end = 8.dp))
                        Text(
                            pin.body.ifBlank { "첨부 파일" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (me.isAdmin) {
                            TextButton(onClick = {
                                scope.launch {
                                    try {
                                        api.pin(room.id, null)
                                        controller.refresh()
                                    } catch (e: Exception) {
                                        toast(e.message ?: "공지 해제 실패")
                                    }
                                }
                            }) { Text("해제") }
                        }
                    }
                }
            }

            filterLabel?.let { label ->
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "$label 결과" + (results?.let { " ${it.size}개" } ?: " 찾는 중…"),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { clearFilter() }) { Text("닫기") }
                    }
                }
            }

            Box(Modifier.weight(1f)) {
                val shown = results
                if (filterLabel != null) {
                    if (shown == null) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    } else {
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
                            itemsIndexed(shown, key = { _, m -> "r-${m.id}" }) { _, m ->
                                MessageRow(
                                    api = api, me = me, m = m, unread = 0,
                                    onLongPress = { jumpTo(m.id) },
                                    onTag = { runFilter(null, it) },
                                    onQuote = { jumpTo(it) },
                                    onImage = { viewer = it },
                                    onFile = { downloadAttachment(ctx, api, it) },
                                )
                            }
                        }
                    }
                } else if (!controller.loaded) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else if (items.isEmpty()) {
                    Text("아직 메시지가 없어요. 첫 메시지를 보내보세요!", Modifier.align(Alignment.Center))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
                    ) {
                        itemsIndexed(items, key = { _, entry -> entry.key }) { _, item ->
                            when (item) {
                                is ChatItem.Day -> DaySeparator(item.date)
                                is ChatItem.Msg -> MessageRow(
                                    api = api,
                                    me = me,
                                    m = item.m,
                                    unread = if (item.m.authorId == me.id) controller.unreadFor(item.m) else 0,
                                    onLongPress = { actionTarget = item.m },
                                    onTag = {
                                        searchOpen = true
                                        searchText = "#$it"
                                        runFilter(null, it)
                                    },
                                    onQuote = { jumpTo(it) },
                                    onImage = { viewer = it },
                                    onFile = { downloadAttachment(ctx, api, it) },
                                )
                            }
                        }
                    }
                }
                controller.error?.let {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(8.dp),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text("연결 문제: $it", modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            HorizontalDivider()
            Composer(
                input = input,
                onInput = { input = it },
                replyTo = replyTo,
                onCancelReply = { replyTo = null },
                pending = pending,
                uploading = uploading,
                onRemovePending = { pending.remove(it) },
                participants = participants.filter { it.id != me.id },
                sending = sending,
                onAttach = { picker.launch("*/*") },
                onSend = { send() },
            )
        }
    }

    actionTarget?.let { m ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(m.authorName, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        REACTION_EMOJIS.forEach { e ->
                            val mine = m.reactions.any { it.emoji == e && me.id in it.participantIds }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (mine) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                modifier = Modifier.clickable {
                                    actionTarget = null
                                    scope.launch {
                                        try {
                                            api.react(room.id, m.id, e)
                                            controller.refresh()
                                        } catch (ex: Exception) {
                                            toast(ex.message ?: "반응 실패")
                                        }
                                    }
                                },
                            ) { Text(e, fontSize = 26.sp, modifier = Modifier.padding(6.dp)) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    ActionLine("↩️  답장") {
                        replyTo = m
                        actionTarget = null
                    }
                    if (m.body.isNotBlank()) {
                        ActionLine("📋  복사") {
                            clipboard.setText(AnnotatedString(m.body))
                            actionTarget = null
                            toast("복사했어요.")
                        }
                    }
                    if (me.isAdmin) {
                        val isPinned = controller.pinnedId == m.id
                        ActionLine(if (isPinned) "📢  공지 해제" else "📢  공지로 고정") {
                            actionTarget = null
                            scope.launch {
                                try {
                                    api.pin(room.id, if (isPinned) null else m.id)
                                    controller.refresh()
                                } catch (ex: Exception) {
                                    toast(ex.message ?: "공지 설정 실패")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionTarget = null }) { Text("닫기") } },
        )
    }

    viewer?.let { att ->
        Dialog(
            onDismissRequest = { viewer = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { viewer = null },
            ) {
                AsyncImage(
                    model = authedImage(ctx, api, att),
                    contentDescription = att.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(16.dp),
                ) {
                    TextButton(onClick = { downloadAttachment(ctx, api, att) }) { Text("저장", color = Color.White) }
                    TextButton(onClick = { viewer = null }) { Text("닫기", color = Color.White) }
                }
            }
        }
    }
}

@Composable
private fun ActionLine(label: String, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
    )
}

@Composable
private fun DaySeparator(date: LocalDate) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
            Text(
                formatDay(date),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

private val TOKEN_REGEX = Regex("[@#][^\\s@#.,!?()\\[\\]{}\"'<>]+")

private fun richBody(body: String, mentionColor: Color, tagColor: Color, onTag: (String) -> Unit): AnnotatedString =
    buildAnnotatedString {
        var last = 0
        for (match in TOKEN_REGEX.findAll(body)) {
            append(body.substring(last, match.range.first))
            val word = match.value
            if (word.startsWith("#")) {
                val tag = word.drop(1)
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "tag:$tag",
                        styles = TextLinkStyles(SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold)),
                        linkInteractionListener = LinkInteractionListener { onTag(tag) },
                    ),
                ) { append(word) }
            } else {
                withStyle(SpanStyle(color = mentionColor, fontWeight = FontWeight.Bold)) { append(word) }
            }
            last = match.range.last + 1
        }
        append(body.substring(last))
    }

private fun isEmojiOnly(m: Message): Boolean {
    val t = m.body.trim()
    return m.attachments.isEmpty() && t.isNotEmpty() && t.length <= 8 && t.none { it.isLetterOrDigit() || it.isWhitespace() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    api: DuetApi,
    me: Participant,
    m: Message,
    unread: Int,
    onLongPress: () -> Unit,
    onTag: (String) -> Unit,
    onQuote: (Long) -> Unit,
    onImage: (Attachment) -> Unit,
    onFile: (Attachment) -> Unit,
) {
    val ctx = LocalContext.current
    val mine = m.authorId == me.id
    val mentioned = me.id in m.mentions && !mine
    val scheme = MaterialTheme.colorScheme
    val bubbleColor = when {
        mine -> scheme.primary
        mentioned -> Color(0xFFFFF3C4)
        else -> scheme.surfaceVariant
    }
    val textColor = when {
        mine -> scheme.onPrimary
        mentioned -> Color(0xFF3B2F00)
        else -> scheme.onSurfaceVariant
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        if (!mine) {
            Text(
                (if (m.authorKind == "agent") "🤖 " else "") + m.authorName,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            if (mine) MetaColumn(m, unread, Alignment.End)
            Column(
                Modifier
                    .widthIn(max = 290.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .then(if (isEmojiOnly(m)) Modifier else Modifier.background(bubbleColor))
                    .combinedClickable(onClick = {}, onLongClick = onLongPress)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                m.replyToMessage?.let { q ->
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(textColor.copy(alpha = 0.12f))
                            .clickable { onQuote(q.id) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            "↩ ${q.authorName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            q.body.ifBlank { "첨부 파일" },
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
                m.attachments.forEach { att ->
                    if (att.isImage) {
                        AsyncImage(
                            model = authedImage(ctx, api, att),
                            contentDescription = att.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .sizeIn(maxWidth = 240.dp, maxHeight = 260.dp)
                                .width(220.dp)
                                .height(180.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onImage(att) },
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = textColor.copy(alpha = 0.12f),
                            modifier = Modifier.clickable { onFile(att) },
                        ) {
                            Text(
                                "📄 ${att.name} (${formatSize(att.size)})",
                                color = textColor,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                if (m.body.isNotBlank()) {
                    if (isEmojiOnly(m)) {
                        Text(m.body, fontSize = 40.sp)
                    } else {
                        Text(
                            richBody(
                                m.body,
                                mentionColor = if (mine) Color(0xFFFFE08A) else scheme.primary,
                                tagColor = if (mine) Color(0xFFBFDBFE) else Color(0xFF2563EB),
                                onTag = onTag,
                            ),
                            color = textColor,
                        )
                    }
                }
            }
            if (!mine) MetaColumn(m, 0, Alignment.Start)
        }
        if (m.reactions.isNotEmpty()) {
            Row(
                Modifier
                    .padding(top = 2.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                m.reactions.forEach { r ->
                    val reactedByMe = me.id in r.participantIds
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (reactedByMe) scheme.primaryContainer else scheme.surfaceVariant,
                    ) {
                        Text(
                            "${r.emoji} ${r.count}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaColumn(m: Message, unread: Int, align: Alignment.Horizontal) {
    Column(
        horizontalAlignment = align,
        modifier = Modifier.padding(horizontal = 5.dp),
    ) {
        if (unread > 0) {
            Text(
                unread.toString(),
                color = Color(0xFFEAB308),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        if (m.pinned) Text("📢", fontSize = 10.sp)
        Text(
            formatTime(m.createdAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Composer(
    input: TextFieldValue,
    onInput: (TextFieldValue) -> Unit,
    replyTo: Message?,
    onCancelReply: () -> Unit,
    pending: List<Attachment>,
    uploading: Int,
    onRemovePending: (Attachment) -> Unit,
    participants: List<StatusParticipant>,
    sending: Boolean,
    onAttach: () -> Unit,
    onSend: () -> Unit,
) {
    // @mention autocomplete: look at the word right before the cursor.
    val end = input.selection.end.coerceIn(0, input.text.length)
    val before = input.text.substring(0, end)
    val mentionQuery = Regex("@([^\\s@]*)$").find(before)?.groupValues?.get(1)
    val suggestions = if (mentionQuery == null) emptyList() else participants.filter { p ->
        (listOf(p.mentionName, p.displayName, p.id) + p.aliases).any { it.startsWith(mentionQuery, ignoreCase = true) }
    }.take(6)

    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        if (suggestions.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                suggestions.forEach { p ->
                    val name = p.mentionName.ifBlank { p.id }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.clickable {
                            val q = mentionQuery ?: ""
                            val start = end - q.length - 1
                            val newText = input.text.substring(0, start) + "@$name " + input.text.substring(end)
                            val cursor = start + name.length + 2
                            onInput(TextFieldValue(newText, TextRange(cursor)))
                        },
                    ) {
                        Text(
                            (if (p.kind == "agent") "🤖 " else "") + "@$name",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        replyTo?.let { r ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "↩ ${r.authorName}: ${r.body.ifBlank { "첨부 파일" }}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCancelReply) { Icon(Icons.Default.Close, "답장 취소") }
            }
        }
        if (pending.isNotEmpty() || uploading > 0) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pending.forEach { a ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.clickable { onRemovePending(a) },
                    ) {
                        Text(
                            "${if (a.isImage) "🖼" else "📄"} ${a.name.take(18)} ✕",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                if (uploading > 0) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(" 올리는 중…", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onAttach,
                enabled = pending.size + uploading < MAX_FILES_PER_MESSAGE,
            ) { Text("📎", fontSize = 20.sp) }
            OutlinedTextField(
                value = input,
                onValueChange = onInput,
                placeholder = { Text("메시지 (@로 멘션)") },
                maxLines = 5,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.size(4.dp))
            IconButton(
                onClick = onSend,
                enabled = !sending && uploading == 0 && (input.text.isNotBlank() || pending.isNotEmpty()),
            ) {
                if (sending) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, "보내기")
                }
            }
        }
    }
}

/** Attachment bytes need the bearer token, so images are fetched with it. */
fun authedImage(ctx: Context, api: DuetApi, att: Attachment): ImageRequest =
    ImageRequest.Builder(ctx)
        .data(api.url(att.url))
        .addHeader("Authorization", "Bearer ${api.token}")
        .memoryCacheKey(att.id)
        .diskCacheKey(att.id)
        .crossfade(true)
        .build()

/** Saves an attachment to the phone's Downloads folder via the system downloader. */
fun downloadAttachment(ctx: Context, api: DuetApi, att: Attachment) {
    try {
        val safeName = att.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file" }
        val req = DownloadManager.Request(Uri.parse(api.url(att.url)))
            .addRequestHeader("Authorization", "Bearer ${api.token}")
            .setTitle(safeName)
            .setMimeType(att.contentType)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
        ctx.getSystemService(DownloadManager::class.java).enqueue(req)
        Toast.makeText(ctx, "다운로드 폴더에 저장하는 중: $safeName", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(ctx, "저장 실패: ${e.message}", Toast.LENGTH_LONG).show()
    }
}
