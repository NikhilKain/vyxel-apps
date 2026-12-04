package com.vythera.vyxelapps.store.features

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface

import com.vythera.vyxelapps.expressive.ui.theme.glassActionFill
import com.vythera.vyxelapps.expressive.ui.theme.glassActionInk

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.AppViewModel
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.toAppItem
import com.vythera.vyxelapps.expressive.data.toGitHubRepo
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.components.AppListRow
import com.vythera.vyxelapps.expressive.ui.theme.VyxelShapeTokens

private enum class LibraryTab { Saved, Installed }

/**
 * Saved and installed, in the Expressive shell.
 *
 * The counterpart of Classic's Library tab, over exactly the same two lists — the
 * star writes to Classic's view model in both shells, and the installed list is read
 * off the device — so a favourite kept in one shell is there in the other.
 *
 * It replaces the profile page this route used to open: a cover photo, an avatar and
 * a name field, from a design neither shell uses any more, with the saved list buried
 * two thirds of the way down it. What the route was actually for was the saved list,
 * so that is what it opens now.
 */
@Composable
fun StoreSavedContent(
    viewModel: StoreViewModel,
    appViewModel: AppViewModel,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = com.vythera.vyxelapps.LocalStrings.current
    var tab by remember { mutableStateOf(LibraryTab.Saved) }

    // Re-read on arrival, so an app installed or removed while Vyxel was in the
    // background is already right by the time the list draws.
    val installed by viewModel.installedItems.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshInstalled() }

    val favourites = appViewModel.state.favourites
    val saved = remember(favourites) { favourites.map { it.toAppItem() } }

    val rows: List<AppItem> = when (tab) {
        LibraryTab.Saved -> saved
        LibraryTab.Installed -> installed
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "title") {
            com.vythera.vyxelapps.store.ReferencePageHeader("Favourites","${saved.size} saved apps",Sym.BookmarkRemove)
        }
        item(key = "tabs") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LibraryTab.entries.forEach { entry ->
                    val caption = when (entry) {
                        LibraryTab.Saved -> s.favourites
                        LibraryTab.Installed -> com.vythera.vyxelapps.i18n.t("Installed")
                    }
                    val count = when (entry) {
                        LibraryTab.Saved -> saved.size
                        LibraryTab.Installed -> installed.size
                    }
                    LibraryChip(
                        label = if (count > 0) "$caption  $count" else caption,
                        selected = entry == tab,
                        onClick = { tab = entry },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        if (rows.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = when (tab) {
                        LibraryTab.Saved -> com.vythera.vyxelapps.i18n.t(
                            "Nothing saved yet. Tap the bookmark on an app to keep it here."
                        )
                        LibraryTab.Installed -> com.vythera.vyxelapps.i18n.t(
                            "Nothing installed through Vyxel yet."
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 40.dp),
                )
            }
        }

        items(rows, key = { it.id }) { item ->
            AppListRow(
                item = item,
                onClick = { viewModel.select(item) },
                trailing = {
                    LibraryOverflow(
                        saved = tab == LibraryTab.Saved,
                        onOpen = { viewModel.open(item) },
                        onUnsave = { appViewModel.toggleFavourite(item.toGitHubRepo()) },
                        onUninstall = { viewModel.uninstall(item) },
                    )
                },
            )
        }
    }
}

@Composable
private fun LibraryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(VyxelShapeTokens.Pill)
            .glassSurface(
                if (selected) glassActionFill(MaterialTheme.colorScheme.primary)
                else MaterialTheme.colorScheme.surfaceContainerHighest, VyxelShapeTokens.Pill
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) glassActionInk(MaterialTheme.colorScheme.onPrimary)
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun LibraryOverflow(
    saved: Boolean,
    onOpen: () -> Unit,
    onUnsave: () -> Unit,
    onUninstall: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Sym.MoreVert,
                contentDescription = com.vythera.vyxelapps.i18n.t("More"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(com.vythera.vyxelapps.store.dialogContainerColor()),
            containerColor = com.vythera.vyxelapps.store.dialogContainerColor(),
        ) {
            DropdownMenuItem(
                text = { Text(com.vythera.vyxelapps.i18n.t("Open")) },
                leadingIcon = { Icon(Sym.OpenInNew, null) },
                onClick = { open = false; onOpen() },
            )
            if (saved) {
                DropdownMenuItem(
                    text = { Text(com.vythera.vyxelapps.i18n.t("Remove from Saved")) },
                    leadingIcon = { Icon(Sym.BookmarkRemove, null) },
                    onClick = { open = false; onUnsave() },
                )
            } else {
                DropdownMenuItem(
                    text = { Text(com.vythera.vyxelapps.i18n.t("Uninstall")) },
                    leadingIcon = { Icon(Sym.Delete, null) },
                    onClick = { open = false; onUninstall() },
                )
            }
        }
    }
}
