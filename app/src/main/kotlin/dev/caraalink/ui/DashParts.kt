package dev.caraalink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
import dev.caraalink.ui.theme.Grotesk
import dev.caraalink.ui.theme.Mono

/**
 * The cockpit backdrop: near-black with a faint engineering dot grid. One draw pass, no animation.
 */
fun Modifier.dashBackdrop(): Modifier = drawBehind {
    drawRect(Dash.Background)
    val step = 26.dp.toPx()
    val radius = 1.1.dp.toPx()
    val dot = Color.White.copy(alpha = 0.045f)
    var y = step / 2f
    while (y < size.height) {
        var x = step / 2f
        while (x < size.width) {
            drawCircle(dot, radius, Offset(x, y))
            x += step
        }
        y += step
    }
}

/** A 1dp hairline in the border colour; the cockpit's main separator instead of boxes. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Dash.Border))
}

enum class Lamp { ON, OFF, ALERT }

/**
 * One cell of the instrument strip: a small mono label with a status dot, and the value in mono
 * underneath. The dot carries the colour; the word carries the meaning.
 */
@Composable
fun StripCell(label: String, value: String, lamp: Lamp, modifier: Modifier = Modifier) {
    val dot = when (lamp) {
        Lamp.ON -> Dash.Success
        Lamp.ALERT -> Dash.Warning
        Lamp.OFF -> Dash.Off
    }
    val valueColor = when (lamp) {
        Lamp.ON -> Dash.Text
        Lamp.ALERT -> Dash.Warning
        Lamp.OFF -> Dash.Muted
    }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(6.dp))
            Text(label.uppercase(), color = Dash.Muted, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            value.uppercase(),
            color = valueColor,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = Mono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                letterSpacing = 0.6.sp,
            ),
            maxLines = 1,
        )
    }
}

/** Server / Link / Car in one row, separated by hairlines. */
@Composable
fun StatusStrip(
    server: Pair<String, Lamp>,
    link: Pair<String, Lamp>,
    car: Pair<String, Lamp>,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StripCell(stringResource(R.string.tile_server), server.first, server.second, Modifier.weight(1f))
        Box(Modifier.padding(horizontal = 12.dp).width(1.dp).height(30.dp).background(Dash.Border))
        StripCell(stringResource(R.string.tile_link), link.first, link.second, Modifier.weight(1f))
        Box(Modifier.padding(horizontal = 12.dp).width(1.dp).height(30.dp).background(Dash.Border))
        StripCell(stringResource(R.string.tile_car), car.first, car.second, Modifier.weight(1f))
    }
}

/** The main action: solid signal amber, dark ink, 52dp minimum, grows with the system font. */
@Composable
fun GlowButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Dash.Accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = Dash.Ink,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
}

/** In the cockpit amber is both "the action" and "needs you", so the alert button is the same one. */
@Composable
fun AmberButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    GlowButton(text, onClick, modifier)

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

/** A section heading: mono, uppercase, tracked. The cockpit's only small-caps label. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier.padding(top = 20.dp, bottom = 8.dp),
        color = Dash.Muted,
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.8.sp),
    )
}

/** A rounded card that groups a few rows — flat surface, small radius, hairline border. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp)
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
 * One tappable row: muted line icon, label, optional supporting line, trailing arrow. A hairline on
 * top separates it from whatever is above (a card's own border or the previous row).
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
        leadingContent = { Icon(icon, contentDescription = null, tint = Dash.Muted, modifier = Modifier.size(22.dp)) },
        trailingContent = trailing ?: {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Dash.Off,
                modifier = Modifier.size(18.dp),
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .drawBehind {
                drawLine(
                    color = Dash.Border,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .clickable(onClick = onClick),
    )
}

/** The author's name and build tag — Settings footer and About only, never the top bar. */
@Composable
fun Byline(modifier: Modifier = Modifier) {
    Text(
        "${stringResource(R.string.made_by)} \u00B7 v${dev.caraalink.BuildConfig.VERSION_NAME} (${dev.caraalink.BuildConfig.GIT_SHA})",
        modifier, color = Dash.Muted, style = MaterialTheme.typography.labelMedium,
    )
}

/**
 * Top bar: wordmark on the left, language chip (code + chevron) and the settings gear on the right.
 * No byline, no build hash — those live in About.
 */
@Composable
fun DashTopBar(languageCode: String, onOpenLanguage: () -> Unit, onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            stringResource(R.string.app_name).uppercase(),
            color = Dash.Text,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = Grotesk, letterSpacing = 0.8.sp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            val label = stringResource(R.string.language_change) + ": " + languageCode
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenLanguage)
                    .semantics { contentDescription = label }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(languageCode.uppercase(), color = Dash.Text, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(4.dp))
                Icon(
                    painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = Dash.Muted,
                    modifier = Modifier.size(14.dp),
                )
            }
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(44.dp)) {
                Icon(
                    Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.settings),
                    tint = Dash.Muted,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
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
