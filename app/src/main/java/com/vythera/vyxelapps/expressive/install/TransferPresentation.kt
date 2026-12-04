package com.vythera.vyxelapps.expressive.install

import com.vythera.vyxelapps.expressive.data.model.AppItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** In-memory transfer bookkeeping, separate from Android/filesystem operations. */
internal class TransferLedger {
    private val mutableStates=MutableStateFlow<Map<String,DownloadState>>(emptyMap())
    val states=mutableStates.asStateFlow()
    private val mutableItems=MutableStateFlow<Map<String,AppItem>>(emptyMap())
    val items=mutableItems.asStateFlow()
    private val hidden=MutableStateFlow<Set<String>>(emptySet())
    val dismissed=hidden.asStateFlow()

    fun setState(id: String,state: DownloadState) {
        if(state.isActiveTransfer()) hidden.update {it-id}
        mutableStates.update {it+(id to state)}
    }
    fun clear(id: String) {mutableStates.update {it-id};hidden.update {it-id}}
    fun track(item: AppItem) {
        hidden.update {it-item.id}
        val light=item.copy(description="",screenshots=emptyList(),changelog=null)
        mutableItems.update {current ->
            val next=(current-item.id+(item.id to light)).toMutableMap()
            while(next.size>80) {
                val oldest=next.keys.firstOrNull {it!=item.id && states.value[it]?.isActiveTransfer()!=true} ?: break
                next.remove(oldest)
            }
            next
        }
    }
    /** Only dismiss UI results: files and busy jobs are untouched. */
    fun dismissFinished() {
        val finished=states.value.filterValues {!it.isActiveTransfer()}.keys
        hidden.update {it+finished}
    }
}

internal fun DownloadState.isActiveTransfer(): Boolean =
    this==DownloadState.Connecting || this is DownloadState.Downloading || this==DownloadState.Installing

internal fun DownloadState.canCancelTransfer(): Boolean =
    this==DownloadState.Connecting || this is DownloadState.Downloading

internal fun transferOrder(state: DownloadState): Int = when {
    state.isActiveTransfer() -> 0
    state is DownloadState.Failed -> 1
    else -> 2
}
