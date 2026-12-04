package com.vythera.vyxelapps.store

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import kotlin.math.*
import com.vythera.vyxelapps.expressive.ui.theme.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

// The open-core build ships the stock Material look only.
val StoreThemes = linkedMapOf("material" to "Material")
data class StoreStyle(val id: String = "material", val dark: Boolean = false, val radius: Float = 1f) {
    /** True for a floating glass theme; the open-core build has none. */
    val floating get() = false
}
val LocalStoreDescriptions = staticCompositionLocalOf { true }
val LocalStoreStyle = staticCompositionLocalOf { StoreStyle() }

/** Reference uses OKLCH; convert its tokens to sRGB rather than approximating with HSL. */
fun oklch(l: Double, c: Double, h: Int): Color {
    val angle = Math.toRadians(h.toDouble()); val a = c * cos(angle); val b = c * sin(angle)
    val ll = (l + .3963377774 * a + .2158037573 * b).pow(3)
    val mm = (l - .1055613458 * a - .0638541728 * b).pow(3)
    val ss = (l - .0894841775 * a - 1.291485548 * b).pow(3)
    fun gamma(x: Double) = (if (x <= .0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - .055).toFloat().coerceIn(0f, 1f)
    return Color(gamma(4.0767416621 * ll - 3.3077115913 * mm + .2309699292 * ss),
        gamma(-1.2684380046 * ll + 2.6097574011 * mm - .3413193965 * ss),
        gamma(-.0041960863 * ll - .7034186147 * mm + 1.707614701 * ss))
}

fun storeSkin(@Suppress("UNUSED_PARAMETER") id: String) = VyxelSkin.Default

/** Original Vyxel palettes, fonts, shapes and effects within the new layout. */
@Composable
fun StoreTheme(profile: LocalProfile?, settings: com.vythera.vyxelapps.expressive.data.Settings? = null, accent: Color? = null, fontName: String = "Default", content: @Composable () -> Unit) {
    val id = profile?.theme ?: "material"
    val skin = storeSkin(id)
    val followsDark = when(settings?.themeMode) {ThemeMode.System -> androidx.compose.foundation.isSystemInDarkTheme();ThemeMode.Dark,ThemeMode.Amoled -> true;ThemeMode.Light -> false;null -> profile?.dark == true}
    // Every shared spring and transition reads this, so the Motion setting reaches the whole app.
    val motion = settings?.motionIntensity ?: MotionIntensity.Balanced
    SideEffect { MotionProfile.intensity = motion }
    val dark = skin.followsThemeMode && followsDark
    VyxelTheme(
        themeMode = settings?.themeMode ?: if(dark) ThemeMode.Dark else ThemeMode.Light,
        dynamicColor = settings?.dynamicColor ?: false,
        motionIntensity = settings?.motionIntensity ?: MotionIntensity.Balanced,
        skin = skin,
        accent = accent ?: if(settings==null && skin == VyxelSkin.Default && profile?.hue != null && profile.hue != 290)
            oklch(.55,.17,profile.hue) else null,
    ) {
        val original = MaterialTheme.typography
        val context=androidx.compose.ui.platform.LocalContext.current
        val chosenFont by produceState(storeFontFamily(fontName),fontName) {
            value=storeFontFamily(fontName)
            if(!storeFontIsLocal(fontName) && fontName in com.vythera.vyxelapps.googleFontNames)
                value=com.vythera.vyxelapps.loadGoogleFont(context,fontName)
        }
        fun familyFor(style: androidx.compose.ui.text.TextStyle) = when {
            fontName!="Default" -> chosenFont
            skin==VyxelSkin.Default -> GoogleSansFlex
            // Anything without a typeface of its own gets Google Sans Flex, not the system default.
            else -> style.fontFamily?.takeIf { it != androidx.compose.ui.text.font.FontFamily.Default } ?: GoogleSansFlex
        }
        // The Yomi look: Material skin with the default font gets Yomi's rounded type scale.
        val yomi = skin==VyxelSkin.Default && fontName=="Default"
        val typography = if (yomi) YomiTypography else original.copy(
            displayMedium = original.displayMedium.copy(fontFamily=familyFor(original.displayMedium)),
            displaySmall = original.displaySmall.copy(fontFamily=familyFor(original.displaySmall)),
            headlineMedium = original.headlineMedium.copy(fontFamily=familyFor(original.headlineMedium)),
            titleSmall = original.titleSmall.copy(fontFamily=familyFor(original.titleSmall)),
            displayLarge = original.displayLarge.copy(fontFamily=familyFor(original.displayLarge),fontSize=30.sp,lineHeight=38.sp,fontWeight=FontWeight.Bold),
            headlineLarge = original.headlineLarge.copy(fontFamily=familyFor(original.headlineLarge),fontSize=25.sp,lineHeight=32.sp,fontWeight=FontWeight.Bold),
            headlineSmall = original.headlineSmall.copy(fontFamily=familyFor(original.headlineSmall),fontSize=22.sp,lineHeight=28.sp,fontWeight=FontWeight.Bold),
            titleLarge = original.titleLarge.copy(fontFamily=familyFor(original.titleLarge),fontSize=19.sp,lineHeight=26.sp,fontWeight=FontWeight.Bold),
            titleMedium = original.titleMedium.copy(fontFamily=familyFor(original.titleMedium),fontSize=16.sp,fontWeight=FontWeight.Bold),
            bodyLarge = original.bodyLarge.copy(fontFamily=familyFor(original.bodyLarge),fontSize=15.sp,lineHeight=22.sp),
            bodyMedium = original.bodyMedium.copy(fontFamily=familyFor(original.bodyMedium),fontSize=13.sp,lineHeight=19.sp),
            bodySmall = original.bodySmall.copy(fontFamily=familyFor(original.bodySmall),fontSize=11.sp,lineHeight=16.sp),
            labelLarge = original.labelLarge.copy(fontFamily=familyFor(original.labelLarge),fontWeight=FontWeight.SemiBold),
            labelMedium = original.labelMedium.copy(fontFamily=familyFor(original.labelMedium),fontWeight=FontWeight.Medium),
            labelSmall = original.labelSmall.copy(fontFamily=familyFor(original.labelSmall),fontWeight=FontWeight.Medium),
        )
        val shapes=if(skin==VyxelSkin.Default) LocalVyxelShapes.current.copy(Card=RoundedCornerShape(28.dp),
            CardPressed=RoundedCornerShape(24.dp),Hero=RoundedCornerShape(28.dp),Chip=RoundedCornerShape(12.dp)) else LocalVyxelShapes.current
        val useReferenceColors=skin==VyxelSkin.Default && settings?.dynamicColor!=true && accent==null
        val referenceBase=if(useReferenceColors) {
            // Yomi's Sakura palette: warm rose surfaces with a soft pink accent.
            if(dark) darkColorScheme(primary=Color(0xFFFFB1C0),onPrimary=Color(0xFF561D2B),
                primaryContainer=Color(0xFF723341),onPrimaryContainer=Color(0xFFFFD9DF),
                secondary=Color(0xFFE4BDC2),onSecondary=Color(0xFF43292D),
                secondaryContainer=Color(0xFF5C3F43),onSecondaryContainer=Color(0xFFFFD9DE),
                tertiary=Color(0xFFEEBD92),onTertiary=Color(0xFF472A0A),
                tertiaryContainer=Color(0xFF61401E),onTertiaryContainer=Color(0xFFFFDCBC),
                background=if(settings?.themeMode==ThemeMode.Amoled || amoledBlackOn()) Color.Black else Color(0xFF1A1112),
                onBackground=Color(0xFFF0DEDF),surface=Color(0xFF1A1112),onSurface=Color(0xFFF0DEDF),
                surfaceVariant=Color(0xFF524345),onSurfaceVariant=Color(0xFFD6C2C3),
                surfaceContainerLowest=Color(0xFF140C0D),surfaceContainerLow=Color(0xFF22191A),
                surfaceContainer=Color(0xFF261D1E),surfaceContainerHigh=Color(0xFF312828),
                surfaceContainerHighest=Color(0xFF3C3233),surfaceDim=Color(0xFF1A1112),surfaceBright=Color(0xFF413738),
                outline=Color(0xFF9F8C8E),outlineVariant=Color(0xFF524345),
                inverseSurface=Color(0xFFF0DEDF),inverseOnSurface=Color(0xFF382E2F),inversePrimary=Color(0xFF8E4958))
            else lightColorScheme(primary=Color(0xFF8E4958),onPrimary=Color.White,
                primaryContainer=Color(0xFFFFD9DF),onPrimaryContainer=Color(0xFF3A0716),
                secondary=Color(0xFF75565B),onSecondary=Color.White,
                secondaryContainer=Color(0xFFFFD9DE),onSecondaryContainer=Color(0xFF2C1519),
                tertiary=Color(0xFF7B5733),onTertiary=Color.White,
                tertiaryContainer=Color(0xFFFFDCBC),onTertiaryContainer=Color(0xFF2C1700),
                background=Color(0xFFFFF8F7),onBackground=Color(0xFF22191A),
                surface=Color(0xFFFFF8F7),onSurface=Color(0xFF22191A),
                surfaceVariant=Color(0xFFF3DDDF),onSurfaceVariant=Color(0xFF524345),
                outline=Color(0xFF847375),outlineVariant=Color(0xFFD6C2C3),
                surfaceContainerLowest=Color.White,surfaceContainerLow=Color(0xFFFEF1F2),
                surfaceContainer=Color(0xFFF8EBEC),surfaceContainerHigh=Color(0xFFF2E5E6),
                surfaceContainerHighest=Color(0xFFECDFE0),surfaceDim=Color(0xFFE7D6D7),surfaceBright=Color(0xFFFFF8F7),
                inverseSurface=Color(0xFF382E2F),inverseOnSurface=Color(0xFFFEEDEE),inversePrimary=Color(0xFFFFB1C0))
        } else MaterialTheme.colorScheme
        val referenceGrounded=if(useReferenceColors && dark && (settings?.themeMode==ThemeMode.Amoled || amoledBlackOn())) referenceBase.blackedOut(false) else referenceBase
        val saturatedColors=if(useReferenceColors && saturatedColoursOn()) referenceGrounded.saturated(dark) else referenceGrounded
        val referenceColors=remember(saturatedColors, dark, skin, settings?.softLight) {
            if (!dark && skin==VyxelSkin.Default && settings?.softLight!=false) saturatedColors.softenedLight() else saturatedColors
        }
        CompositionLocalProvider(LocalStoreDescriptions provides (settings?.showDescriptions ?: true), LocalStoreStyle provides StoreStyle(id,dark,
            1f), LocalContentColor provides MaterialTheme.colorScheme.onSurface,LocalVyxelShapes provides shapes) {
            CompositionLocalProvider(com.vythera.vyxelapps.LocalTheme provides if(skin==VyxelSkin.Default) referenceColors.toAppThemeColors(dark) else com.vythera.vyxelapps.LocalTheme.current,
                LocalVyxelAccents provides if(skin==VyxelSkin.Default) VyxelAccents(referenceColors.primary,referenceColors.tertiary,referenceColors.secondary) else LocalVyxelAccents.current,
                LocalContentColor provides referenceColors.onSurface) {
                MaterialTheme(colorScheme=referenceColors,typography=typography) { ProvideTextStyle(typography.bodyLarge,content) }
            }
        }
    }
}

@Composable
fun StoreWallpaper(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SkinBackground(LocalVyxelSkin.current, Modifier.fillMaxSize())
    }
}

class CookieShape(private val lobes: Int = 12) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path(); val r = min(size.width,size.height)/2
        for(i in 0..180) {
            val angle = i.toDouble()/180*PI*2; val rr = r*(.93+.07*cos(lobes*angle))
            val x = size.width/2+(rr*cos(angle)).toFloat(); val y = size.height/2+(rr*sin(angle)).toFloat()
            if(i==0) path.moveTo(x,y) else path.lineTo(x,y)
        }
        path.close(); return Outline.Generic(path)
    }
}
