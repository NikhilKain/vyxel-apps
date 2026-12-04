package com.vythera.vyxelapps.store.features

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.expressive.ui.theme.glassControl

import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

@Composable
internal fun SearchField(query: String,onQueryChange: (String)->Unit,onClear: ()->Unit,focusRequester: FocusRequester,placeholder: String?=null,modifier: Modifier=Modifier) {
    OutlinedTextField(query,onQueryChange,modifier.fillMaxWidth().glassControl(MaterialTheme.shapes.large).focusRequester(focusRequester),singleLine=true,
        placeholder={Text(placeholder ?: "Search")},shape=MaterialTheme.shapes.large,
        trailingIcon={if(query.isNotEmpty()) IconButton(onClick=onClear) {Icon(Sym.Close,"Clear search")}})
}
