package dev.anigui

import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import android.os.Build
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model = viewModel<SearchModel> {
                SearchModel(createSavedStateHandle(), library = (application as AniApplication).library,
                    downloads = { (application as AniApplication).downloads.items.value },
                    recommendations = Miruro()::airing, lookup = Miruro()::search)
            }
            AniApp(model = model)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AniTheme(dynamic: Boolean, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val base = if (dark) darkColorScheme(
        primary = Color(0xFFC8ACFF), onPrimary = Color(0xFF231139),
        primaryContainer = Color(0xFFC8ACFF), onPrimaryContainer = Color(0xFF231139),
        surface = Color(0xFF101016), onSurface = Color(0xFFF6F3FC),
        onSurfaceVariant = Color(0xFFB9B6C8), surfaceContainer = Color(0xFF20202B),
        surfaceContainerHigh = Color(0xFF282833), surfaceContainerLow = Color(0xFF191920),
        surfaceContainerHighest = Color(0xFF30303C), secondaryContainer = Color(0xFF343044),
        onSecondaryContainer = Color(0xFFF6F3FC), error = Color(0xFFFFB4A8)
    ) else lightColorScheme(
        primary = Color(0xFF6035A8), onPrimary = Color.White,
        primaryContainer = Color(0xFF6035A8), onPrimaryContainer = Color.White,
        surface = Color(0xFFFAF8FC), onSurface = Color(0xFF191721),
        onSurfaceVariant = Color(0xFF575265), surfaceContainer = Color(0xFFEFEDF5),
        surfaceContainerHigh = Color(0xFFEAE7F0), surfaceContainerLow = Color(0xFFF5F3F8),
        surfaceContainerHighest = Color(0xFFE5E2EB), secondaryContainer = Color(0xFFEAE5F5),
        onSecondaryContainer = Color(0xFF191721), error = Color(0xFF9E3029)
    )
    val colors = if (dynamic && Build.VERSION.SDK_INT >= 31) {
        val system = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        base.copy(primary = system.primary, onPrimary = system.onPrimary,
            primaryContainer = system.primary, onPrimaryContainer = system.onPrimary)
    } else base
    fun type(size: Int, line: Int, weight: FontWeight) =
        TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, fontFeatureSettings = "tnum")
    MaterialTheme(colorScheme = colors,
        shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(20.dp)),
        typography = Typography(
            headlineMedium = type(30, 36, FontWeight.Bold),
            headlineSmall = type(20, 26, FontWeight.SemiBold),
            titleMedium = type(16, 22, FontWeight.SemiBold),
            bodyLarge = type(16, 23, FontWeight.Normal),
            bodyMedium = type(13, 18, FontWeight.Normal),
            labelLarge = type(15, 20, FontWeight.Medium)
        )) {
        Surface(color = colors.surface, contentColor = colors.onSurface, content = content)
    }
}
