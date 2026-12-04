package com.vythera.vyxelapps.store

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vythera.vyxelapps.R

/** First frame is cheap; encrypted account data and saved preferences load behind it. */
@Composable
fun StartupScreen(error: String? = null, onRetry: ()->Unit = {}) {
    MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFFC3B5FF),surface=Color(0xFF0E121B))) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
            Image(painterResource(R.drawable.vyxel_mark),null,Modifier.size(76.dp))
            Spacer(Modifier.height(22.dp))
            Text("Vyxel Apps",fontFamily=FontFamily(Font(R.font.vyxel_inter)),fontSize=28.sp,color=Color(0xFFF4F0FF))
            Spacer(Modifier.height(24.dp))
            if(error==null) LoadingIndicator(Modifier.size(44.dp))
            else {
                Text(error,Modifier.padding(horizontal=32.dp),color=Color(0xFFF4F0FF))
                TextButton(onClick=onRetry) {Text("Try again")}
            }
        }
    }
}
