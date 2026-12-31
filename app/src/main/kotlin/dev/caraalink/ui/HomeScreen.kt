package dev.caraalink.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.caraalink.R
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionPhase
import dev.caraalink.connection.ConnectionSnapshot
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.connection.WirelessPhase
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.service.UsbLinkForegroundService
import dev.caraalink.settings.AppSettings
import dev.caraalink.ui.theme.Dash
import dev.caraalink.ui.theme.Mono
import dev.caraalink.wireless.HotspotStatus
import dev.caraalink.wireless.WaitingOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SERVER_POLL_MS = 2_000L

/** True while the screen is resumed: polls the head unit server every 2 s. */
@Composable
fun rememberServerRunning(): Boolean {
    var running by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                running = withContext(Dispatchers.IO) { AndroidAutoServer.isRunning() }
                delay(SERVER_POLL_MS)
            }
        }
    }
    return running
}

@Composable
private fun rememberConnection(): ConnectionSnapshot {
    var snapshot by remember { mutableStateOf(ConnectionStateHolder.snapshot) }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val listener: (ConnectionSnapshot) -> Unit = { s -> main.post { snapshot = s } }
        ConnectionStateHolder.addListener(listener)
        onDispose { ConnectionStateHolder.removeListener(listener) }
    }
    return snapshot
}

/** The wordmark on screens without the gear and language chip (Setup). */
@Composable
fun BrandBar(modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(
            stringResource(R.string.app_name).uppercase(),
            color = Dash.Text,
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

/** Starts the wireless search: the remembered car, or [address] when the driver picked one. */
fun startWireless(context: Context, address: String? = null, name: String? = null) {
    val intent = Intent(context, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_START_WIRELESS)
    if (address != null) intent.putExtra(UsbLinkForegroundService.EXTRA_CAR_ADDRESS, address).putExtra(UsbLinkForegroundService.EXTRA_CAR_NAME, name)
    context.startForegroundService(intent)
}

/** Opens the session's listening ports and waits for the car to dial in over this phone's own hotspot. */
fun startHotspot(context: Context) {
    val intent = Intent(context, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_START_HOTSPOT)
    context.startForegroundService(intent)
}

/**
 * The phone and the car are on the same Wi-Fi already (a router, or the car's own hotspot the phone
 * joined). Same listening session as the hotspot, minus the hotspot instructions.
 */
fun startSharedNetwork(context: Context) {
    val intent = Intent(context, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_START_SHARED_NETWORK)
    context.startForegroundService(intent)
}

/** Opens the MM-Link TCP listener (testable with any VNC viewer; see Settings → MM-Link). */
fun startMmLinkTcp(context: Context) {
    context.startForegroundService(
        Intent(context, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_START_MML_TCP),
    )
}

private fun retryWireless(context: Context, connection: ConnectionSnapshot) {
    val car = carToRetry(connection, AppSettings.wirelessCar(context))
    startWireless(context, car?.address, car?.name)
}

private fun stopLink(context: Context) {
    context.startService(Intent(context, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_STOP))
}

/** Zips the logs and opens the share sheet; shared by Settings and Setup. */
suspend fun shareLogs(context: Context) {
    val intent = withContext(Dispatchers.IO) { DiagnosticLogger(context, "app").shareAllLogsIntent() }
    context.startActivity(Intent.createChooser(intent, null))
}

@Composable
fun SendLogsLink() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    DashLink(stringResource(R.string.home_send_logs)) {
        scope.launch {
            runCatching { shareLogs(context) }
                .onFailure { Toast.makeText(context, it.toString(), Toast.LENGTH_LONG).show() }
        }
    }
}

/**
 * Home in the cockpit style: one left-aligned status block, an instrument strip, one amber primary
 * action, then flat hairline-separated rows. No cards around the status, no banner, no bottom bar.
 */
@Composable
fun HomeScreen(onOpenSettings: () -> Unit, onOpenNearby: () -> Unit) {
    val context = LocalContext.current
    val serverRunning = rememberServerRunning()
    val connection = rememberConnection()
    val carConnected = connection.phase.isCarConnected()
    val state = homeState(serverRunning, carConnected, connection.wireless, connection.aaNotResponding)
    val searchName = carToRetry(connection, AppSettings.wirelessCar(context))?.name
    val carName = connection.carName ?: searchName ?: stringResource(R.string.state_connected)
    val alert = state == HomeState.NEEDS_TAP || state == HomeState.NOT_RESPONDING ||
        state == HomeState.NOT_FOUND || state == HomeState.WIFI_OFF
    var showLanguage by remember { mutableStateOf(false) }

    val dotColor: Color = when {
        alert -> Dash.Warning
        state == HomeState.CONNECTED -> Dash.Success
        state == HomeState.SEARCHING || state == HomeState.CONNECTING || state == HomeState.WAITING_HOTSPOT -> Dash.Accent
        else -> Dash.Muted
    }
    val heroProgress: Float = when (state) {
        HomeState.READY -> 0.38f
        HomeState.SEARCHING -> 0.68f
        HomeState.CONNECTING, HomeState.WAITING_HOTSPOT -> 0.78f
        HomeState.CONNECTED -> 1f
        HomeState.NEEDS_TAP -> 0.84f
        HomeState.NOT_RESPONDING -> 0.45f
        HomeState.NOT_FOUND -> 0.58f
        HomeState.WIFI_OFF -> 0.52f
    }
    val heroCode: String = when (state) {
        HomeState.READY -> "READY"
        HomeState.SEARCHING -> "SEARCH"
        HomeState.CONNECTING, HomeState.WAITING_HOTSPOT -> "LINK"
        HomeState.CONNECTED -> "LINKED"
        HomeState.NEEDS_TAP -> "ACTION"
        HomeState.NOT_RESPONDING -> "STUCK"
        HomeState.NOT_FOUND -> "NO CAR"
        HomeState.WIFI_OFF -> "WIFI"
    }
    val heroBusy = state == HomeState.SEARCHING || state == HomeState.CONNECTING || state == HomeState.WAITING_HOTSPOT
    val title = when (state) {
        HomeState.READY -> stringResource(R.string.home_ready_title)
        HomeState.NEEDS_TAP -> stringResource(R.string.home_needs_tap_title)
        HomeState.NOT_RESPONDING -> stringResource(R.string.car_not_responding_title)
        HomeState.CONNECTED -> carName
        HomeState.SEARCHING, HomeState.CONNECTING -> searchName ?: stringResource(R.string.nearby_your_car)
        HomeState.WAITING_HOTSPOT -> stringResource(R.string.home_hotspot_waiting_title)
        HomeState.NOT_FOUND -> if (connection.wireless == WirelessPhase.FAILED) {
            stringResource(R.string.home_failed_title, searchName ?: "")
        } else {
            stringResource(R.string.home_not_found_title)
        }
        HomeState.WIFI_OFF -> stringResource(R.string.home_wifi_off_title)
    }
    val body = when (state) {
        HomeState.READY -> R.string.home_ready_body
        HomeState.NEEDS_TAP -> R.string.home_needs_tap_body
        HomeState.NOT_RESPONDING -> R.string.home_not_responding_body
        HomeState.CONNECTED -> R.string.home_connected_body
        HomeState.SEARCHING -> R.string.home_searching_body
        HomeState.CONNECTING -> R.string.home_connecting_body
        HomeState.WAITING_HOTSPOT -> if (connection.waitingOn == WaitingOn.SHARED_NETWORK) {
            R.string.home_shared_waiting_body
        } else {
            R.string.home_hotspot_waiting_body
        }
        HomeState.NOT_FOUND -> R.string.home_not_found_body
        HomeState.WIFI_OFF -> R.string.home_wifi_off_body
    }

    val cable = carConnected && connection.link == CarLink.CABLE
    val linkValue = when {
        !carConnected -> stringResource(R.string.strip_none)
        connection.mmLinkActive -> stringResource(R.string.strip_mml_short)
        cable -> stringResource(R.string.link_cable_short)
        else -> stringResource(R.string.link_wireless_short)
    }
    val linkLamp = when {
        carConnected -> Lamp.ON
        state == HomeState.WIFI_OFF -> Lamp.ALERT
        else -> Lamp.OFF
    }

    Column(Modifier.fillMaxSize().dashBackdrop().systemBarsPadding()) {
        DashTopBar(
            languageCode = AppLanguage.code(context),
            onOpenLanguage = { showLanguage = true },
            onOpenSettings = onOpenSettings,
        )
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(14.dp))

            // --- The cockpit hero: the car, its gauge and the airflow behind it. The status
            // words and dot are in the plate/gauge, so the block below starts at the title. ---
            CockpitHero(
                tone = dotColor,
                progress = heroProgress,
                plate = heroCode,
                headlightsOn = state != HomeState.READY,
                busy = heroBusy,
            )
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Dash.Text)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = Dash.Muted)

            if (state == HomeState.WAITING_HOTSPOT) {
                Spacer(Modifier.height(12.dp))
                val status = when (connection.hotspotStatus) {
                    HotspotStatus.SEARCHING -> R.string.home_hotspot_searching
                    HotspotStatus.GREETED -> R.string.home_hotspot_greeted
                    HotspotStatus.NOT_FOUND -> R.string.home_hotspot_not_found
                    HotspotStatus.IDLE -> null
                }
                status?.let {
                    Text(
                        stringResource(it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (connection.hotspotStatus == HotspotStatus.NOT_FOUND) Dash.Warning else Dash.Muted,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    stringResource(R.string.home_hotspot_waiting_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Dash.Muted,
                )
                connection.hotspotAddress?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.home_hotspot_address, it),
                        style = MaterialTheme.typography.labelMedium,
                        color = Dash.Muted,
                    )
                }
            }
            if (state == HomeState.NEEDS_TAP) {
                Spacer(Modifier.height(14.dp))
                MenuHint(stringResource(R.string.menu_start_server))
            }
            if (state == HomeState.NOT_RESPONDING) {
                Spacer(Modifier.height(14.dp))
                MenuHint(stringResource(R.string.menu_stop_server), stringResource(R.string.menu_start_server))
            }
            if (state == HomeState.NOT_FOUND) {
                connection.suggestion?.let { found ->
                    Spacer(Modifier.height(14.dp))
                    SuggestionTile(found.name) { startWireless(context, found.address, found.name) }
                }
            }

            Spacer(Modifier.height(22.dp))
            StatusStrip(
                server = (if (serverRunning) stringResource(R.string.state_running) else stringResource(R.string.state_off)) to
                    (if (serverRunning && state != HomeState.NOT_RESPONDING) Lamp.ON else Lamp.ALERT),
                link = linkValue to linkLamp,
                car = (if (carConnected) stringResource(R.string.state_connected) else stringResource(R.string.strip_none)) to
                    (if (carConnected) Lamp.ON else Lamp.OFF),
            )

            Spacer(Modifier.height(20.dp))
            LinkModePicker(connection)

            Spacer(Modifier.height(20.dp))
            Hairline()
            Spacer(Modifier.height(20.dp))

            HomeActions(state, connection, onOpenNearby)

            // --- Always available, whatever the state: the way into Android Auto itself. ---
            Spacer(Modifier.height(18.dp))
            ActionRow(
                icon = painterResource(R.drawable.ic_server),
                label = stringResource(R.string.open_aa),
                supporting = stringResource(R.string.open_aa_hint),
            ) { AndroidAutoServer.openSettings(context) }
            Spacer(Modifier.height(28.dp))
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

/**
 * The two car protocols, one tap apart. Tapping a mode switches for real: MM-Link starts its
 * TCP listener (or takes the JVC accessory), Carbit/QDLink stops any MM-Link session so the
 * usual cable/Wi-Fi flows own the screen again. A live session always wins over the remembered
 * preference, so plugging the other kind of car in flips the picker by itself.
 */
@Composable
private fun LinkModePicker(connection: ConnectionSnapshot) {
    val context = LocalContext.current
    var preferred by remember { mutableStateOf(AppSettings.linkMode(context)) }
    val selected = when {
        connection.mmLinkActive -> AppSettings.LinkMode.MMLINK
        connection.phase.isCarConnected() -> AppSettings.LinkMode.CARBIT
        else -> preferred
    }
    SectionLabel(stringResource(R.string.link_mode_section))
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Dash.Surface).border(1.dp, Dash.Border, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        LinkModeSegment(
            icon = R.drawable.ic_usb,
            label = stringResource(R.string.link_mode_carbit),
            isSelected = selected == AppSettings.LinkMode.CARBIT,
            modifier = Modifier.weight(1f),
        ) {
            preferred = AppSettings.LinkMode.CARBIT
            AppSettings.setLinkMode(context, AppSettings.LinkMode.CARBIT)
            if (connection.mmLinkActive) stopLink(context)
        }
        LinkModeSegment(
            icon = R.drawable.ic_devices,
            label = stringResource(R.string.link_mode_mml),
            isSelected = selected == AppSettings.LinkMode.MMLINK,
            modifier = Modifier.weight(1f),
        ) {
            preferred = AppSettings.LinkMode.MMLINK
            AppSettings.setLinkMode(context, AppSettings.LinkMode.MMLINK)
            if (!connection.mmLinkActive) startMmLinkTcp(context)
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(
            if (selected == AppSettings.LinkMode.MMLINK) R.string.link_mode_mml_hint else R.string.link_mode_carbit_hint,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = Dash.Muted,
    )
    if (selected == AppSettings.LinkMode.MMLINK) {
        Spacer(Modifier.height(10.dp))
        MmlAddressCard(connection) {
            if (!connection.mmLinkActive) {
                preferred = AppSettings.LinkMode.MMLINK
                startMmLinkTcp(context)
            }
        }
    }
}

@Composable
private fun LinkModeSegment(
    icon: Int,
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier.height(48.dp).clip(shape)
            .background(if (isSelected) Dash.Accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            painterResource(icon), contentDescription = null,
            tint = if (isSelected) Dash.Ink else Dash.Muted,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            color = if (isSelected) Dash.Ink else Dash.Text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * While MM-Link is the mode: its address for a VNC viewer (tap copies it), or the USB state.
 * Tapping the card while nothing is listening starts the listener.
 */
@Composable
private fun MmlAddressCard(connection: ConnectionSnapshot, onTapIdle: () -> Unit) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(12.dp)
    val address = connection.mmLinkAddress
    val viewerConnected = connection.phase == ConnectionPhase.STREAMING
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Dash.Surface).border(1.dp, Dash.Border, shape)
            .clickable {
                when {
                    address != null -> {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard.setPrimaryClip(ClipData.newPlainText("MM-Link", address))
                        Toast.makeText(context, context.getString(R.string.mml_address_copied), Toast.LENGTH_SHORT).show()
                    }
                    !connection.mmLinkActive -> onTapIdle()
                }
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_wifi), contentDescription = null,
                tint = Dash.Accent, modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(if (connection.mmLinkActive) R.string.mml_listening_title else R.string.link_mode_mml),
                style = MaterialTheme.typography.bodyLarge, color = Dash.Text,
            )
            Spacer(Modifier.weight(1f))
            if (connection.mmLinkActive && address != null) {
                Text(
                    stringResource(R.string.mml_copy_hint),
                    style = MaterialTheme.typography.bodySmall, color = Dash.Muted,
                )
            } else if (!connection.mmLinkActive) {
                Text(
                    stringResource(R.string.settings_mml_start),
                    style = MaterialTheme.typography.bodySmall, color = Dash.Accent,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            address != null -> {
                Text(
                    stringResource(R.string.mml_open_viewer_hint),
                    style = MaterialTheme.typography.bodyMedium, color = Dash.Muted,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    address,
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = Mono),
                    color = Dash.Text,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(if (viewerConnected) R.string.mml_viewer_connected else R.string.mml_waiting_viewer),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (viewerConnected) Dash.Success else Dash.Muted,
                )
            }
            connection.mmLinkActive -> Text(
                stringResource(R.string.mml_via_usb),
                style = MaterialTheme.typography.bodyMedium, color = Dash.Muted,
            )
            else -> Text(
                stringResource(R.string.mml_not_running_hint, AppSettings.mmlPort(context)),
                style = MaterialTheme.typography.bodyMedium, color = Dash.Muted,
            )
        }
    }
}

/**
 * The primary action and the secondary rows of the current state. Every state offers exactly one
 * filled button at most; everything else is a flat row under "Other ways".
 */
@Composable
private fun HomeActions(state: HomeState, connection: ConnectionSnapshot, onOpenNearby: () -> Unit) {
    val context = LocalContext.current
    when (state) {
        HomeState.READY -> {
            GlowButton(stringResource(R.string.home_connect_wireless), onOpenNearby)
            OtherWays {
                ActionRow(
                    painterResource(R.drawable.ic_wifi),
                    stringResource(R.string.home_hotspot),
                ) { startHotspot(context) }
                ActionRow(
                    painterResource(R.drawable.ic_devices),
                    stringResource(R.string.home_shared_network),
                ) { startSharedNetwork(context) }
            }
        }
        HomeState.SEARCHING, HomeState.CONNECTING -> {
            Spacer(Modifier.height(2.dp))
            ActionRow(painterResource(R.drawable.ic_car), stringResource(R.string.home_use_another_car)) { onOpenNearby() }
        }
        HomeState.WAITING_HOTSPOT -> {
            Spacer(Modifier.height(2.dp))
            ActionRow(painterResource(R.drawable.ic_wifi), stringResource(R.string.home_disconnect)) { stopLink(context) }
        }
        HomeState.CONNECTED -> if (connection.link == CarLink.WIRELESS || connection.link == CarLink.HOTSPOT || connection.mmLinkActive) {
            Spacer(Modifier.height(2.dp))
            ActionRow(painterResource(R.drawable.ic_wifi), stringResource(R.string.home_disconnect)) { stopLink(context) }
        }
        HomeState.NEEDS_TAP, HomeState.NOT_RESPONDING -> {
            GlowButton(stringResource(R.string.open_aa), onClick = { AndroidAutoServer.openSettings(context) })
        }
        HomeState.NOT_FOUND -> {
            GlowButton(stringResource(R.string.home_try_again), onClick = { retryWireless(context, connection) })
            OtherWays {
                ActionRow(painterResource(R.drawable.ic_car), stringResource(R.string.home_choose_car)) { onOpenNearby() }
                ActionRow(
                    painterResource(R.drawable.ic_wifi),
                    stringResource(R.string.home_hotspot),
                ) { startHotspot(context) }
                ActionRow(
                    painterResource(R.drawable.ic_devices),
                    stringResource(R.string.home_shared_network),
                ) { startSharedNetwork(context) }
            }
        }
        HomeState.WIFI_OFF -> {
            GlowButton(
                stringResource(R.string.home_wifi_settings),
                onClick = { context.startActivity(Intent(Settings.Panel.ACTION_WIFI)) },
            )
            OtherWays {
                ActionRow(
                    rememberVectorPainter(Icons.Rounded.Refresh),
                    stringResource(R.string.home_try_again),
                ) { retryWireless(context, connection) }
            }
        }
    }
}

/** Label + flat rows for the alternatives to the primary action. */
@Composable
private fun OtherWays(content: @Composable () -> Unit) {
    Spacer(Modifier.height(16.dp))
    SectionLabel(stringResource(R.string.home_other_ways))
    content()
}

/** A device with the remembered car's name, one tap away. */
@Composable
private fun SuggestionTile(name: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Dash.Surface)
            .border(1.dp, Dash.Border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_car), contentDescription = null, tint = Dash.Accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.home_found_nearby, name), color = Dash.Text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Start)
    }
}
