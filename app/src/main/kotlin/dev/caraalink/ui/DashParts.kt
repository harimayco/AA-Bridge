package dev.caraalink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.caraalink.R
import dev.caraalink.ui.theme.Dash

/**
 * Flat background, on purpose. The old radial glow behind the status ring was decoration that made
 * the home screen read as a gadget instead of a tool; the keep-or-change decision is gone with it.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.dashGlow(glow: Color = Dash.Background): Modifier = background(Dash.Background)

/**
 * The one card the driver reads first: what is happening, and what to do about it.
 *
 * Same shape in every state -- icon, title, one sentence, then whatever actions that state offers --
 * so the screen does not have to be re-learnt when the status changes.
 */
@Composable
fun StatusCard(
    icon: Painter,
    tint: Color,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Dash.Surface)
            .border(1.dp, Dash.Border, shape)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = Dash.Text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = Dash.Muted, textAlign = TextAlign.Center)
        if (content != null) {
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

enum class Lamp { ON, OFF, ALERT }

/** One part of the link, shown under its icon with a word as well as a colour. */
@Composable
fun Telltale(icon: Painter, label: String, lamp: Lamp, modifier: Modifier = Modifier) {
    val color = when (lamp) {
        Lamp.ON -> Dash.Success
        Lamp.ALERT -> Dash.Warning
        Lamp.OFF -> Dash.Off
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = if (lamp == Lamp.OFF) 0.08f else 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            color = if (lamp == Lamp.OFF) Dash.Muted else Dash.Text,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/** The main action: solid teal, dark ink, 52dp minimum, grows with the system font. */
@Composable
fun GlowButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Dash.Accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = Dash.Ink,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

/** The main action when something needs the driver. */
@Composable
fun AmberButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Dash.Warning)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = Dash.InkWarning,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

/** The quiet secondary action. 48dp tall so it is a real touch target, not a line of text. */
@Composable
fun DashLink(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Dash.Accent, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** A group heading: the one place uppercase small caps are allowed. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier.padding(top = 20.dp, bottom = 8.dp),
        color = Dash.Muted,
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
    )
}

/** A rounded card that groups a few rows — one card per section, never a wall of rows. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Dash.Surface)
            .border(1.dp, Dash.Border, shape),
        content = content,
    )
}

/**
 * One tappable row: icon, label, optional supporting line, trailing chevron.
 *
 * Labels read in their own script's direction (the support row is Arabic on every phone) while
 * staying on the list's side.
 */
@Composable
fun ActionRow(
    icon: Painter,
    label: String,
    supporting: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val side = if (LocalLayoutDirection.current == LayoutDirection.Ltr) TextAlign.Left else TextAlign.Right
    val own = TextStyle(textDirection = TextDirection.Content, textAlign = side)
    ListItem(
        headlineContent = { Text(label, style = MaterialTheme.typography.bodyLarge.merge(own)) },
        supportingContent = supporting?.let {
            { Text(it, color = Dash.Muted, style = MaterialTheme.typography.bodySmall.merge(own)) }
        },
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = trailing ?: {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Dash.Muted,
                modifier = Modifier.size(18.dp),
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** The author's name, under the wordmark and at the foot of Settings. */
@Composable
fun Byline(modifier: Modifier = Modifier) {
    // The build in every screenshot a user sends.
    Text(
        "${stringResource(R.string.made_by)} \u00B7 v${dev.caraalink.BuildConfig.VERSION_NAME} (${dev.caraalink.BuildConfig.GIT_SHA})",
        modifier, color = Dash.Muted, style = MaterialTheme.typography.labelMedium,
    )
}

/** "AA BRIDGE" wordmark, the language chip (globe + country code) and the settings gear. */
@Composable
fun DashTopBar(languageCode: String, onOpenLanguage: () -> Unit, onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
    ) {
        Column {
            Text(stringResource(R.string.app_name), color = Dash.Text, style = MaterialTheme.typography.titleLarge)
            Byline()
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            LanguageChip(languageCode, onOpenLanguage)
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings), tint = Dash.Accent)
            }
        }
    }
}

/**
 * The language control: a globe and the two-letter code of the language on screen, at the top of
 * every page that has the top bar. Tapping it opens [LanguagePickerDialog].
 */
@Composable
private fun LanguageChip(code: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val label = stringResource(R.string.language_change) + ": " + code
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(Dash.Surface)
            .border(1.dp, Dash.Border, shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_language),
            contentDescription = null,
            tint = Dash.Text,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(code, color = Dash.Text, style = MaterialTheme.typography.labelLarge)
    }
}

/** System default, English, Bahasa Indonesia -- a plain radio list, readable in either language. */
@Composable
fun LanguagePickerDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val options = listOf(
        AppLanguage.SYSTEM to stringResource(R.string.language_system),
        AppLanguage.ENGLISH to stringResource(R.string.language_en),
        AppLanguage.INDONESIAN to stringResource(R.string.language_in),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                options.forEach { (tag, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPick(tag) }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = current == tag,
                            onClick = { onPick(tag) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = Dash.Accent,
                                unselectedColor = Dash.Muted,
                            ),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(label, color = Dash.Text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close), color = Dash.Accent)
            }
        },
    )
}
