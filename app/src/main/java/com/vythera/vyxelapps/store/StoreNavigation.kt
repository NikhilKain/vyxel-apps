package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.i18n.t
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.ui.components.FloatingNavEntry
import com.vythera.vyxelapps.expressive.ui.components.VyxelFloatingNav
import com.vythera.vyxelapps.expressive.ui.theme.opaqueSurfaceColor

/** The original Vyxel dock, with the new store destinations. */
@Composable
fun StoreNavigation(selected: String, updates: Boolean, onSelect: (String) -> Unit, modifier: Modifier=Modifier,
    glassEnabled: Boolean=true,edgeIntensity: Float=1f) {
    if(yomiActive) {
        // Yomi: a floating pill with every tab labelled and a soft lens on the chosen one.
        YomiDock(
            entries=listOf(
                YomiDockEntry("Today",Icons.Rounded.Home,t("Today")),
                YomiDockEntry("Explore",Icons.Rounded.Explore,t("Explore")),
                YomiDockEntry("Activity",Icons.Rounded.DynamicFeed,t("Activity")),
                YomiDockEntry("Library",Icons.Rounded.Apps,t("Library"),badge=updates),
                YomiDockEntry("Settings",Icons.Rounded.Settings,t("Settings")),
            ),
            selectedKey=if(selected=="Search") "Explore" else selected,
            onSelect=onSelect,
            modifier=modifier.padding(start=12.dp,end=12.dp,bottom=14.dp,top=8.dp),
        )
        return
    }
    VyxelFloatingNav(
        entries=listOf(
            FloatingNavEntry("Today",Icons.Rounded.Home,t("Today")),
            FloatingNavEntry("Explore",Icons.Rounded.Explore,t("Explore")),
            FloatingNavEntry("Activity",Icons.Rounded.DynamicFeed,t("Activity")),
            FloatingNavEntry("Library",Icons.Rounded.Apps,t("Library"),badge=updates),
            FloatingNavEntry("Settings",Icons.Rounded.Settings,t("Settings")),
        ),
        selectedKey=if(selected=="Search") "Explore" else selected,
        onSelect=onSelect,
        modifier=modifier.padding(horizontal=12.dp,vertical=10.dp),
        glassEnabled=glassEnabled,edgeIntensity=edgeIntensity,
        containerColor=androidx.compose.material3.MaterialTheme.colorScheme.let {opaqueSurfaceColor(it.surfaceContainerHigh,it.background)},
        glassTint=if(LocalStoreStyle.current.floating) androidx.compose.ui.graphics.Color.Transparent
            else androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha=if(LocalStoreStyle.current.dark) .28f else .42f),
    )
}
