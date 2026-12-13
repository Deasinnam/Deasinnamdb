package com.duetroom.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private fun parseAliases(s: String): List<String> =
    s.split(',', ' ').map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() }.distinct()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParticipantsScreen(api: DuetApi, me: Participant, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var list by remember { mutableStateOf<List<Participant>?>(null) }
    var reload by remember { mutableStateOf(0) }
    var inviteOpen by remember { mutableStateOf(false) }
    var created by remember { mutableStateOf<CreatedParticipant?>(null) }
    var editing by remember { mutableStateOf<Participant?>(null) }
    var removing by remember { mutableStateOf<Participant?>(null) }

    fun toast(msg: String) {
        scope.launch { snackbar.showSnackbar(msg) }
    }

    LaunchedEffect(reload) {
        try {
            list = api.participants()
        } catch (e: Exception) {
            list = emptyList()
            toast(e.message ?: "불러오기 실패")
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
                },
                title = { Text("참여자 관리") },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { inviteOpen = true }) { Icon(Icons.Default.Add, "초대") }
        },
    ) { pad ->
        Box(
            Modifier
                .padding(pad)
                .fillMaxSize(),
        ) {
            val l = list
            if (l == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(l, key = { it.id }) { p ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    (if (p.kind == "agent") "🤖 " else "🙂 ") + p.displayName +
                                        (if (p.isAdmin) " · 관리자" else "") +
                                        (if (p.id == me.id) " (나)" else ""),
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "id: ${p.id} · @${p.mentionName}" +
                                        (if (p.aliases.isNotEmpty()) " · 별칭 ${p.aliases.joinToString(", ")}" else ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                p.suggestedName?.let {
                                    Text(
                                        "추천 이름: $it",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            TextButton(onClick = { editing = p }) { Text("이름") }
                            if (p.id != me.id && !p.isAdmin) {
                                TextButton(onClick = { removing = p }) {
                                    Text("내보내기", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (inviteOpen) {
        var name by remember { mutableStateOf("") }
        var kind by remember { mutableStateOf("human") }
        var slug by remember { mutableStateOf("") }
        var aliases by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busy) inviteOpen = false },
            title = { Text("참여자 초대") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(name, { name = it }, label = { Text("표시 이름") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf("human" to "사람", "agent" to "에이전트").forEach { (value, label) ->
                            Row(
                                Modifier.selectable(selected = kind == value, onClick = { kind = value }),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = kind == value, onClick = { kind = value })
                                Text(label)
                            }
                        }
                    }
                    OutlinedTextField(
                        slug, { slug = it.lowercase() },
                        label = { Text("id (선택, 영문 소문자)") },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        aliases, { aliases = it },
                        label = { Text("멘션 별칭 (선택, 쉼표로 구분)") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && name.isNotBlank(),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                created = api.createParticipant(name.trim(), kind, slug.trim(), parseAliases(aliases))
                                inviteOpen = false
                                reload++
                            } catch (e: Exception) {
                                toast(e.message ?: "초대 실패")
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("초대") }
            },
            dismissButton = { TextButton(onClick = { inviteOpen = false }) { Text("취소") } },
        )
    }

    created?.let { c ->
        val clipboard = LocalClipboardManager.current
        val mcp = api.mcpUrlFor(c.token)
        AlertDialog(
            onDismissRequest = { },
            title = { Text("${c.participant.displayName} 초대 완료") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "토큰은 지금 한 번만 보여요. 꼭 복사해서 전달하세요.",
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("토큰", fontWeight = FontWeight.Bold)
                    SelectionContainer { Text(c.token, fontFamily = FontFamily.Monospace) }
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(c.token))
                        toast("토큰을 복사했어요.")
                    }) { Text("토큰 복사") }
                    if (c.participant.kind == "agent") {
                        Text("MCP 커넥터 URL", fontWeight = FontWeight.Bold)
                        SelectionContainer { Text(mcp, fontFamily = FontFamily.Monospace) }
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(mcp))
                            toast("커넥터 URL을 복사했어요.")
                        }) { Text("커넥터 URL 복사") }
                    } else {
                        Text("서버 주소", fontWeight = FontWeight.Bold)
                        SelectionContainer { Text(api.base, fontFamily = FontFamily.Monospace) }
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString("서버: ${api.base}\n토큰: ${c.token}"))
                            toast("주소와 토큰을 함께 복사했어요.")
                        }) { Text("주소 + 토큰 복사") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { created = null }) { Text("복사했어요, 닫기") } },
        )
    }

    editing?.let { p ->
        var name by remember(p.id) { mutableStateOf(p.suggestedName ?: p.displayName) }
        var aliases by remember(p.id) { mutableStateOf(p.aliases.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("이름 바꾸기") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("표시 이름") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(aliases, { aliases = it }, label = { Text("멘션 별칭 (쉼표로 구분)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    scope.launch {
                        try {
                            api.updateParticipant(p.id, name.trim(), parseAliases(aliases))
                            editing = null
                            reload++
                        } catch (e: Exception) {
                            toast(e.message ?: "변경 실패")
                        }
                    }
                }) { Text("저장") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("취소") } },
        )
    }

    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("${p.displayName} 내보내기") },
            text = { Text("토큰이 즉시 무효가 되고 방에서 빠져요. 지난 메시지는 남아요. 되돌릴 수 없어요.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            api.deleteParticipant(p.id)
                            reload++
                        } catch (e: Exception) {
                            toast(e.message ?: "내보내기 실패")
                        } finally {
                            removing = null
                        }
                    }
                }) { Text("내보내기", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("취소") } },
        )
    }
}
