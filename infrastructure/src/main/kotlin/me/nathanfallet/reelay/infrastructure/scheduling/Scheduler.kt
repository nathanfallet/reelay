package me.nathanfallet.reelay.infrastructure.scheduling

import kotlinx.coroutines.*
import org.slf4j.LoggerFactory
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The heartbeat of the worker: every [interval], runs each step (queue due publications, due metric
 * snapshots, comment polls, token refreshes…). The database holds every due time, so a restart loses
 * nothing: the next tick picks up whatever came due meanwhile. A failing step is logged and does not
 * stop the others.
 */
class Scheduler(
    private val steps: Map<String, suspend () -> Unit>,
    private val interval: Duration = 30.seconds,
) {

    private val logger = LoggerFactory.getLogger(Scheduler::class.java)

    fun start(scope: CoroutineScope): Job = scope.launch(Dispatchers.IO + CoroutineName("reelay-scheduler")) {
        while (isActive) {
            tick()
            delay(interval)
        }
    }

    suspend fun tick() {
        steps.forEach { (name, step) ->
            try {
                step()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error("[scheduler] step {} failed", name, e)
            }
        }
    }

}
