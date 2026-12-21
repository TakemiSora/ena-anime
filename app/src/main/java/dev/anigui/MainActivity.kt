package dev.anigui

import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import android.os.Build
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
    val colors = when {
        dynamic && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(
            primary = Color(0xFFD3B9FF), onPrimary = Color(0xFF381369),
            surface = Color(0xFF15121C), surfaceContainer = Color(0xFF241F2E),
            surfaceContainerHigh = Color(0xFF302A3B), surfaceContainerLow = Color(0xFF211D29)
        )
        else -> lightColorScheme(
            primary = Color(0xFF6740B4), onPrimary = Color.White,
            surface = Color(0xFFFCF8FF), surfaceContainer = Color(0xFFF1ECF9),
            surfaceContainerHigh = Color(0xFFEDE6FA), surfaceContainerLow = Color(0xFFF6F1FC)
        )
    }
    MaterialExpressiveTheme(colorScheme = colors) {
        Surface(color = colors.surface, contentColor = colors.onSurface, content = content)
    }
}
