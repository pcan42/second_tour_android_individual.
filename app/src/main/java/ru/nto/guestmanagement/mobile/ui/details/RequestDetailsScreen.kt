package ru.nto.guestmanagement.mobile.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestDetails
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.formatDateTime
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

private class DetailsViewModel(
    private val container: AppContainer,
    private val requestId: Long,
) : ViewModel() {
    var details by mutableStateOf<RequestDetails?>(null)
    var loading by mutableStateOf(false)
    var initialError by mutableStateOf<String?>(null)
    var offline by mutableStateOf(false)
    var hasLoadedOnce by mutableStateOf(false)

    var showCancelConfirm by mutableStateOf(false)
    var cancelLoading by mutableStateOf(false)
    var cancelError by mutableStateOf<String?>(null)

    private val gate = RefreshGate()
    private var cancelInFlight = false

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
                when (val result = container.api.get(code, requestId)) {
                    is ApiResult.Success -> {
                        details = result.value
                        hasLoadedOnce = true
                        initialError = null
                        offline = false
                    }
                    is ApiResult.Unauthorized -> {
                        container.session.clear()
                        onSessionExpired()
                    }
                    is ApiResult.NotFound, is ApiResult.Network, is ApiResult.Failure,
                    is ApiResult.Conflict, is ApiResult.FieldErrors -> {
                        if (hasLoadedOnce && details != null) {
                            offline = true
                        } else {
                            initialError = "Не удалось загрузить заявку"
                        }
                    }
                }
            } finally {
                loading = false
            }
        }
    }

    fun reloadAfterConflict(onSessionExpired: () -> Unit) {
        viewModelScope.launch {
            val code = container.session.current()
            if (code.isNullOrEmpty()) {
                container.session.clear()
                onSessionExpired()
                return@launch
            }
            when (val result = container.api.get(code, requestId)) {
                is ApiResult.Success -> {
                    details = result.value
                    hasLoadedOnce = true
                    initialError = null
                    offline = false
                }
                is ApiResult.Unauthorized -> {
                    container.session.clear()
                    onSessionExpired()
                }
                else -> {
                    // keep existing details; conflict message remains
                }
            }
        }
    }

    fun confirmCancel(onSessionExpired: () -> Unit) {
        if (cancelInFlight) return
        cancelInFlight = true
        cancelLoading = true
        cancelError = null
        viewModelScope.launch {
            try {
                val code = container.session.current()
                if (code.isNullOrEmpty()) {
                    container.session.clear()
                    onSessionExpired()
                    return@launch
                }
                when (val result = container.api.cancel(code, requestId)) {
                    is ApiResult.Success -> {
                        details = result.value
                        hasLoadedOnce = true
                        initialError = null
                        offline = false
                        cancelError = null
                        showCancelConfirm = false
                    }
                    is ApiResult.Unauthorized -> {
                        container.session.clear()
                        onSessionExpired()
                    }
                    is ApiResult.Conflict -> {
                        cancelError = "Заявка уже рассмотрена"
                        showCancelConfirm = false
                        reloadAfterConflict(onSessionExpired)
                    }
                    is ApiResult.Network, is ApiResult.Failure, is ApiResult.NotFound, is ApiResult.FieldErrors -> {
                        cancelError = "Не удалось отменить заявку: нет связи"
                        showCancelConfirm = false
                    }
                }
            } finally {
                cancelLoading = false
                cancelInFlight = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestDetailsScreen(
    container: AppContainer,
    requestId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val vm: DetailsViewModel = containerViewModel { DetailsViewModel(container, requestId) }

    ResumeEffect { vm.refresh(onSessionExpired) }

    if (vm.showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { if (!vm.cancelLoading) vm.showCancelConfirm = false },
            title = { Text(stringResource(R.string.details_cancel_title)) },
            text = { Text(stringResource(R.string.details_cancel_text)) },
            confirmButton = {
                TextButton(
                    onClick = { vm.confirmCancel(onSessionExpired) },
                    enabled = !vm.cancelLoading,
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_CONFIRM),
                ) {
                    Text(stringResource(R.string.details_cancel))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { if (!vm.cancelLoading) vm.showCancelConfirm = false },
                    enabled = !vm.cancelLoading,
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_DISMISS),
                ) {
                    Text(stringResource(R.string.action_back))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.details_title)) })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.testTag(TestIds.DETAILS_BACK),
                ) {
                    Text(stringResource(R.string.action_back))
                }
                OutlinedButton(
                    onClick = { vm.refresh(onSessionExpired) },
                    modifier = Modifier.testTag(TestIds.DETAILS_REFRESH),
                ) {
                    Text(stringResource(R.string.action_refresh))
                }
            }

            Spacer(Modifier.height(8.dp))

            if (vm.offline) {
                Text(
                    text = stringResource(R.string.offline),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(TestIds.DETAILS_OFFLINE),
                )
                Spacer(Modifier.height(8.dp))
            }

            if (vm.cancelError != null) {
                Text(
                    text = vm.cancelError ?: "",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_ERROR),
                )
                Spacer(Modifier.height(8.dp))
            }

            val details = vm.details
            when {
                vm.initialError != null && details == null -> {
                    Text(
                        text = vm.initialError ?: stringResource(R.string.details_error),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag(TestIds.DETAILS_ERROR),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { vm.refresh(onSessionExpired) },
                        modifier = Modifier.testTag(TestIds.DETAILS_RETRY),
                    ) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
                details == null && vm.loading -> {
                    CircularProgressIndicator()
                }
                details != null -> {
                    if (details.status == RequestStatus.PENDING) {
                        Button(
                            onClick = { vm.showCancelConfirm = true },
                            enabled = !vm.cancelLoading,
                            modifier = Modifier.testTag(TestIds.DETAILS_CANCEL),
                        ) {
                            Text(stringResource(R.string.details_cancel))
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        DetailRow(label = stringResource(R.string.details_label_id), value = details.id.toString(), tag = TestIds.DETAILS_ID)
                        DetailRow(label = stringResource(R.string.details_label_name), value = details.fullName, tag = TestIds.DETAILS_NAME)
                        DetailRow(label = stringResource(R.string.details_label_phone), value = details.phone, tag = TestIds.DETAILS_PHONE)
                        if (!details.organization.isNullOrBlank()) {
                            DetailRow(label = stringResource(R.string.details_label_organization), value = details.organization, tag = TestIds.DETAILS_ORGANIZATION)
                        }
                        DetailRow(label = stringResource(R.string.details_label_purpose), value = details.purpose, tag = TestIds.DETAILS_PURPOSE)
                        DetailRow(label = stringResource(R.string.details_label_from), value = formatDateTime(details.validFrom), tag = TestIds.DETAILS_VALID_FROM)
                        DetailRow(label = stringResource(R.string.details_label_to), value = formatDateTime(details.validTo), tag = TestIds.DETAILS_VALID_TO)

                        Text(
                            text = stringResource(R.string.details_label_status),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        StatusLabel(status = details.status, tag = TestIds.DETAILS_STATUS)
                        Spacer(Modifier.height(10.dp))

                        DetailRow(label = stringResource(R.string.details_label_created), value = formatDateTime(details.createdAt), tag = TestIds.DETAILS_CREATED_AT)
                        DetailRow(label = stringResource(R.string.details_label_updated), value = formatDateTime(details.updatedAt), tag = TestIds.DETAILS_UPDATED_AT)

                        if (details.status == RequestStatus.REJECTED && details.comment != null) {
                            DetailRow(label = stringResource(R.string.details_label_comment), value = details.comment, tag = TestIds.DETAILS_COMMENT)
                        }

                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, tag: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(2.dp))
    Text(
        text = value,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.testTag(tag),
    )
    Spacer(Modifier.height(10.dp))
}
