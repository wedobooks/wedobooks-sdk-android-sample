package io.wedobooks.sdk.library.wedobookssdksampleapp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog.PlayerEvent
import io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog.PlayerEventLog
import io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog.PlayerEventSource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

private fun PlayerEvent.asLine() = "${timeFormat.format(Date(timeMs))} ${source.tag} $message"

@Composable
internal fun PlayerEventConsole(modifier: Modifier = Modifier) {
    val events by PlayerEventLog.events.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(events.lastOrNull()?.id, expanded) {
        if (expanded && events.isNotEmpty()) listState.scrollToItem(events.lastIndex)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = "${if (expanded) "▼" else "▲"} Player events (${events.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                enabled = events.isNotEmpty(),
                onClick = {
                    clipboard.setText(AnnotatedString(events.joinToString("\n") { it.asLine() }))
                },
            ) { Text("Copy") }
            TextButton(enabled = events.isNotEmpty(), onClick = PlayerEventLog::clear) { Text("Clear") }
        }
        if (expanded) {
            SelectionContainer {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .testTag("player_event_console")
                        .padding(horizontal = 12.dp),
                    state = listState,
                ) {
                    items(events, key = { it.id }) { event -> EventLine(event) }
                }
            }
        }
    }
}

@Composable
private fun EventLine(event: PlayerEvent) {
    val sourceColor = when (event.source) {
        PlayerEventSource.Headless -> MaterialTheme.colorScheme.primary
        PlayerEventSource.Wdb -> MaterialTheme.colorScheme.tertiary
        PlayerEventSource.Sdk -> MaterialTheme.colorScheme.error
    }
    Text(
        text = buildAnnotatedString {
            append(timeFormat.format(Date(event.timeMs)))
            append(' ')
            withStyle(SpanStyle(color = sourceColor, fontWeight = FontWeight.Bold)) {
                append(event.source.tag)
            }
            append(' ')
            append(event.message)
        },
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
