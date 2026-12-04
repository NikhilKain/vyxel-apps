package com.vythera.vyxelapps.store

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** Shared native Expressive indicator, including the drag-to-refresh transition. */
@Composable
fun ExpressiveRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    // Source hydration also sets loading. Only a user's pull belongs over the header.
    var pulledByUser by remember {mutableStateOf(false)}
    LaunchedEffect(isRefreshing) {if(!isRefreshing) pulledByUser=false}
    val showRefresh=isRefreshing && pulledByUser
    PullToRefreshBox(
        isRefreshing = showRefresh,
        onRefresh = {pulledByUser=true;onRefresh()},
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = state,
                isRefreshing = showRefresh,
                // Three quarters of the stock size: the full one crowded the page header.
                modifier = Modifier.align(Alignment.TopCenter).graphicsLayer { scaleX = .74f; scaleY = .74f },
            )
        },
        content = content,
    )
}
