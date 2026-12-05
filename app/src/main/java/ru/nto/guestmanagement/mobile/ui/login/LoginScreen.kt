package ru.nto.guestmanagement.mobile.ui.login

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel

private val CODE_REGEX = Regex("^[A-Za-z0-9]{4}$")

private class LoginViewModel(private val container: AppContainer) : ViewModel() {
    var code by mutableStateOf("")
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var ready by mutableStateOf(false)
    private var submitting = false
    private var checked = false

    fun onCodeChange(value: String) {
        code = value
        error = null
    }

    fun checkSaved(onLoggedIn: () -> Unit) {
        if (checked) return
        checked = true
        viewModelScope.launch {
            val saved = container.session.current()
            if (!saved.isNullOrEmpty()) {
                onLoggedIn()
            } else {
                ready = true
            }
        }
    }

    fun submit(onLoggedIn: () -> Unit) {
        if (submitting) return
        val currentCode = code
        if (!CODE_REGEX.matches(currentCode)) return
        submitting = true
        loading = true
        error = null
        viewModelScope.launch {
            try {
                when (container.api.auth(currentCode)) {
                    is ApiResult.Success -> {
                        container.session.save(currentCode)
                        onLoggedIn()
                    }
                    is ApiResult.Unauthorized -> {
                        error = "Неверный код"
                    }
                    is ApiResult.Network -> {
                        error = "Нет связи с сервером. Попробуйте ещё раз"
                    }
                    is ApiResult.NotFound,
                    is ApiResult.Conflict,
                    is ApiResult.FieldErrors,
                    is ApiResult.Failure -> {
                        error = "Не удалось войти. Попробуйте ещё раз"
                    }
                }
            } finally {
                loading = false
                submitting = false
            }
        }
    }
}

@Composable
fun LoginScreen(container: AppContainer, sessionExpired: Boolean, onLoggedIn: () -> Unit) {
    val vm: LoginViewModel = containerViewModel { LoginViewModel(container) }

    LaunchedEffect(Unit) {
        vm.checkSaved(onLoggedIn)
    }

    if (!vm.ready) return

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .imePadding(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.login_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = vm.code,
            onValueChange = vm::onCodeChange,
            label = { Text(stringResource(R.string.login_code_label)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TestIds.AUTH_CODE),
        )

        if (sessionExpired) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.login_session_expired),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(TestIds.AUTH_SESSION_EXPIRED),
            )
        }

        if (vm.error != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = vm.error ?: "",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(TestIds.AUTH_ERROR),
            )
        }

        Spacer(Modifier.height(20.dp))

        Button(
            onClick = { vm.submit(onLoggedIn) },
            enabled = CODE_REGEX.matches(vm.code) && !vm.loading,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TestIds.AUTH_SUBMIT),
        ) {
            Text(stringResource(R.string.login_submit))
        }

        if (vm.loading) {
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(
                modifier = Modifier
                    .size(32.dp)
                    .testTag(TestIds.AUTH_LOADING),
            )
        }
    }
}
