package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.i18n.t
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.ui.theme.LocalVyxelShapes

@Composable
fun ApkMirrorSettings(hasKey: Boolean, save: (String) -> Unit, open: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    Text(t("Use your Parse API key for compatible APK and APKM downloads. Opening an APKMirror app uses Parse credits (currently 3 per successful lookup). Recent lookups are cached; expired links refresh before download."),style=MaterialTheme.typography.bodySmall)
    Text(if(hasKey) t("API key saved securely on this device") else t("No Parse API key saved"),style=MaterialTheme.typography.labelLarge)
    OutlinedTextField(key,{key=it},Modifier.fillMaxWidth(),label={Text(if(hasKey) t("Replace API key") else t("Parse API key"))},
        singleLine=true,visualTransformation=PasswordVisualTransformation(),shape=LocalVyxelShapes.current.Card)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        com.vythera.vyxelapps.store.ExpressiveButton(onClick={save(key.trim());key=""},enabled=key.isNotBlank()) {Text(t("Save key"))}
        if(hasKey) com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick={save("");key=""}) {Text(t("Remove key"))}
    }
    HorizontalDivider()
    ApkMirrorLookup(open)
}

@Composable
fun ApkMirrorLookup(open: (String) -> Unit) {
    var link by remember {mutableStateOf("")}
    OutlinedTextField(link,{link=it},Modifier.fillMaxWidth(),label={Text(t("APKMirror app link"))},
        placeholder={Text(t("mozilla/firefox"))},singleLine=true,shape=LocalVyxelShapes.current.Card)
    com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick={open(link)},enabled=com.vythera.vyxelapps.expressive.data.source.ApkMirrorApi.slug(link)!=null) {Text(t("Find compatible release"))}
}
