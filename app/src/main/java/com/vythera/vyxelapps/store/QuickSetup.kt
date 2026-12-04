package com.vythera.vyxelapps.store

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.i18n.t
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.AppViewModel
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.openUrl
import com.vythera.vyxelapps.expressive.ui.theme.MotionIntensity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

@Composable
fun QuickSetup(engine: StoreViewModel, app: AppViewModel) {
    val settings by engine.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val importBackup=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {uri ->
        uri?.let {engine.importBackup(context,it)}
    }
    var token by remember { mutableStateOf("") }
    var routes by remember { mutableStateOf(false) }
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        SetupCard(Sym.Restore,"Restore a backup","Import a backup file to bring back your Vyxel library and settings.") {
            com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick={importBackup.launch(arrayOf("application/json","text/*"))}) {Text(t("Import backup"))}
        }
        SetupCard(Sym.Animation,"Motion",null) {
            ChoiceRow(MotionIntensity.entries.map { it.name }, settings.motionIntensity.name) {
                engine.setMotionIntensity(MotionIntensity.valueOf(it))
            }
        }
        SetupCard(Sym.Download,"Installation","Android asks you to approve each install. Shizuku means fewer prompts, and standard installation always works.") {
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                TextButton(onClick={ context.openUrl("https://shizuku.rikka.app/guide/setup/") }) { Text(t("Set up Shizuku")) }
                TextButton(onClick={ com.vythera.vyxelapps.ShizukuInstaller.requestPermission(115) }) { Text(t("Authorize Shizuku")) }
            }
        }
        SetupCard(Sym.Key,"GitHub token","Optional. A token raises GitHub's request limit, and public repositories need no write permissions.") {
            OutlinedTextField(token,{token=it},label={Text(t("Personal access token"))},
                visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth(),
                shape=androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            TextButton(enabled=token.isNotBlank(),onClick={
                val value=token.trim()
                engine.setGithubToken(value)
                app.updateSettings(app.state.settings.copy(githubToken=value))
                token=""
            }) { Text(t("Save token")) }
        }
        SetupCard(Sym.Public,"Network",null) {
            TextButton(onClick={routes=!routes}) { Text(t("GitHub proxy and F-Droid mirrors")) }
            if(routes) com.vythera.vyxelapps.expressive.ui.components.NetworkRoutesPanel()
        }
    }
}

@Composable
private fun SetupCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String?, content: @Composable ColumnScope.()->Unit) {
    StoreCard(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(tonalFill(),androidx.compose.foundation.shape.CircleShape),contentAlignment=androidx.compose.ui.Alignment.Center) {
                Icon(icon,null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.primary)
            }
            Text(t(title),style=MaterialTheme.typography.titleMedium)
        }
        body?.let {Text(t(it),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
        content()
    }
}
