package uk.swolo.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.Role
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Show API instants in the device locale and timezone; preserve unrecognised input. */
fun swDisplayDate(value: String): String {
    if (value.isEmpty()) return value
    return try {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault()).format(Instant.parse(value))
    } catch (_: java.time.DateTimeException) { value }
}

private data class IdentityPalette(val surface: Color, val text: Color, val secondary: Color, val mark: Color)
private val LocalIdentityPalette = staticCompositionLocalOf {
    IdentityPalette(SWTokens.identitySurfaceLight, SWTokens.identityTextLight, SWTokens.identitySecondaryLight, SWTokens.identityMarkLight)
}

/** Do not split a UTF-16 surrogate pair when a display name starts with an emoji. */
internal fun avatarInitial(name: String): String {
    val value = name.trim()
    return if (value.isEmpty()) "" else String(Character.toChars(value.codePointAt(0))).uppercase()
}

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
    val identity = if (dark) IdentityPalette(SWTokens.identitySurfaceDark, SWTokens.identityTextDark, SWTokens.identitySecondaryDark, SWTokens.identityMarkDark)
        else IdentityPalette(SWTokens.identitySurfaceLight, SWTokens.identityTextLight, SWTokens.identitySecondaryLight, SWTokens.identityMarkLight)
    CompositionLocalProvider(LocalIdentityPalette provides identity) {
        MaterialTheme(colorScheme = colors, shapes = shapes, content = content)
    }
}

/** Native outlined input with the same tonal container and rounded rhythm as iOS fields. */
@Composable
fun SWTonalField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    error: String? = null
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), singleLine = singleLine, enabled = enabled,
        keyboardOptions = keyboardOptions, visualTransformation = visualTransformation,
        isError = error != null, supportingText = if (error != null) ({ Text(error) }) else null,
        shape = RoundedCornerShape(SWTokens.radiusMedium),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    )
}

@Composable
fun SWIdentity(name: String, subtitle: String = "") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SWTokens.spaceMd)) {
        // The adjacent name is read by accessibility services; the initial is decorative.
        Box(Modifier.size(SWTokens.sizeAvatar).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            Text(avatarInitial(name), style = SWType.subsection(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clearAndSetSemantics { })
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceXs)) {
            Text(name, style = SWType.subsection())
            if (subtitle.isNotEmpty()) Text(subtitle, style = SWType.metadata(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Discovery identity; only server-provided location and username are shown. */
@Composable
fun SWPersonIdentity(name: String, username: String, location: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SWTokens.spaceMd), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(SWTokens.sizeAvatar).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            Text(avatarInitial(name), style = SWType.subsection(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clearAndSetSemantics { })
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceXs)) {
            Text(name, style = SWType.subsection())
            if (username.isNotEmpty()) Text("@$username", style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (location.isNotEmpty()) Text(location, style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Discovery relationship state is supplied by the server; the actions remain independent. */
@Composable
fun SWPeopleCard(name: String, username: String, location: String, status: String, busy: Boolean, onFollow: () -> Unit, onBlock: () -> Unit) {
    SWCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(SWTokens.spaceLg), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
            SWPersonIdentity(name, username, location)
            if (status == "pending") SWStatus("Follow request pending")
            else if (status == "accepted") SWStatus("Following")
            val followLabel = if (status.isEmpty()) "Follow" else if (status == "pending") "Cancel request" else "Unfollow"
            val accessibleFollow = if (status == "pending") "Cancel request to $name" else "$followLabel $name"
            if (status.isEmpty()) {
                Button(modifier = Modifier.fillMaxWidth().heightIn(min = SWTokens.sizeControl).semantics { contentDescription = accessibleFollow },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                    enabled = !busy, onClick = onFollow) { Text(followLabel) }
            } else {
                TextButton(modifier = Modifier.semantics { contentDescription = accessibleFollow }, enabled = !busy, onClick = onFollow) { Text(followLabel) }
            }
            TextButton(modifier = Modifier.semantics { contentDescription = "Block $name" }, enabled = !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error), onClick = onBlock) { Text("Block") }
        }
    }
}

/** Empty and unavailable content remains text-led, with a native retry action when appropriate. */
@Composable
fun SWContentState(message: String, loading: Boolean = false, onRetry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = SWTokens.spaceLg), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(message, style = SWType.body(), color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
        if (!loading && onRetry != null) TextButton(onClick = onRetry) { Text("Try again") }
    }
}

/** Account identity uses real profile values; the initial is decorative. */
@Composable
fun SWProfileHeader(name: String, username: String) {
    val palette = LocalIdentityPalette.current
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(SWTokens.radiusLarge),
        color = palette.surface, contentColor = palette.text) {
        Column(Modifier.fillMaxWidth().padding(SWTokens.spaceXl), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceLg)) {
            Box(Modifier.size(SWTokens.sizeProfileAvatar).background(palette.mark, CircleShape), contentAlignment = Alignment.Center) {
                Text(avatarInitial(name), style = SWType.screen(), color = palette.text, modifier = Modifier.clearAndSetSemantics { })
            }
            Column(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceXs)) {
                Text(name, style = SWType.display(), color = palette.text)
                if (username.isNotEmpty()) Text("@$username", style = SWType.supporting(), color = palette.secondary)
            }
        }
    }
}

/** Tonal content surface, without a shadow; native Card keeps semantic behavior. */
@Composable
fun SWCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = modifier, shape = RoundedCornerShape(SWTokens.radiusLarge),
        border = BorderStroke(SWTokens.borderStandard, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), content = content)
}

/** Text-only feed item. The like count is descriptive; the button remains an independent action. */
@Composable
fun SWPost(author: String, timestamp: String, content: String, likes: Int, busy: Boolean, onLike: () -> Unit) {
    SWCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(SWTokens.spaceLg), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceMd)) {
            SWIdentity(author, timestamp)
            Text(content, style = SWType.body())
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Account for user text scaling as well as available width.
                val stackActions = maxWidth / LocalDensity.current.fontScale < SWTokens.sizeCompactActionsWidth
                if (stackActions) {
                    Column(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceXs)) {
                        Text(if (likes == 1) "1 like" else "$likes likes", style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SWLikeButton(author, busy, onLike)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (likes == 1) "1 like" else "$likes likes", modifier = Modifier.weight(1f), style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SWLikeButton(author, busy, onLike)
                    }
                }
            }
        }
    }
}

@Composable
private fun SWLikeButton(author: String, busy: Boolean, onLike: () -> Unit) {
    TextButton(modifier = Modifier.semantics { contentDescription = "Like post by $author" }, enabled = !busy, onClick = onLike) {
        Icon(Icons.Outlined.FavoriteBorder, contentDescription = null, modifier = Modifier.size(SWTokens.sizeIcon))
        Spacer(Modifier.width(SWTokens.spaceSm))
        Text("Like")
    }
}

/** Shared club/event text hierarchy; absent metadata never creates a blank row. */
@Composable
fun SWListingSummary(title: String, detail: String, metadata: List<String>, titleAccessibilityName: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
        Text(title, style = SWType.section(), modifier = if (titleAccessibilityName != null) Modifier.semantics { contentDescription = titleAccessibilityName } else Modifier)
        metadata.filter { it.isNotEmpty() }.forEach { value ->
            Text(value, style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (detail.isNotEmpty()) Text(detail, style = SWType.body())
    }
}

/** Use only server-provided event values, with a text state for cancelled events. */
@Composable
fun SWEventSummary(title: String, detail: String, start: String, location: String, confirmedCount: Int?, isCancelled: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
        if (isCancelled) SWStatus("Event cancelled")
        SWListingSummary(title, detail, listOf(start, location, confirmedCount?.let { "$it confirmed" } ?: ""))
    }
}

/** A real registration, including the server's redacted title for inaccessible events. */
@Composable
fun SWRegistrationRow(title: String, start: String, status: String, position: Int, busy: Boolean, onCancel: () -> Unit) {
    SWInsetGroup {
        SWListingSummary(title = title, detail = "", metadata = listOf(start), titleAccessibilityName = "Registration $position: $title")
        SWStatus(status.replaceFirstChar { it.uppercase() })
        TextButton(modifier = Modifier.semantics { contentDescription = "Cancel registration $position for $title" },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            enabled = !busy, onClick = onCancel) { Text("Cancel registration") }
    }
}

/** Secondary listing action; native button keeps focus, ripple and disabled feedback. */
@Composable
fun SWOutlinedAction(title: String, accessibilityName: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(modifier = Modifier.heightIn(min = SWTokens.sizeControl).semantics { contentDescription = accessibilityName },
        border = BorderStroke(SWTokens.borderStandard, if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant),
        enabled = enabled, onClick = onClick) { Text(title) }
}

/** These labels reflect the local operation, not a prediction of server success. */
internal fun draftStatus(state: String): String = when (state) {
    "confirmed" -> "Published · server confirmed"
    "draft" -> "Local draft · not sent"
    "sending" -> "Submission outcome unknown · retry safely"
    "conflict" -> "Needs attention · cannot retry this operation"
    else -> "Not confirmed · retry safely"
}

/** Repeated row actions are independent and named by their position for screen readers. */
@Composable
fun SWDraftRow(content: String, state: String, error: String, position: Int, busy: Boolean,
               onEdit: () -> Unit, onSubmit: () -> Unit, onRemove: () -> Unit) {
    SWInsetGroup {
        Text(content, style = SWType.body(), modifier = Modifier.semantics { contentDescription = "Local copy $position: $content" })
        SWStatus(draftStatus(state))
        if (error.isNotEmpty()) Text(error, style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state != "confirmed" && state != "conflict") {
            val action = if (state == "draft") "Submit" else "Retry"
            SWOutlinedAction(title = action, accessibilityName = "$action local draft $position", enabled = !busy, onClick = onSubmit)
        }
        if (state == "draft") TextButton(modifier = Modifier.semantics { contentDescription = "Edit local draft $position" },
            enabled = !busy, onClick = onEdit) { Text("Edit") }
        TextButton(modifier = Modifier.semantics { contentDescription = "Remove local copy of draft $position" },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            enabled = !busy, onClick = onRemove) { Text("Remove local copy") }
    }
}

/** Pending ownership decisions keep a distinct, contextual action for each club. */
@Composable
fun SWOwnershipOffer(clubName: String, isCandidate: Boolean, busy: Boolean,
                     onReview: () -> Unit, onDecline: () -> Unit, onCancel: () -> Unit) {
    SWInsetGroup {
        Text(clubName, style = SWType.section())
        Text(if (isCandidate) "You have been invited to become owner." else "Waiting for the invited member to decide.", style = SWType.body())
        if (isCandidate) {
            SWOutlinedAction(title = "Review and accept", accessibilityName = "Review ownership offer for $clubName", enabled = !busy, onClick = onReview)
            TextButton(modifier = Modifier.semantics { contentDescription = "Decline ownership offer for $clubName" },
                enabled = !busy, onClick = onDecline, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Decline") }
        } else {
            TextButton(modifier = Modifier.semantics { contentDescription = "Cancel ownership offer for $clubName" },
                enabled = !busy, onClick = onCancel, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Cancel offer") }
        }
    }
}

/** Group related management details inside a native dialog without adding elevation. */
@Composable
fun SWInsetGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(SWTokens.radiusMedium),
        color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.padding(SWTokens.spaceMd), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm), content = content)
    }
}

/** The read action remains a separate accessible control, not a tap on the entire row. */
@Composable
fun SWNotification(title: String, message: String, timestamp: String, isRead: Boolean, busy: Boolean, onMarkRead: () -> Unit) {
    SWCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(SWTokens.spaceLg), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
            if (!isRead) SWStatus("Unread")
            Text(title, style = SWType.subsection())
            if (message.isNotEmpty()) Text(message, style = SWType.body())
            if (timestamp.isNotEmpty()) Text(timestamp, style = SWType.metadata(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!isRead) TextButton(modifier = Modifier.semantics { contentDescription = "Mark $title as read" }, enabled = !busy, onClick = onMarkRead) { Text("Mark as read") }
        }
    }
}

@Composable
fun SWStatus(text: String) {
    Surface(shape = RoundedCornerShape(SWTokens.radiusPill), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(text, modifier = Modifier.padding(horizontal = SWTokens.spaceSm, vertical = SWTokens.spaceXs),
            style = SWType.label(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Label and checkbox form one switch-access and TalkBack target. */
@Composable
fun SWCheckRow(label: String, checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = SWTokens.sizeControl)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = null)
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

@androidx.compose.ui.tooling.preview.Preview(name = "Large text", showBackground = true, fontScale = 1.6f)
@Composable
private fun SWLargeTypePreview() { SWComponentsPreview(dark = false) }

@androidx.compose.ui.tooling.preview.Preview(name = "Feed, light", showBackground = true)
@androidx.compose.ui.tooling.preview.Preview(name = "Feed, dark, large text", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, fontScale = 1.6f)
@Composable
private fun SWFeedPreview() {
    SWTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(SWTokens.spaceLg), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceLg)) {
                SWPost(author = "Community member", timestamp = "1 Jun 2027, 18:30", content = "Preview post content", likes = 1, busy = false, onLike = {})
                SWEventSummary(title = "Community event", detail = "Preview description", start = "1 Jun 2027, 18:30", location = "", confirmedCount = 1, isCancelled = false)
                SWOutlinedAction(title = "Register", accessibilityName = "Register for preview event", enabled = true, onClick = {})
                SWEventSummary(title = "Preview cancelled event", detail = "", start = "1 Jun 2027, 18:30", location = "", confirmedCount = null, isCancelled = true)
                SWDraftRow(content = "Preview local draft", state = "draft", error = "", position = 1, busy = false, onEdit = {}, onSubmit = {}, onRemove = {})
                SWDraftRow(content = "Preview pending draft", state = "sending", error = "", position = 2, busy = false, onEdit = {}, onSubmit = {}, onRemove = {})
                SWOwnershipOffer(clubName = "Preview club", isCandidate = true, busy = false, onReview = {}, onDecline = {}, onCancel = {})
                SWOwnershipOffer(clubName = "Preview club", isCandidate = false, busy = false, onReview = {}, onDecline = {}, onCancel = {})
                SWRegistrationRow(title = "Unavailable event", start = "", status = "confirmed", position = 1, busy = false, onCancel = {})
                SWRegistrationRow(title = "Preview event with a long title", start = "1 Jun 2027, 18:30", status = "waitlisted", position = 2, busy = false, onCancel = {})
                SWPeopleCard(name = "Community member", username = "member", location = "", status = "", busy = false, onFollow = {}, onBlock = {})
                SWPeopleCard(name = "Community member", username = "member", location = "", status = "pending", busy = false, onFollow = {}, onBlock = {})
                SWNotification(title = "Preview notification", message = "Preview message", timestamp = "1 Jun 2027, 18:30", isRead = false, busy = false, onMarkRead = {})
                SWNotification(title = "Preview notification", message = "Preview message", timestamp = "1 Jun 2027, 18:30", isRead = true, busy = false, onMarkRead = {})
            }
        }
    }
}

@Composable
private fun SWComponentsPreview(dark: Boolean) {
    SWTheme(dark = dark) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(SWTokens.spaceXl), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceLg)) {
                SWIdentity("SWOLO")
                SWPersonIdentity("SWOLO", "swolo", "")
                SWContentState("No notifications")
                SWStatus("Membership request pending")
                SWProfileHeader("SWOLO", "swolo")
                SWTonalField(value = "", onValueChange = {}, label = "Email", error = "Enter an email address")
                Button(onClick = {}, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) { Text("Sign in") }
            }
        }
    }
}
