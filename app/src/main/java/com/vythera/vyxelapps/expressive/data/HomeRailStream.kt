package com.vythera.vyxelapps.expressive.data

import com.vythera.vyxelapps.expressive.data.model.AppRail
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.runningFold

/** Conflate complete snapshots, never individual sources: no rail is dropped. */
internal fun Flow<AppRail>.homeRailSnapshots(): Flow<Map<SourceId,AppRail>> =
    runningFold(emptyMap<SourceId,AppRail>()) { rails, rail ->
        rails + ((rail.source ?: SourceId.WinGet) to rail)
    }.drop(1).conflate()
