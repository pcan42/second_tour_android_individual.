package ru.nto.guestmanagement.mobile.ui.form

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import ru.nto.guestmanagement.mobile.data.CreateRequestBody
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.temporal.ChronoField
import java.util.Locale

private val DATE_IN: DateTimeFormatter = DateTimeFormatterBuilder()
    .appendPattern("dd.MM.uuuu")
    .parseDefaulting(ChronoField.ERA, 1)
    .toFormatter(Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

private val TIME_IN: DateTimeFormatter = DateTimeFormatterBuilder()
    .appendPattern("HH:mm")
    .parseDefaulting(ChronoField.SECOND_OF_MINUTE, 0)
    .toFormatter(Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

private fun parseDateOrNull(value: String): LocalDate? = try {
    LocalDate.parse(value, DATE_IN)
} catch (_: Exception) {
    null
}

private fun parseTimeOrNull(value: String): LocalTime? = try {
    if (!Regex("^\\d{2}:\\d{2}$").matches(value)) return null
    LocalTime.parse(value, TIME_IN)
} catch (_: Exception) {
    null
}

private data class FormErrors(
    val fullName: String? = null,
    val phone: String? = null,
    val organization: String? = null,
    val purpose: String? = null,
    val date: String? = null,
    val validFrom: String? = null,
    val validTo: String? = null,
)

private class FormViewModel(private val container: AppContainer) : ViewModel() {
    var fullName by mutableStateOf("")
    var phone by mutableStateOf("")
    var organization by mutableStateOf("")
    var purpose by mutableStateOf("")
    var date by mutableStateOf("")
    var timeFrom by mutableStateOf("")
    var timeTo by mutableStateOf("")

    var loading by mutableStateOf(false)
    var attemptedSubmit by mutableStateOf(false)
    var commonError by mutableStateOf<String?>(null)
    var errors by mutableStateOf(FormErrors())
    var serverFieldErrors by mutableStateOf<Map<String, String>>(emptyMap())

    private var submitting = false

    fun onFullName(v: String) { fullName = v; clearServer("fullName"); if (attemptedSubmit) validate() }
    fun onPhone(v: String) { phone = v; clearServer("phone"); if (attemptedSubmit) validate() }
    fun onOrganization(v: String) { organization = v; clearServer("organization"); if (attemptedSubmit) validate() }
    fun onPurpose(v: String) { purpose = v; clearServer("purpose"); if (attemptedSubmit) validate() }
    fun onDate(v: String) { date = v; if (attemptedSubmit) validate() }
    fun onTimeFrom(v: String) { timeFrom = v; clearServer("validFrom"); if (attemptedSubmit) validate() }
    fun onTimeTo(v: String) { timeTo = v; clearServer("validTo"); if (attemptedSubmit) validate() }

    private fun clearServer(field: String) {
        if (serverFieldErrors.containsKey(field)) {
            serverFieldErrors = serverFieldErrors - field
        }
    }

    private fun validate(): Boolean {
        val fn = fullName.trim()
        val ph = phone.trim()
        val org = organization.trim()
        val pur = purpose.trim()
        val dt = date.trim()
        val tf = timeFrom.trim()
        val tt = timeTo.trim()

        val fullNameErr = if (fn.length < 5 || fn.length > 150) "ФИО должно содержать от 5 до 150 символов" else null
        val phoneErr = if (!Regex("^\\+7\\d{10}$").matches(ph)) "Укажите телефон в формате +7XXXXXXXXXX" else null
        val orgErr = if (org.length > 150) "Организация — не более 150 символов" else null
        val purposeErr = if (pur.length < 5 || pur.length > 200) "Цель должна содержать от 5 до 200 символов" else null

        val parsedDate = parseDateOrNull(dt)
        val dateErr = if (parsedDate == null) "Введите существующую дату в формате ДД.ММ.ГГГГ" else null

        val parsedFrom = parseTimeOrNull(tf)
        val parsedTo = parseTimeOrNull(tt)

        val fromErr = when {
            parsedFrom == null -> "Введите время начала в формате ЧЧ:ММ"
            parsedDate != null -> {
                val fromDt = LocalDateTime.of(parsedDate, parsedFrom)
                if (fromDt.isBefore(container.timeProvider.now())) "Начало не может быть раньше текущего времени" else null
            }
            else -> null
        }

        val toErr = when {
            parsedTo == null -> "Введите время окончания в формате ЧЧ:ММ"
            parsedDate != null && parsedFrom != null -> {
                val fromDt = LocalDateTime.of(parsedDate, parsedFrom)
                val toDt = LocalDateTime.of(parsedDate, parsedTo)
                if (!toDt.isAfter(fromDt)) "Окончание должно быть позже начала" else null
            }
            else -> null
        }

        errors = FormErrors(
            fullName = fullNameErr,
            phone = phoneErr,
            organization = orgErr,
            purpose = purposeErr,
            date = dateErr,
            validFrom = fromErr,
            validTo = toErr,
        )
        return listOf(fullNameErr, phoneErr, orgErr, purposeErr, dateErr, fromErr, toErr).all { it == null }
    }

    fun submit(onCreated: () -> Unit, onSessionExpired: () -> Unit) {
        if (submitting) return
        attemptedSubmit = true
        commonError = null
        val ok = validate()
        if (!ok) return

        submitting = true
        loading = true
        viewModelScope.launch {
            try {
                val sessionCode = container.session.current()
                if (sessionCode.isNullOrEmpty()) {
                    container.session.clear()
                    onSessionExpired()
                    return@launch
                }
                val d = parseDateOrNull(date.trim())!!
                val from = parseTimeOrNull(timeFrom.trim())!!
                val to = parseTimeOrNull(timeTo.trim())!!
                val body = CreateRequestBody(
                    fullName = fullName.trim(),
                    phone = phone.trim(),
                    organization = organization.trim().ifEmpty { null },
                    purpose = purpose.trim(),
                    validFrom = LocalDateTime.of(d, from).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)),
                    validTo = LocalDateTime.of(d, to).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)),
                )
                when (val result = container.api.create(sessionCode, body)) {
                    is ApiResult.Success -> onCreated()
                    is ApiResult.Unauthorized -> {
                        container.session.clear()
                        onSessionExpired()
                    }
                    is ApiResult.FieldErrors -> {
                        serverFieldErrors = result.errors
                    }
                    is ApiResult.Conflict -> {
                        commonError = "На это время уже есть заявка для указанного телефона"
                    }
                    is ApiResult.Network, is ApiResult.Failure, is ApiResult.NotFound -> {
                        commonError = "Не удалось отправить заявку. Проверьте соединение и повторите попытку"
                    }
                }
            } finally {
                loading = false
                submitting = false
            }
        }
    }

    fun shownError(field: String, client: String?): String? {
        val server = serverFieldErrors[field]
        return client ?: server
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestFormScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCreated: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val vm: FormViewModel = containerViewModel { FormViewModel(container) }
    val scroll = rememberScrollState()

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.form_title)) })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(scroll)
                .padding(16.dp)
        ) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.testTag(TestIds.FORM_BACK),
            ) {
                Text(stringResource(R.string.action_back))
            }

            Spacer(Modifier.height(12.dp))

            FormField(
                value = vm.fullName,
                onValueChange = vm::onFullName,
                label = stringResource(R.string.form_full_name),
                tag = TestIds.FORM_FULL_NAME,
                error = vm.shownError("fullName", vm.errors.fullName),
                errorTag = TestIds.FORM_ERROR_FULL_NAME,
            )
            FormField(
                value = vm.phone,
                onValueChange = vm::onPhone,
                label = stringResource(R.string.form_phone),
                tag = TestIds.FORM_PHONE,
                error = vm.shownError("phone", vm.errors.phone),
                errorTag = TestIds.FORM_ERROR_PHONE,
            )
            FormField(
                value = vm.organization,
                onValueChange = vm::onOrganization,
                label = stringResource(R.string.form_organization),
                tag = TestIds.FORM_ORGANIZATION,
                error = vm.shownError("organization", vm.errors.organization),
                errorTag = TestIds.FORM_ERROR_ORGANIZATION,
            )
            FormField(
                value = vm.purpose,
                onValueChange = vm::onPurpose,
                label = stringResource(R.string.form_purpose),
                tag = TestIds.FORM_PURPOSE,
                error = vm.shownError("purpose", vm.errors.purpose),
                errorTag = TestIds.FORM_ERROR_PURPOSE,
                minLines = 2,
            )
            FormField(
                value = vm.date,
                onValueChange = vm::onDate,
                label = stringResource(R.string.form_date),
                tag = TestIds.FORM_DATE,
                error = vm.errors.date,
                errorTag = TestIds.FORM_ERROR_DATE,
            )
            FormField(
                value = vm.timeFrom,
                onValueChange = vm::onTimeFrom,
                label = stringResource(R.string.form_time_from),
                tag = TestIds.FORM_TIME_FROM,
                error = vm.shownError("validFrom", vm.errors.validFrom),
                errorTag = TestIds.FORM_ERROR_VALID_FROM,
            )
            FormField(
                value = vm.timeTo,
                onValueChange = vm::onTimeTo,
                label = stringResource(R.string.form_time_to),
                tag = TestIds.FORM_TIME_TO,
                error = vm.shownError("validTo", vm.errors.validTo),
                errorTag = TestIds.FORM_ERROR_VALID_TO,
            )

            if (vm.commonError != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = vm.commonError ?: "",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(TestIds.FORM_ERROR_COMMON),
                )
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = { vm.submit(onCreated, onSessionExpired) },
                enabled = !vm.loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_SUBMIT),
            ) {
                Text(stringResource(R.string.form_submit))
            }

            if (vm.loading) {
                Spacer(Modifier.height(12.dp))
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(32.dp)
                        .testTag(TestIds.FORM_LOADING),
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    tag: String,
    error: String?,
    errorTag: String,
    minLines: Int = 1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
        singleLine = minLines == 1,
        minLines = minLines,
        isError = error != null,
    )
    if (error != null) {
        Text(
            text = error,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .padding(start = 16.dp, top = 4.dp)
                .testTag(errorTag),
        )
    }
    Spacer(Modifier.height(10.dp))
}
