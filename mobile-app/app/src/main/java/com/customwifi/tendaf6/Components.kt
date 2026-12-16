package com.customwifi.tendaf6

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** One selectable app design theme (original palettes, Tether-style layout). */
data class AppPalette(
    val name: String,
    val primary: Color,
    val primaryDark: Color,
    val soft: Color,
    val bg: Color,
    val card: Color,
    val ink: Color,
    val muted: Color,
    val dark: Boolean = false
)

val AppPalettes = listOf(
    AppPalette("Standard", Color(0xFF0091DA), Color(0xFF172636), Color(0xFFE3F1FB),
        Color(0xFFF4F6F8), Color.White, Color(0xFF1F2937), Color(0xFF6B7785)),
    AppPalette("Ocean Blue", Color(0xFF1976D2), Color(0xFF0D47A1), Color(0xFFE3F0FC),
        Color(0xFFF3F7FC), Color.White, Color(0xFF10233A), Color(0xFF5F748C)),
    AppPalette("Crimson", Color(0xFFE31E24), Color(0xFFB30F16), Color(0xFFFFE8E9),
        Color(0xFFF7F7F8), Color.White, Color(0xFF111827), Color(0xFF6B7280)),
    AppPalette("Violet", Color(0xFF7C4DFF), Color(0xFF512DA8), Color(0xFFECE5FF),
        Color(0xFFF6F4FC), Color.White, Color(0xFF211638), Color(0xFF746A8C)),
    AppPalette("Forest", Color(0xFF2E9E5B), Color(0xFF1B6B3A), Color(0xFFE2F4E9),
        Color(0xFFF3F8F4), Color.White, Color(0xFF12291B), Color(0xFF5F7A68)),
    AppPalette("Night", Color(0xFF38A5F5), Color(0xFF0A0F15), Color(0xFF1B2A3A),
        Color(0xFF0F141B), Color(0xFF18202A), Color(0xFFE2E8F0), Color(0xFF94A3B8), dark = true),
    AppPalette("Sunset", Color(0xFFFF7043), Color(0xFFD84315), Color(0xFFFFE9E0),
        Color(0xFFFCF5F2), Color.White, Color(0xFF331A10), Color(0xFF8C6F5F)),
    AppPalette("Rose", Color(0xFFEC407A), Color(0xFFAD1457), Color(0xFFFCE4EC),
        Color(0xFFFCF4F7), Color.White, Color(0xFF33101E), Color(0xFF8C5F72)),
    AppPalette("Amber", Color(0xFFFFA000), Color(0xFFE65100), Color(0xFFFFF3D6),
        Color(0xFFFCF8F0), Color.White, Color(0xFF33230A), Color(0xFF8C7A5F)),
    AppPalette("Midnight", Color(0xFF7C9EFF), Color(0xFF3D5AFE), Color(0xFF1B2440),
        Color(0xFF0A0F1E), Color(0xFF141C33), Color(0xFFE6ECFF), Color(0xFF93A3C4), dark = true)
)

/** Current theme; reading it in composition recomposes the whole UI on change. */
object ThemeStore {
    var palette by mutableStateOf(AppPalettes[0])
    fun select(name: String) {
        palette = AppPalettes.firstOrNull { it.name == name } ?: AppPalettes[0]
    }
}

// Theme-aware colors (getters so every screen follows the picker instantly).
val BrandRed: Color get() = ThemeStore.palette.primary
val BrandRedDark: Color get() = ThemeStore.palette.primaryDark
val Ink: Color get() = ThemeStore.palette.ink
val Muted: Color get() = ThemeStore.palette.muted
val SoftBg: Color get() = ThemeStore.palette.bg
val CardBg: Color get() = ThemeStore.palette.card
val SoftTint: Color get() = ThemeStore.palette.soft
val OkGreen = Color(0xFF16A34A)

@Composable
fun RiseIn(delayMs: Int = 0, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) delay(delayMs.toLong())
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 3 }
    ) { content() }
}

@Composable
fun SectionCard(
    title: String,
    icon: ImageVector? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Box(
                        Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                            .background(SoftTint),
                        contentAlignment = Alignment.Center
                    ) { Icon(icon, null, tint = BrandRed, modifier = Modifier.size(20.dp)) }
                    Spacer(Modifier.width(12.dp))
                }
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Ink)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
            content()
        }
    }
}

@Composable
fun StatTile(label: String, value: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Icon(icon, null, tint = BrandRed, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(8.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Ink)
            Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(16.dp))
        Text(value.ifBlank { "—" }, color = Ink, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    placeholder: String = ""
) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { if (placeholder.isNotEmpty()) Text(placeholder) },
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (password && !show) PasswordVisualTransformation()
        else VisualTransformation.None,
        trailingIcon = if (password) {
            {
                IconButton(onClick = { show = !show }) {
                    Icon(
                        if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (show) "Hide password" else "Show password"
                    )
                }
            }
        } else null
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownField(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val shown = options.firstOrNull { it.first == value }?.second ?: value
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = shown,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (v, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { onSelect(v); expanded = false }
                )
            }
        }
    }
}

@Composable
fun SwitchRow(label: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Ink, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun PrimaryButton(text: String, busy: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (busy) 0.97f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 420f), label = "btnScale")
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().height(52.dp).scale(scale),
        shape = RoundedCornerShape(16.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        }
        Text(text, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun PulseDot(online: Boolean) {
    var big by remember { mutableStateOf(false) }
    LaunchedEffect(online) {
        while (online) {
            big = !big
            delay(900)
        }
    }
    val scale by animateFloatAsState(if (big) 1.35f else 1f, tween(850), label = "pulse")
    Box(
        Modifier.size(12.dp).scale(scale).clip(CircleShape)
            .background(if (online) OkGreen else BrandRed)
            .alpha(0.95f)
    )
}

@Composable
fun HeroHeader(title: String, subtitle: String, online: Boolean?) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(BrandRed, BrandRedDark)))
            .padding(20.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                if (online != null) PulseDot(online)
            }
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = Color.White.copy(alpha = 0.88f),
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemePicker(selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppPalettes.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { palette ->
                    val isSel = palette.name == selected
                    val pop by animateFloatAsState(
                        if (isSel) 1.05f else 1f,
                        androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 380f),
                        label = "themePop"
                    )
                    Card(
                        modifier = Modifier.weight(1f).scale(pop),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = palette.card),
                        elevation = CardDefaults.cardElevation(
                            defaultElevation = if (isSel) 6.dp else 1.dp
                        ),
                        border = if (isSel) androidx.compose.foundation.BorderStroke(
                            2.dp, palette.primary
                        ) else null,
                        onClick = { onSelect(palette.name) }
                    ) {
                        Column(
                            Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(palette.primary, palette.primaryDark)
                                        )
                                    )
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                palette.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = palette.ink
                            )
                        }
                    }
                }
            }
        }
    }
}
