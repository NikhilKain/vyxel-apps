package com.vythera.vyxelapps.store

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

private val preparationDispatcher=Dispatchers.Default.limitedParallelism(2)

/** One prepared catalogue per operation, retained outside destination composition. */
internal class PreparationCache<K, V : Any> {
    @Volatile private var entry: Pair<K, V>? = null
    private val mutex = Mutex()

    fun peek(key: K): V? = entry?.takeIf { it.first == key }?.second

    suspend fun prepare(key: K, work: suspend () -> V): V = mutex.withLock {
        peek(key) ?: withContext(preparationDispatcher) {
            work().also { result ->
                coroutineContext.ensureActive()
                entry = key to result
            }
        }
    }
}

@Composable
internal fun <K, V : Any> preparedState(
    cache: PreparationCache<K, V>, key: K, initial: V, work: suspend () -> V,
): State<V> = produceState(cache.peek(key) ?: initial, cache, key) {
    value = cache.prepare(key, work)
}
