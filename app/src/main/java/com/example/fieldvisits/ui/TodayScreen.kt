package com.example.fieldvisits.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.fieldvisits.data.SyncState
import com.example.fieldvisits.data.Visit
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("h:mm a").withZone(ZoneId.systemDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(viewModel: TodayViewModel, onLogVisit: () -> Unit) {
    val visits by viewModel.visits.collectAsStateWithLifecycle()
    val online by viewModel.connectivity.online.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Today's visits") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onLogVisit,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Log visit") },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SignalToggle(hasSignal = online, onChange = viewModel::setSignal)
            val list = visits
            when {
                list == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                list.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text("No visits logged today", style = MaterialTheme.typography.bodyLarge)
                }
                else -> {
                    val waiting = list.count { it.syncState == SyncState.PENDING || it.syncState == SyncState.FAILED }
                    val rejected = list.count { it.syncState == SyncState.REJECTED }
                    SummaryRow(total = list.size, waiting = waiting, rejected = rejected, onSyncNow = viewModel::syncNow)
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(list, key = { it.id }) { VisitCard(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignalToggle(hasSignal: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Simulate no signal", fontWeight = FontWeight.Medium)
            Text("Demo switch: makes the fake server unreachable", style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = !hasSignal, onCheckedChange = { onChange(!it) })
    }
}

@Composable
private fun SummaryRow(total: Int, waiting: Int, rejected: Int, onSyncNow: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val noun = if (total == 1) "visit" else "visits"
        val status = buildList {
            if (waiting > 0) add("$waiting waiting to sync")
            if (rejected > 0) add("$rejected rejected")
            if (isEmpty()) add("all synced")
        }.joinToString(" · ")
        val text = "$total $noun · $status"
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        TextButton(onClick = onSyncNow, enabled = waiting > 0) { Text("Sync now") }
    }
}

@Composable
private fun VisitCard(visit: Visit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            if (visit.photoPath != null) {
                AsyncImage(
                    model = File(visit.photoPath),
                    contentDescription = "Shop front photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        visit.shopName,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(timeFormat.format(Instant.ofEpochMilli(visit.createdAt)), style = MaterialTheme.typography.labelMedium)
                }
                Text(visit.outcome.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (visit.note.isNotBlank()) {
                    Text(visit.note, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.padding(top = 6.dp))
                SyncBadge(visit)
            }
        }
    }
}

@Composable
private fun SyncBadge(visit: Visit) {
    val (label, container, content) = when (visit.syncState) {
        SyncState.SYNCED -> Triple("Synced", Color(0xFFC8E6C9), Color(0xFF1B5E20))
        SyncState.PENDING -> Triple("Waiting to sync", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        SyncState.REJECTED -> Triple(
            "Rejected: ${visit.lastError ?: "refused by server"}",
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.onError,
        )
        SyncState.FAILED -> Triple(
            "Sync failed (try ${visit.attempts}) · will retry",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    Text(
        label,
        Modifier.clip(RoundedCornerShape(50)).background(container).padding(horizontal = 10.dp, vertical = 3.dp),
        color = content,
        style = MaterialTheme.typography.labelMedium,
    )
}
