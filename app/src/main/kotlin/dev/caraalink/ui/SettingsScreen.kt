package dev.caraalink.ui

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.caraalink.R
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.service.UsbLinkForegroundService
import dev.caraalink.settings.AppSettings
import dev.caraalink.settings.SettingsActivity
import dev.caraalink.ui.theme.Dash
import dev.caraalink.update.UpdateChecker
import kotlinx.coroutines.launch

/** Page with a back arrow and a title; Settings, Help, About and Nearby share it. */
@Composable
fun SubScreen(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize().dashBackdrop(), color = Color.Transparent, contentColor = Dash.Text) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = Dash.Text,
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(title, color = Dash.Text, style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = content)
        }
    }
}

/**
 * Settings, grouped by what the driver is trying to do: the car, the web accounts, and everything
 * that helps. One card per group, at most five rows each.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onHelp: () -> Unit, onAbout: () -> Unit, onSupport: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLanguage by remember { mutableStateOf(false) }
    SubScreen(stringResource(R.string.settings), onBack) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            SectionLabel(stringResource(R.string.settings_section_general))
            GroupCard {
                ActionRow(
                    icon = painterResource(R.drawable.ic_language),
                    label = stringResource(R.string.language_title),
                    supporting = languageSummary(context),
                    trailing = {
                        Text(
                            AppLanguage.code(context),
                            color = Dash.Muted,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    },
                ) { showLanguage = true }
            }
            WirelessCarRow()

            SectionLabel(stringResource(R.string.settings_section_car))
            GroupCard {
                ActionRow(
                    icon = painterResource(R.drawable.ic_server),
                    label = stringResource(R.string.open_aa),
                    supporting = stringResource(R.string.open_aa_hint),
                ) { AndroidAutoServer.openSettings(context) }
                ActionRow(
                    icon = rememberVectorPainter(Icons.Rounded.PlayArrow),
                    label = stringResource(R.string.settings_open_web),
                    supporting = stringResource(R.string.settings_open_web_hint),
                ) {
                    // Reaches the live session in this process. If the car is not connected yet the
                    // request waits and opens the moment it is, so this never fails silently.
                    dev.caraalink.web.WebLauncherBus.request(dev.caraalink.web.WebTarget.YOUTUBE)
                    Toast.makeText(context, context.getString(R.string.settings_open_web_toast), Toast.LENGTH_SHORT).show()
                }
            }

            var mmlRunning by remember { mutableStateOf(ConnectionStateHolder.snapshot.mmLinkActive) }
            DisposableEffect(Unit) {
                val main = Handler(Looper.getMainLooper())
                val listener: (dev.caraalink.connection.ConnectionSnapshot) -> Unit = { s ->
                    main.post { mmlRunning = s.mmLinkActive }
                }
                ConnectionStateHolder.addListener(listener)
                onDispose { ConnectionStateHolder.removeListener(listener) }
            }
            SectionLabel(stringResource(R.string.settings_section_mml))
            GroupCard {
                ActionRow(
                    icon = rememberVectorPainter(Icons.Rounded.PlayArrow),
                    label = stringResource(if (mmlRunning) R.string.settings_mml_stop else R.string.settings_mml_start),
                    supporting = stringResource(R.string.settings_mml_hint, AppSettings.mmlPort(context)),
                ) {
                    val svc = Intent(context, UsbLinkForegroundService::class.java)
                    if (mmlRunning) {
                        AppSettings.setLinkMode(context, AppSettings.LinkMode.CARBIT)
                        context.startService(svc.setAction(UsbLinkForegroundService.ACTION_STOP))
                        Toast.makeText(context, context.getString(R.string.settings_mml_stopped), Toast.LENGTH_SHORT).show()
                    } else {
                        val port = AppSettings.mmlPort(context)
                        AppSettings.setLinkMode(context, AppSettings.LinkMode.MMLINK)
                        context.startForegroundService(svc.setAction(UsbLinkForegroundService.ACTION_START_MML_TCP))
                        Toast.makeText(context, context.getString(R.string.settings_mml_started, port), Toast.LENGTH_SHORT).show()
                    }
                }
            }

            SectionLabel(stringResource(R.string.settings_section_accounts))
            GroupCard {
                ActionRow(
                    icon = painterResource(R.drawable.ic_web_youtube),
                    label = stringResource(R.string.account_youtube),
                    supporting = stringResource(R.string.settings_web_login_hint),
                ) { context.startActivity(dev.caraalink.web.WebLoginActivity.intent(context, dev.caraalink.web.WebTarget.YOUTUBE)) }
                ActionRow(
                    icon = painterResource(R.drawable.ic_web_netflix),
                    label = stringResource(R.string.account_netflix),
                    supporting = stringResource(R.string.settings_web_login_hint),
                ) { context.startActivity(dev.caraalink.web.WebLoginActivity.intent(context, dev.caraalink.web.WebTarget.NETFLIX)) }
                ActionRow(
                    icon = painterResource(R.drawable.ic_web_vidio),
                    label = stringResource(R.string.account_vidio),
                    supporting = stringResource(R.string.settings_web_login_hint),
                ) { context.startActivity(dev.caraalink.web.WebLoginActivity.intent(context, dev.caraalink.web.WebTarget.VIDIO)) }
            }

            SectionLabel(stringResource(R.string.settings_section_help))
            GroupCard {
                ActionRow(
                    icon = painterResource(R.drawable.ic_help),
                    label = stringResource(R.string.help),
                    onClick = onHelp,
                )
                ActionRow(
                    icon = rememberVectorPainter(Icons.Rounded.Share),
                    label = stringResource(R.string.home_send_logs),
                    supporting = stringResource(R.string.settings_send_logs_hint),
                ) {
                    scope.launch {
                        runCatching { shareLogs(context) }
                            .onFailure { Toast.makeText(context, it.toString(), Toast.LENGTH_LONG).show() }
                    }
                }
                ActionRow(
                    icon = rememberVectorPainter(Icons.Rounded.Refresh),
                    label = stringResource(R.string.settings_updates),
                ) { UpdateChecker.checkNow(context, manual = true) }
                ActionRow(
                    icon = painterResource(R.drawable.ic_coffee),
                    label = stringResource(R.string.support_action),
                    supporting = stringResource(R.string.support_if_helped),
                    onClick = onSupport,
                )
                ActionRow(
                    icon = rememberVectorPainter(Icons.Rounded.Info),
                    label = stringResource(R.string.settings_about),
                    onClick = onAbout,
                )
            }

            SectionLabel(stringResource(R.string.settings_section_advanced))
            GroupCard {
                ActionRow(
                    icon = painterResource(R.drawable.ic_tune),
                    label = stringResource(R.string.settings_advanced),
                ) { context.startActivity(Intent(context, SettingsActivity::class.java)) }
            }
            Byline(Modifier.padding(top = 18.dp, bottom = 16.dp))
        }
        if (showLanguage) {
            LanguagePickerDialog(
                current = AppLanguage.current(context),
                onPick = { tag ->
                    showLanguage = false
                    if (tag != AppLanguage.current(context)) AppLanguage.set(context, tag)
                },
                onDismiss = { showLanguage = false },
            )
        }
    }
}

@Composable
private fun languageSummary(context: Context): String = when (AppLanguage.current(context)) {
    AppLanguage.ENGLISH -> stringResource(R.string.language_en)
    AppLanguage.INDONESIAN -> stringResource(R.string.language_in)
    else -> stringResource(R.string.language_system)
}

/** The remembered car, with Forget; hidden when there is none. */
@Composable
private fun WirelessCarRow() {
    val context = LocalContext.current
    var car by remember { mutableStateOf(AppSettings.wirelessCar(context)) }
    val name = car?.name ?: return
    SectionLabel(stringResource(R.string.settings_wireless_car))
    GroupCard {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            headlineContent = { Text(name, style = MaterialTheme.typography.bodyLarge) },
            supportingContent = {
                Text(
                    stringResource(R.string.settings_wireless_car),
                    color = Dash.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            leadingContent = {
                Icon(painterResource(R.drawable.ic_car), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            trailingContent = {
                TextButton(onClick = {
                    AppSettings.setWirelessCar(context, null)
                    car = null
                }) { Text(stringResource(R.string.settings_forget), fontWeight = FontWeight.SemiBold) }
            },
        )
    }
}
