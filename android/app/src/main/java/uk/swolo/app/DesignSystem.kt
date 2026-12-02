package uk.swolo.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
fun SWTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) darkColorScheme(
        primary = SWTokens.interactiveDark, onPrimary = SWTokens.onActionDark,
        primaryContainer = SWTokens.actionPrimaryDark, onPrimaryContainer = SWTokens.onActionDark,
        secondary = SWTokens.interactiveDark, onSecondary = SWTokens.onActionDark,
        secondaryContainer = SWTokens.surfaceMutedDark, onSecondaryContainer = SWTokens.textPrimaryDark,
        tertiary = SWTokens.interactiveDark, onTertiary = SWTokens.onActionDark,
        tertiaryContainer = SWTokens.surfaceMutedDark, onTertiaryContainer = SWTokens.textPrimaryDark,
        inverseSurface = SWTokens.inverseSurfaceDark, inverseOnSurface = SWTokens.inverseTextDark,
        scrim = SWTokens.scrimDark, onError = SWTokens.onErrorDark,
        errorContainer = SWTokens.errorContainerDark, onErrorContainer = SWTokens.onErrorContainerDark,
        background = SWTokens.backgroundDark, onBackground = SWTokens.textPrimaryDark,
        surface = SWTokens.surfaceDark, onSurface = SWTokens.textPrimaryDark,
        surfaceContainerLowest = SWTokens.backgroundDark, surfaceContainerLow = SWTokens.backgroundDark,
        surfaceContainer = SWTokens.surfaceDark, surfaceContainerHigh = SWTokens.surfaceDark, surfaceContainerHighest = SWTokens.surfaceMutedDark,
        surfaceVariant = SWTokens.surfaceMutedDark, onSurfaceVariant = SWTokens.textSecondaryDark,
        outline = SWTokens.controlOutlineDark, outlineVariant = SWTokens.borderDark, error = SWTokens.errorDark
    ) else lightColorScheme(
        primary = SWTokens.interactiveLight, onPrimary = SWTokens.surfaceLight,
        primaryContainer = SWTokens.actionPrimaryLight, onPrimaryContainer = SWTokens.onActionLight,
        secondary = SWTokens.interactiveLight, onSecondary = SWTokens.surfaceLight,
        secondaryContainer = SWTokens.surfaceMutedLight, onSecondaryContainer = SWTokens.textPrimaryLight,
        tertiary = SWTokens.interactiveLight, onTertiary = SWTokens.surfaceLight,
        tertiaryContainer = SWTokens.surfaceMutedLight, onTertiaryContainer = SWTokens.textPrimaryLight,
        inverseSurface = SWTokens.inverseSurfaceLight, inverseOnSurface = SWTokens.inverseTextLight,
        scrim = SWTokens.scrimLight, onError = SWTokens.onErrorLight,
        errorContainer = SWTokens.errorContainerLight, onErrorContainer = SWTokens.onErrorContainerLight,
        background = SWTokens.backgroundLight, onBackground = SWTokens.textPrimaryLight,
        surface = SWTokens.surfaceLight, onSurface = SWTokens.textPrimaryLight,
        surfaceContainerLowest = SWTokens.surfaceLight, surfaceContainerLow = SWTokens.backgroundLight,
        surfaceContainer = SWTokens.surfaceLight, surfaceContainerHigh = SWTokens.surfaceLight, surfaceContainerHighest = SWTokens.surfaceMutedLight,
        surfaceVariant = SWTokens.surfaceMutedLight, onSurfaceVariant = SWTokens.textSecondaryLight,
        outline = SWTokens.controlOutlineLight, outlineVariant = SWTokens.borderLight, error = SWTokens.errorLight
    )
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(SWTokens.radiusSmall),
        small = RoundedCornerShape(SWTokens.radiusMedium),
        medium = RoundedCornerShape(SWTokens.radiusMedium),
        large = RoundedCornerShape(SWTokens.radiusLarge),
        extraLarge = RoundedCornerShape(SWTokens.radiusLarge)
    )
    MaterialTheme(colorScheme = colors, shapes = shapes, content = content)
}

@Composable
fun SWIdentity(name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SWTokens.spaceMd)) {
        // The adjacent name is read by accessibility services; the initial is decorative.
        Box(Modifier.size(SWTokens.sizeAvatar).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clearAndSetSemantics { })
        }
        Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Tonal content surface, without a shadow; native Card keeps semantic behavior. */
@Composable
fun SWCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), content = content)
}

@Composable
fun SWStatus(text: String) {
    Surface(shape = RoundedCornerShape(SWTokens.radiusPill), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(text, modifier = Modifier.padding(horizontal = SWTokens.spaceSm, vertical = SWTokens.spaceXs),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Label and checkbox form one switch-access and TalkBack target. */
@Composable
fun SWCheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = SWTokens.sizeControl)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(SWTokens.spaceSm))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "Light components", showBackground = true)
@Composable
private fun SWLightPreview() { SWComponentsPreview(dark = false) }

@androidx.compose.ui.tooling.preview.Preview(name = "Dark components", showBackground = true)
@Composable
private fun SWDarkPreview() { SWComponentsPreview(dark = true) }

@Composable
private fun SWComponentsPreview(dark: Boolean) {
    SWTheme(dark = dark) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(SWTokens.spaceXl), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceLg)) {
                SWIdentity("SWOLO")
                SWStatus("Membership request pending")
                OutlinedTextField(value = "", onValueChange = {}, label = { Text("Email") })
                Button(onClick = {}, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) { Text("Sign in") }
            }
        }
    }
}
