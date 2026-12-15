package com.customwifi.tendaf6

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * CustomWiFi native Android app — real Jetpack Compose UI talking directly to
 * the Tenda F6 goform APIs. No WebView, no browser shell.
 * Created by Ruhul Amin Bokshi
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = BrandRed,
                    onPrimary = Color.White,
                    background = SoftBg,
                    surface = CardBg,
                    onSurface = Ink
                )
            ) {
                val context = LocalContext.current
                val state = remember { AppState(context) }
                CustomWiFiApp(state)
            }
        }
    }
}

private data class Tab(val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("Dashboard", Icons.Filled.Dashboard),
    Tab("Devices", Icons.Filled.Devices),
    Tab("Wi-Fi", Icons.Filled.Wifi),
    Tab("Network", Icons.Filled.Public),
    Tab("System", Icons.Filled.Settings)
)

@Composable
fun CustomWiFiApp(state: AppState) {
    val snackbar = remember { SnackbarHostState() }
    var tab by remember { mutableIntStateOf(0) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            state.message = null
        }
    }

    Scaffold(
        containerColor = SoftBg,
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = if (state.messageIsError) BrandRedDark else Ink,
                    shape = RoundedCornerShape(14.dp)
                )
            }
        },
        bottomBar = {
            if (state.loggedIn) {
                NavigationBar(containerColor = CardBg) {
                    TABS.forEachIndexed { index, t ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = BrandRed,
                                selectedTextColor = BrandRed,
                                indicatorColor = SoftTint
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (!state.loggedIn) {
                LoginScreen(state)
            } else {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        (fadeIn(tween(260)) + slideInHorizontally(tween(260)) { it / 6 })
                            .togetherWith(
                                fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { -it / 6 }
                            )
                    },
                    label = "tab"
                ) { current ->
                    when (current) {
                        0 -> DashboardScreen(state)
                        1 -> DevicesScreen(state)
                        2 -> WifiScreen(state)
                        3 -> NetworkScreen(state)
                        else -> SystemScreen(state) { tab = 0 }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        RiseIn {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(84.dp).clip(CircleShape).background(BrandRed),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Router, null, tint = Color.White, modifier = Modifier.size(42.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text("CustomWiFi", style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold, color = Ink)
                Text("Tenda F6 Minimal OS • Native app", color = Muted)
            }
        }
        Spacer(Modifier.height(24.dp))
        RiseIn(90) {
            Card(
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CardBg),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Field(
                        "Router address", state.host, { state.host = it },
                        placeholder = "192.168.1.1"
                    )
                    Field(
                        "Administrator password", password, { password = it },
                        password = true, placeholder = "Router admin password"
                    )
                    PrimaryButton("Sign in", state.busy) {
                        scope.launch {
                            if (password.isEmpty()) {
                                state.show("Enter the administrator password.", true)
                            } else {
                                state.login(password)
                            }
                        }
                    }
                    OutlinedButton(
                        enabled = !state.busy,
                        onClick = { scope.launch { state.autoFind(context) } },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) { Text("Auto-find router on Wi-Fi") }
                    TextButton(
                        onClick = { state.host = "192.168.1.1" },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Use 192.168.1.1", color = Muted) }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Connect your phone to the Tenda F6 Wi-Fi first.\nCreated by Ruhul Amin Bokshi",
            color = Muted, style = MaterialTheme.typography.bodySmall
        )
    }
}
