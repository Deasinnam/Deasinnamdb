package com.duetroom.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Setup : Screen
    data object Rooms : Screen
    data class Chat(val room: Room) : Screen
    data object Participants : Screen
}

class MainActivity : ComponentActivity() {
    private val pendingRoom: MutableState<String?> = mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifier.ensureChannels(this)
        pendingRoom.value = intent?.getStringExtra(EXTRA_ROOM_ID)
        setContent {
            DuetTheme {
                DuetApp(pendingRoom)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_ROOM_ID)?.let { pendingRoom.value = it }
    }
}

@Composable
fun DuetTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFFA5B4FC))
        else -> lightColorScheme(primary = Color(0xFF4F46E5))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun DuetApp(pendingRoom: MutableState<String?>) {
    val ctx = LocalContext.current
    var api by remember { mutableStateOf(Prefs.api(ctx)) }
    var me by remember { mutableStateOf(Prefs.me(ctx)) }
    var stack by remember {
        mutableStateOf(listOf<Screen>(if (api == null || me == null) Screen.Setup else Screen.Rooms))
    }
    val current = stack.last()

    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(api) {
        if (api != null) {
            Notifier.schedule(ctx)
            if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            // Refresh who I am (admin flag / name may have changed).
            runCatching { api!!.me() }.getOrNull()?.let {
                me = it
                Prefs.saveMe(ctx, it)
            }
        }
    }

    fun push(s: Screen) {
        stack = stack + s
    }

    fun pop() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    BackHandler(enabled = stack.size > 1) { pop() }

    val a = api
    val m = me
    if (current is Screen.Setup || a == null || m == null) {
        SetupScreen(
            initialUrl = Prefs.lastBaseUrl(ctx),
            onConnected = { newApi, who ->
                Prefs.save(ctx, newApi.base, newApi.token, who)
                api = newApi
                me = who
                stack = listOf(Screen.Rooms)
            },
        )
        return
    }

    when (current) {
        Screen.Setup -> Unit
        Screen.Rooms -> RoomsScreen(
            api = a,
            me = m,
            pendingRoom = pendingRoom,
            onOpen = { push(Screen.Chat(it)) },
            onParticipants = { push(Screen.Participants) },
            onLogout = {
                Notifier.unschedule(ctx)
                Prefs.clear(ctx)
                api = null
                me = null
                stack = listOf(Screen.Setup)
            },
        )

        is Screen.Chat -> ChatScreen(api = a, me = m, room = current.room, onBack = { pop() })
        Screen.Participants -> ParticipantsScreen(api = a, me = m, onBack = { pop() })
    }
}

@Composable
fun SetupScreen(initialUrl: String, onConnected: (DuetApi, Participant) -> Unit) {
    var url by remember { mutableStateOf(initialUrl) }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text("듀엣방", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "duet-room 서버 주소와 내 참여자 토큰을 입력하세요. 토큰은 이 기기 안에만 저장돼요.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("서버 주소") },
                placeholder = { Text("https://duet-room.xxx.workers.dev") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("참여자 토큰 (dr_…)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                enabled = !busy && url.isNotBlank() && token.isNotBlank(),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val fixedUrl = url.trim().let {
                                if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
                            }
                            val api = DuetApi(fixedUrl, token.trim())
                            val who = api.me()
                            onConnected(api, who)
                        } catch (e: Exception) {
                            error = "연결 실패: ${e.message ?: e.javaClass.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("연결")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomsScreen(
    api: DuetApi,
    me: Participant,
    pendingRoom: MutableState<String?>,
    onOpen: (Room) -> Unit,
    onParticipants: () -> Unit,
    onLogout: () -> Unit,
) {
    val ctx = LocalContext.current
    var rooms by remember { mutableStateOf<List<Room>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }

    LaunchedEffect(refreshKey) {
        try {
            val list = api.rooms()
            rooms = list
            error = null
            list.forEach { if (Prefs.seenCount(ctx, it.id) < 0) Prefs.setSeen(ctx, it.id, it.messageCount) }
        } catch (e: Exception) {
            error = e.message
        }
    }

    // Opened from a notification: jump straight into that room.
    val wanted = pendingRoom.value
    LaunchedEffect(wanted, rooms) {
        val list = rooms
        if (wanted != null && list != null) {
            list.firstOrNull { it.id == wanted }?.let { onOpen(it) }
            pendingRoom.value = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("듀엣방")
                        Text(
                            "${me.displayName}${if (me.isAdmin) " · 관리자" else ""}",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(),
                actions = {
                    IconButton(onClick = { refreshKey++ }) { Icon(Icons.Default.Refresh, "새로고침") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "메뉴") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (me.isAdmin) {
                                DropdownMenuItem(text = { Text("참여자 관리") }, onClick = {
                                    menu = false
                                    onParticipants()
                                })
                            }
                            DropdownMenuItem(text = { Text("토큰 변경 (로그아웃)") }, onClick = {
                                menu = false
                                onLogout()
                            })
                        }
                    }
                },
            )
        },
    ) { pad ->
        Box(
            Modifier
                .padding(pad)
                .fillMaxSize(),
        ) {
            val list = rooms
            when {
                error != null && list == null -> Text(
                    "방 목록을 불러오지 못했어요.\n$error",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
                list == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                list.isEmpty() -> Text("참여 중인 방이 없어요.", Modifier.align(Alignment.Center))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.id }) { room ->
                        val seen = Prefs.seenCount(ctx, room.id)
                        val unseen = if (seen >= 0) (room.messageCount - seen).coerceAtLeast(0) else 0
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpen(room) }
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .padding(0.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            room.name.ifBlank { room.id }.take(1),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.size(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    room.name.ifBlank { room.id },
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "메시지 ${room.messageCount}개" +
                                        (room.lastActivityAt?.let { " · ${formatRelative(it)}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (unseen > 0) {
                                Surface(shape = CircleShape, color = Color(0xFFEF4444)) {
                                    Text(
                                        if (unseen > 99) "99+" else unseen.toString(),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
