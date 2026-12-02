package com.triango.mualiy.larp.arm.core.job

import com.triango.mualiy.larp.arm.core.model.JobState
import com.triango.mualiy.larp.arm.core.model.JobStep
import com.triango.mualiy.larp.arm.core.model.StepState
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes a list of named steps while publishing live progress.
 *
 * Every mutating flow (transfer, backup, restore, uninstall) goes through this
 * so the UI can show the same stepper + log component everywhere and the user
 * can see exactly which shell command is running.
 */
class JobRunner(private val scope: CoroutineScope) {

    private val _state = MutableStateFlow<JobState?>(null)
    val state: StateFlow<JobState?> = _state.asStateFlow()

    private val cancelled = AtomicBoolean(false)

    val isBusy: Boolean get() = _state.value?.running == true

    fun cancel() {
        cancelled.set(true)
    }

    fun clear() {
        if (_state.value?.running != true) _state.value = null
    }

    /**
     * @param steps ordered labels; [body] receives a [Session] to advance them.
     */
    fun run(
        title: String,
        subtitle: String,
        steps: List<String>,
        body: suspend Session.() -> String,
    ) {
        if (isBusy) return
        cancelled.set(false)
        val initial = JobState(
            id = System.currentTimeMillis().toString(),
            title = title,
            subtitle = subtitle,
            running = true,
            steps = steps.map { JobStep(it) },
        )
        _state.value = initial
        scope.launch {
            val session = Session { index, detail ->
                val current = _state.value ?: return@Session
                _state.value = current.copy(
                    steps = current.steps.mapIndexed { i, step ->
                        when {
                            i < index -> step.copy(state = StepState.Done)
                            i == index -> step.copy(state = StepState.Running, detail = detail)
                            else -> step
                        }
                    },
                )
            }
            try {
                val summary = session.body()
                finish(success = true, message = summary)
            } catch (c: CancellationException) {
                finish(success = false, message = "İşlem iptal edildi")
            } catch (t: Throwable) {
                session.log("HATA: ${t.message ?: t::class.java.simpleName}")
                finish(success = false, message = t.message ?: "Bilinmeyen hata")
            }
        }
    }

    private fun finish(success: Boolean, message: String) {
        val current = _state.value ?: return
        _state.value = current.copy(
            running = false,
            finished = true,
            success = success,
            error = if (success) null else message,
            steps = current.steps.map {
                when {
                    it.state == StepState.Running && success -> it.copy(state = StepState.Done)
                    it.state == StepState.Running -> it.copy(state = StepState.Failed, detail = message)
                    else -> it
                }
            },
        )
    }

    inner class Session(private val advance: (Int, String) -> Unit) {

        fun log(line: String) {
            val current = _state.value ?: return
            _state.value = current.copy(log = (current.log + line).takeLast(400))
        }

        fun step(index: Int, detail: String = "") {
            advance(index, detail)
            checkCancelled()
        }

        fun skip(index: Int) {
            val current = _state.value ?: return
            _state.value = current.copy(
                steps = current.steps.mapIndexed { i, s ->
                    if (i == index) s.copy(state = StepState.Skipped) else s
                },
            )
        }

        fun fail(message: String): Nothing = throw JobFailure(message)

        fun checkCancelled() {
            if (cancelled.get()) throw CancellationException("cancelled")
        }
    }
}

class JobFailure(message: String) : Exception(message)
