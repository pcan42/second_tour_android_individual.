package ru.nto.guestmanagement.mobile.ui.refresh

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Защита от повторных обновлений: пока запущенное через [launch] обновление выполняется, новый запуск игнорируется
 * (возвращает `null`), второй запрос не создаётся. [cancel] прерывает текущее обновление (например, при смене фильтра).
 */
class RefreshGate {
    private var job: Job? = null

    fun launch(scope: CoroutineScope, block: suspend () -> Unit): Job? {
        if (job?.isActive == true) return null
        return scope.launch { block() }.also { launched ->
            job = launched
            launched.invokeOnCompletion {
                if (job === launched) job = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}
