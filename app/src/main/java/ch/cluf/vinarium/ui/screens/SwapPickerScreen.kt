package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.BottleFilter
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.components.BottleCard
import ch.cluf.vinarium.ui.components.ConfirmDialog
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SwapPickerScreen(container: AppContainer, nav: AppNav, bottleId: Long) {
    val repository = container.repository
    val scope = rememberCoroutineScope()

    var bottle by remember { mutableStateOf<BottleDetail?>(null) }
    var candidates by remember { mutableStateOf<List<BottleDetail>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<BottleDetail?>(null) }

    val swappedMsg = stringResource(R.string.message_bottle_swapped)
    val genericError = stringResource(R.string.error_generic)

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            repository.getBottleDetail(bottleId) to repository
                .listBottles(BottleFilter(status = BottleStatus.IN_STORAGE))
                .filter { it.bottleId != bottleId }
        }
        bottle = result.first
        candidates = result.second
        loaded = true
    }

    SecondaryScaffold(
        title = stringResource(R.string.swap_picker_title),
        onBack = { nav.pop() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                !loaded -> LoadingState()
                else -> {
                    val current = bottle
                    if (current != null) {
                        Text(
                            text = current.wineName + " · " + current.year,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.inventory_search_hint)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    val filtered = if (query.isBlank()) {
                        candidates
                    } else {
                        val q = query.trim().lowercase()
                        candidates.filter {
                            it.wineName.lowercase().contains(q) ||
                                it.producerName.lowercase().contains(q) ||
                                it.year.toString().contains(q)
                        }
                    }
                    if (filtered.isEmpty()) {
                        EmptyState(
                            title = stringResource(R.string.swap_empty),
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(filtered, key = { it.bottleId }) { detail ->
                                BottleCard(
                                    detail = detail,
                                    onClick = { target = detail },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val confirmTarget = target
    if (confirmTarget != null) {
        ConfirmDialog(
            title = stringResource(R.string.swap_confirm_title),
            message = stringResource(
                R.string.swap_confirm_body,
                "${confirmTarget.wineName} (${confirmTarget.year})",
            ),
            confirmLabel = stringResource(R.string.bottle_swap_action),
            onConfirm = {
                target = null
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            repository.swapBottles(bottleId, confirmTarget.bottleId)
                        }
                    }
                    result.onSuccess {
                        nav.showMessage(swappedMsg)
                        nav.pop()
                    }.onFailure {
                        nav.showMessage(it.message ?: genericError)
                    }
                }
            },
            onDismiss = { target = null },
        )
    }
}
