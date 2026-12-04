package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.i18n.t
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

@Composable
fun LoginScreen(state: AccountState, accounts: LocalAccountViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Register first for a new phone; Sign in first when an account already lives here.
    var register by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val registering = register ?: !state.hasPasswordAccounts
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    // Password deliberately never saved in Bundle / savedInstanceState.
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val submit = { accounts.clearError(); accounts.submit(registering, name, email, password) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(26.dp),
        verticalArrangement=Arrangement.spacedBy(18.dp)) {
        BrandPill()
        Text(if(registering) t("Welcome to Vyxel") else t("Welcome\nback.").replace('\n',' '),
            Modifier.padding(top=12.dp),style=MaterialTheme.typography.headlineLarge,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
        Text(if(state.googleAvailable) "Sign in to keep your favourites, sources and settings safe, and bring them to any phone."
            else "Create an account to keep your favourites, follows and settings under your name.",
            color=MaterialTheme.colorScheme.onSurfaceVariant)
        state.error?.let { Text(t(it),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodyMedium) }
        if(state.googleAvailable) {
            // Google's neutral button: the mark is only legible on a light fill, in either theme.
            Button(onClick={accounts.clearError();accounts.signInWithGoogle(context)},Modifier.fillMaxWidth().height(56.dp),enabled=!state.busy,
                colors=ButtonDefaults.buttonColors(containerColor=androidx.compose.ui.graphics.Color.White,contentColor=androidx.compose.ui.graphics.Color(0xFF1F1F1F))) {
                Image(androidx.compose.ui.res.painterResource(com.vythera.vyxelapps.R.drawable.ic_google_g),null,Modifier.size(20.dp));Spacer(Modifier.width(12.dp));Text(t("Continue with Google"))
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                HorizontalDivider(Modifier.weight(1f))
                Text("  "+t("or use email")+"  ",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.weight(1f))
            }
        }
        StoreCard(Modifier.fillMaxWidth()) {
            ChoiceRow(listOf("Create account","Sign in"),if(registering) "Create account" else "Sign in") {
                register = it == "Create account"; password = ""; accounts.clearError()
            }
            AnimatedVisibility(registering) {
                OutlinedTextField(name,{name=it;accounts.clearError()},Modifier.fillMaxWidth(),label={Text(t("Your name"))},singleLine=true,
                    keyboardOptions=KeyboardOptions(capitalization=KeyboardCapitalization.Words,imeAction=ImeAction.Next),
                    shape=RoundedCornerShape(20.dp),enabled=!state.busy)
            }
            OutlinedTextField(email,{email=it;accounts.clearError()},Modifier.fillMaxWidth(),label={Text(t("Email address"))},singleLine=true,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email,imeAction=ImeAction.Next),shape=RoundedCornerShape(20.dp),enabled=!state.busy)
            OutlinedTextField(password,{password=it;accounts.clearError()},Modifier.fillMaxWidth(),label={Text(t("Password"))},singleLine=true,
                supportingText=if(registering) {{Text(t("At least 8 characters"))}} else null,
                visualTransformation=if(visible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,imeAction=ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={if(!state.busy) submit()}),
                shape=RoundedCornerShape(20.dp),enabled=!state.busy,
                trailingIcon={IconButton(onClick={visible=!visible}) {Icon(if(visible) Sym.VisibilityOff else Sym.Visibility,if(visible) "Hide password" else "Show password")}})
            FilledTonalButton(onClick=submit,Modifier.fillMaxWidth().height(52.dp),enabled=!state.busy) {
                if(state.busy) CircularProgressIndicator(Modifier.size(22.dp),strokeWidth=2.dp)
                else Text(if(registering) t("Create account") else t("Sign in"))
            }
            Text(if(state.googleAvailable) "Email accounts live on this phone. Connect Google from your profile to back them up."
                else "Your account lives on this phone. Export a backup file from Settings › Data to move it.",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
            SectionAction(t("Continue without an account"),{accounts.clearError();accounts.continueOnDevice()},enabled=!state.busy)
        }
    }
}


/** The real mark and name, at the top of the screens shown before the store opens. */
@Composable
private fun BrandPill() {
    Row(Modifier.clip(RoundedCornerShape(50)).background(tonalFill()).padding(start=8.dp,end=16.dp,top=8.dp,bottom=8.dp),
        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
        Image(androidx.compose.ui.res.painterResource(com.vythera.vyxelapps.R.drawable.vyxel_mark),null,Modifier.size(24.dp))
        Text("Vyxel Apps",style=MaterialTheme.typography.titleSmall,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
    }
}

val InterestCategories = listOf("Productivity","Games","Photo","Health","Design","Music","Education","Finance")

private fun interestIcon(category: String) = when(category) {
    "Productivity" -> Sym.Bolt
    "Games" -> Sym.SportsEsports
    "Photo" -> Sym.PhotoCamera
    "Health" -> Sym.FavoriteBorder
    "Design" -> Sym.Palette
    "Music" -> Sym.MusicNote
    "Education" -> Sym.School
    else -> Sym.Savings
}

@Composable
private fun WelcomeHeading(title: String, body: String) {
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(title,style=MaterialTheme.typography.headlineLarge,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
        Text(body,style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeScreen(profile: LocalProfile, setup: @Composable () -> Unit = {}, finish: (Set<String>) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var interests by remember { mutableStateOf(profile.interests) }
    BackHandler(step>0) {step--}
    val scroll=rememberScrollState()
    LaunchedEffect(step) {scroll.scrollTo(0)}
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal=22.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            repeat(3) {i -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if(i<=step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest))}
            TextButton(onClick={finish(interests)}) {Text(t("Skip"))}
        }
        Column(Modifier.weight(1f).verticalScroll(scroll)) {
            AnimatedContent(step,label="welcome") { page ->
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(20.dp)) {
                    when(page) {
                        0 -> {
                            BrandPill()
                            WelcomeHeading(t("Welcome to Vyxel"),t("Find, install and update apps from the sources you trust."))
                            listOf(Sym.Explore to "Explore trusted app sources",Sym.Download to "Install and manage your apps",Sym.SystemUpdate to "Keep your favourites up to date").forEach {(icon,text) ->
                                Row(horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Box(Modifier.size(44.dp).background(tonalFill(),CircleShape),contentAlignment=Alignment.Center) {
                                        Icon(icon,null,Modifier.size(22.dp),tint=MaterialTheme.colorScheme.primary)
                                    }
                                    Text(t(text),style=MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                        1 -> {
                            WelcomeHeading(t("What are\nyou into?").replace('\n',' '),t("Pick a few to start with."))
                            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                InterestCategories.chunked(2).forEach { pair -> Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                    pair.forEach {category -> val chosen=category in interests
                                        Surface(onClick={interests=if(chosen) interests-category else interests+category},Modifier.weight(1f).height(64.dp),
                                            shape=RoundedCornerShape(20.dp),color=if(chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                                            contentColor=if(chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
                                            Row(Modifier.padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                                Icon(if(chosen) Sym.Check else interestIcon(category),null,Modifier.size(20.dp),
                                                    tint=if(chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary)
                                                Text(t(category),style=MaterialTheme.typography.labelLarge,maxLines=1)
                                            }
                                        }
                                    }
                                }}
                            }
                        }
                        else -> {
                            WelcomeHeading(t("Set up Vyxel"),t("All optional. You can change these later in Settings."))
                            setup()
                        }
                    }
                }
            }
        }
        Button(onClick={if(step<2) step++ else finish(interests)},Modifier.fillMaxWidth().height(56.dp)) {
            Text(when(step) {0 -> t("Get started");1 -> t("Continue · {n} selected").replace("{n}","${interests.size}");else -> t("Done")})
            if(step<2) {Spacer(Modifier.width(10.dp));Icon(Sym.ArrowForward,null)}
        }
    }
}
