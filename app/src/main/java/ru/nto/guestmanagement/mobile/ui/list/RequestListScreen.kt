package ru.nto.guestmanagement.mobile.ui.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestSummary
import ru.nto.guestmanagement.mobile.data.formatDate
import ru.nto.guestmanagement.mobile.data.formatInterval
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

private data class FilterOption(val labelRes: Int, val tag: String, val status: RequestStatus?)

private val FILTERS = listOf(
    FilterOption(R.string.filter_all, TestIds.REQUESTS_FILTER_ALL, null),
    FilterOption(R.string.filter_pending, TestIds.REQUESTS_FILTER_PENDING, RequestStatus.PENDING),
    FilterOption(R.string.filter_approved, TestIds.REQUESTS_FILTER_APPROVED, RequestStatus.APPROVED),
    FilterOption(R.string.filter_rejected, TestIds.REQUESTS_FILTER_REJECTED, RequestStatus.REJECTED),
    FilterOption(R.string.filter_cancelled, TestIds.REQUESTS_FILTER_CANCELLED, RequestStatus.CANCELLED),
)

private class ListViewModel(private val container: AppContainer) : ViewModel() {
    var items by mutableStateOf<List<RequestSummary>>(emptyList())
    var selectedFilter by mutableStateOf<RequestStatus?>(null)
    var loading by mutableStateOf(false)
    var initialError by mutableStateOf<String?>(null)
    var offline by mutableStateOf(false)
    var hasLoadedOnce by mutableStateOf(false)

    private val gate = RefreshGate()

    fun refresh(onSessionExpired: () -> Unit) {
        gate.launch(viewModelScope) {
            loading = true
            try {
                val code = container.session.current()
                if (code.isNullOrEmpty()) {
                    container.session.clear()
                    onSessionExpired()
                    return@launch
                }
                when (val result = container.api.list(code, selectedFilter)) {
                    is ApiResult.Success -> {
                        items = result.value
                        hasLoadedOnce = true
                        initialError = null
                        offline = false
                    }
                    is ApiResult.Unauthorized -> {
                        container.session.clear()
                        onSessionExpired()
                    }
                    is ApiResult.Network, is ApiResult.Failure,
                    is ApiResult.NotFound, is ApiResult.Conflict, is ApiResult.FieldErrors -> {
                        if (hasLoadedOnce) {
                            offline = true
                        } else {
                            initialError = "Не удалось загрузить заявки"
                        }
                    }
                }
            } finally {
                loading = false
            }
        }
    }

    fun selectFilter(filter: RequestStatus?, onSessionExpired: () -> Unit) {
        if (selectedFilter == filter) return
        selectedFilter = filter
        gate.cancel()
        refresh(onSessionExpired)
    }

    fun logout(onLogout: () -> Unit) {
        viewModelScope.launch {
            container.session.clear()
            onLogout()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RequestListScreen(
    container: AppContainer,
    onOpenDetails: (Long) -> Unit,
    onAddRequest: () -> Unit,
    onLogout: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val vm: ListViewModel = containerViewModel { ListViewModel(container) }

    ResumeEffect { vm.refresh(onSessionExpired) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.list_title)) })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Button(
                    onClick = onAddRequest,
                    modifier = Modifier.testTag(TestIds.REQUESTS_ADD),
                ) {
                    Text(stringResource(R.string.action_add))
                }
                OutlinedButton(
                    onClick = { vm.refresh(onSessionExpired) },
                    modifier = Modifier.testTag(TestIds.REQUESTS_REFRESH),
                ) {
                    Text(stringResource(R.string.action_refresh))
                }
                OutlinedButton(
                    onClick = { vm.logout(onLogout) },
                    modifier = Modifier.testTag(TestIds.REQUESTS_LOGOUT),
                ) {
                    Text(stringResource(R.string.action_logout))
                }
            }

            Spacer(Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                FILTERS.forEach { option ->
                    FilterChip(
                        selected = vm.selectedFilter == option.status,
                        onClick = { vm.selectFilter(option.status, onSessionExpired) },
                        label = { Text(stringResource(option.labelRes)) },
                        modifier = Modifier.testTag(option.tag),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            if (vm.offline) {
                Text(
                    text = stringResource(R.string.offline),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(TestIds.REQUESTS_OFFLINE),
                )
                Spacer(Modifier.height(8.dp))
            }

            when {
                vm.initialError != null && vm.items.isEmpty() -> {
                    Text(
                        text = vm.initialError ?: stringResource(R.string.list_error),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag(TestIds.REQUESTS_ERROR),
                    )
                }
                vm.items.isEmpty() && vm.hasLoadedOnce && !vm.loading -> {
                    Text(
                        text = stringResource(R.string.list_empty),
                        modifier = Modifier.testTag(TestIds.REQUESTS_EMPTY),
                    )
                }
                vm.items.isEmpty() && vm.loading && !vm.hasLoadedOnce -> {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(vm.items, key = { _, item -> item.id }) { index, item ->
                            RequestCard(
                                index = index,
                                item = item,
                                onClick = { onOpenDetails(item.id) },
                            )
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RequestCard(index: Int, item: RequestSummary, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestIds.requestsPos(index)),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = item.fullName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag(TestIds.REQUEST_NAME),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = formatDate(item.validFrom),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(TestIds.REQUEST_DATE),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = formatInterval(item.validFrom, item.validTo),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(TestIds.REQUEST_TIME),
                )
                Spacer(Modifier.height(8.dp))
                StatusLabel(status = item.status, tag = TestIds.REQUEST_STATUS)
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(onClick = onClick),
            )
        }
    }
}

