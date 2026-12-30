# MM-Link support — reverse engineering notes & implementation plan

Status: **plan only — no code written**. Clean-room: no code, native libraries, keys, certificates or
licence blobs from the MM-Link APK may be copied into AA-Bridge. Only open protocols are implemented
(RFB / RFC 6143, TLS, UPnP/SSDP, Android Open Accessory, MediaCodec H.264), validated against
observable wire behaviour and our own hardware.

> **v3.0.0-alpha1 (in progress, no HU yet)** — implemented what can be done without a car:
> clean-room RFB 3.8 server (None security, Raw + Tight-JPEG, unit tests), `CarSession.startMml()`
> rendering AA/Cockpit into an `ImageReader` at 1024×600/30 fps, TCP bearer on port 5900
> (testable with any VNC viewer, `vnccmd:v=1;t=L;p=5900`), USB accessory bearer declared for
> `com.jvckenwood`/`mmlink`/`1.0`, `MmlCommand` parser, Settings toggle + port preference.
> Missing (needs a real HU/capture): password/reverse auth, TLS, signature/trust, VA H.264 (RFB4),
> UPnP/SSDP advertiser, USB tethering, Bluetooth bootstrap. Capture steps: `docs/mm-link-capture.md`.

Target app under study: `MM-Link+for+Display+Audio_1.3.0_APKPure.apk`
(`com.jvckenwood.mmlink`, versionName 1.3.0, versionCode 169189). It is a JVC Kenwood-branded build
of the **RealVNC Automotive Mobile Solution sample server**
(`com.realvnc.androidsampleserver.*`, `VNCAutomotive-MobileSolution-Server/…`). The phone is the
RFB **server / screen source**; the Display Audio head unit is the **viewer** and sends touch/keys
back.

---

## 1. Confirmed facts from the APK (evidence, no guessing)

All extracted statically from the APK on 2026-12-30. Strings quoted verbatim.

### 1.1 Manifest / components

- Package `com.jvckenwood.mmlink`, `versionCode=169189`, `versionName=1.3.0`.
- Permissions: `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_NETWORK_STATE`,
  `CHANGE_WIFI_MULTICAST_STATE`, `BLUETOOTH`, `BLUETOOTH_ADMIN`, `BLUETOOTH_CONNECT`, `INTERNET`,
  `RECEIVE_BOOT_COMPLETED`, `VIBRATE`, `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`,
  `POST_NOTIFICATIONS`, `GET_TASKS`, **`READ_FRAME_BUFFER`**, **`INJECT_EVENTS`**.
- Feature: `android.hardware.usb.accessory`.
- `UsbAccessoryProxy` (exported=false) has intent filters for
  `android.hardware.usb.action.USB_ACCESSORY_ATTACHED` (meta-data
  `@xml/accessory_filter`) and the custom `com.jvckenwood.mmlink.ACTION_USB_ACCESSORY_ATTACHED`.
- `res/xml/accessory_filter.xml`:
  `<usb-accessory manufacturer="com.jvckenwood" model="mmlink" version="1.0" .../>`
  (dex checks also cover description `'mmlink'`, serial `serial_number`, and URI
  `https://play.google.com/store/apps/details?id=com.jvckenwood.mmlink`).
  Exact rejection messages in dex:
  `Accessory doesn't match manufacturer: com.jvckenwood has: …`,
  `Accessory doesn't match model: mmlink has: …`,
  `Accessory doesn't match description: 'mmlink' has: '…'`,
  `Accessory doesn't match version: 1.0 has: …`,
  `Accessory doesn't match serial: serial_number has: …`,
  `Accessory doesn't match URI: 'https://play.google.com/store/apps/details?id=com.jvckenwood.mmlink' has: '…'`.
- Foreground service `VncServerService` (`foregroundServiceType=48` = `connectedDevice(16) | mediaProjection(32)`).
- Receivers: `USBReceiver` (`TETHER_STATE_CHANGED`, `BOOT_COMPLETED`), `StartOnBootReceiver`.
- Accessibility service `com.realvnc.vncserver.android.implementation.ContextInformationAccessibilityService`
  (`BIND_ACCESSIBILITY_SERVICE`, `res/xml/accessibility_service_config.xml`).
- Activities: `LauncherActivity`, `VNCMobileServerProxy`, `UsbAccessoryProxy`, `VNCMobileServer`,
  `MediaProjectionActivity`, plus RealVNC sample preferences/tutorial activities.
- Preferences keys (from `res/xml/preferences.xml`): `vnc_port`, `vnc_enable_network_advertiser`,
  `vnc_allow_view_only`, `vnc_encryption`, `vnc_authtypes`, `vnc_signature_validation`,
  `vnc_accept_prompt`, `should_show_bt_dialog`.

### 1.2 Bearers and command strings (`vnccmd:…`)

The whole transport selection is a small ASCII command string. Formats found in `classes.dex`:

| String | Meaning |
|---|---|
| `vnccmd:v=1;t=AAP` | USB accessory bearer (Android Open Accessory) |
| `vnccmd:v=1;t=USB` | USB tethering bearer |
| `vnccmd:v=1;t=L;p=5900` / `vnccmd:v=1;t=L;p=%d` | TCP **listen** on port (default 5900; `vnc_port` pref) |
| `vnccmd:v=1;t=C;a=%s;p=%d` | TCP **connect** to address `a` port `p` (reverse connect) |
| `vnccmd:v=1;t=` (prefix) | generic builder |

Related dex log lines: `Command string of type …`, `Failed to connect with command string …`,
`Cannot initiate connection with command string: no service interface`,
`Cannot network listen, no service connection`, `LISTENING`, `DISCONNECT_AND_STOP_LISTENING`.

### 1.3 Discovery — UPnP/SSDP network advertiser

- Native lib `libvncnetworkadvertisersdk.so` / `libvncnetworkadvertiserjni.so`:
  `VNC Automotive Network Advertiser SDK`, full libupnp/miniserver stack
  (`UpnpSendAdvertisement`, `ssdp:discover`, `IP_ADD_MEMBERSHIP`, `SSDPAdvertisementInterval`,
  `VNCUPnPDeviceImpl`, `MobileSolutionService`, `CommandString`, `VNCNetworkAdvertiserRegisterInterface`,
  `VNCNetworkAdvertiserSetDeviceDetails/SetDeviceIdentity`, license API
  `VNCNetworkAdvertiserAddLicense`).
- Advertised service (from earlier pass): type
  `urn:upnp-vncautomotive-com:service:MobileSolution:1`, serviceId `MobileSolution1-1`,
  description `/service.xml`.
- `CHANGE_WIFI_MULTICAST_STATE` + `MulticastLock under-locked com.realvnc.networkadvertisersdk`.
- Dex strings: `initializeBTNetworking: Already created advertiser`,
  `Cannot initialise BT + network advertiser no service connection`, `should_show_bt_dialog`.

### 1.4 RFB protocol and video

- Server identification prefix: `VNCAutomotive-MobileSolution-Server/…`.
- RFB versions referenced: `RFB 003.008` and `RFB 004.001`.
- Transports under TLS (rustls / native crypto in the APK); TLS 1.2/1.3.
- Dex log/diagnostic strings:
  - `Got SetEncodings with values: …`
  - `Encoding changed to VA H.264 (RFB4)`
  - `binaryAccelerationRequest`
  - `Checking H.264 encoder support` / `H.264 support is enabled/disabled. H.264 support requires OpenGL ES 2.0 or higher`
  - `Default to H.264 Baseline`, `Setting H.264 level to 3.1` / `4.1`
  - `Restart the H.264 encoder to generate an I-Frame`
  - `Unexpected byte 0x%02X at start of H.264 buffer`
  - `Viewer H.264 encoder support changed, requesting server side scaling`
  - `Not checking H.264 encoder support as server does not support H.264` /
    `… as viewer does not support H.264`
  - `Considering sending DS in response to orientation change` (DS = SetDesktopSize)
  - `Enabling/Disabling RFB4 support failed`
- H.264 is an extension (`VA H.264 (RFB4)`) with default Baseline profile; **JPEG is the fallback**
  (`libvncencoder-jpeg.so`, standard RFB Tight/JPEG-ish path) and Raw/standard RFB is the baseline.

### 1.5 Authentication / trust

- Two-way / reverse authentication with a trust prompt:
  - `ACTION_TRUST_VIEWER`, `REVAUTH_PROMPT`, `AUTH_ACCEPT`, `TrustViewerDialog`.
  - Log strings: `Cannot handle auth details from viewer, no server state available`,
    `Cannot handle reverse auth intent, no server state available`,
    `Cannot handle trust viewer intent, no server state available`,
    `Cannot trust viewer, no service connection`.
  - Prefs: `vnc_encryption`, `vnc_authtypes`, `vnc_signature_validation`, `vnc_accept_prompt`.
- Exact security-type numbers and the reverse-auth message format are **UNKNOWN** until captured.

### 1.6 Screen capture, input and rotation

- Capture by `MediaProjection` (`MediaProjectionActivity`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`,
  `READ_FRAME_BUFFER`).
- Input from HU injected via `ContextInformationAccessibilityService` + `INJECT_EVENTS`
  (`EmbeddedRemoteControl`/`SamsungRemoteControl` variants in the SDK).
- Orientation handled with hidden `IRotationWatcher` (dex: `Could not set orientation lock to …`,
  `Exception when trying to remove rotation watcher`, `Disable and reenable orientation override
  after accessibility service availability change`).
- USB tethering handling: `Exception when trying to start tethering: …`,
  `Determined that USB tethering IP address is …`,
  `Exception when trying to get available tethered interfaces: …`.

### 1.7 What we still do NOT know (measure, do not guess)

| Unknown | Why it matters | How to resolve |
|---|---|---|
| AAP bearer framing (`AAPBearerReader/Writer`) | First bytes after `openAccessory()` on USB | usbmon capture or hex-log trial against real HU |
| RFB security types offered (`vnc_authtypes`) and TLS cert behaviour | Handshake with HU | logcat + TLS capture; read `SecurityTypes` server→client during probe |
| VA H.264 (RFB4) encoding number + frame framing (NAL boundaries, config, `binaryAccelerationRequest`) | H.264 path | capture from real HU after `Got SetEncodings`, or stay on standard JPEG/Raw first |
| Whether HU accepts standard RFB 3.8 security (None/VncAuth over TLS) and JPEG/Raw | Determines MVP scope | probe real HU with a standard RFB server |
| UPnP `service.xml` body and SOAP action arguments (command strings) | WiFi discovery | PCAPdroid (UDP 1900 + HTTP/SOAP) |
| Bluetooth bootstrap UUID/flow | BT kick-off only | btsnoop capture |
| `SetDesktopSize` / rotation expectations of this HU | Layout/orientation | live capture + trial |
| Audio path (HU expects audio over AA/A2DP/AUX?) | End-to-end usability | observe real MM-Link session + HU behaviour |

---

## 1.8 Auth & security deep dive (round 3 — decompiled source)

Decompiled into Java with jadx (`%TEMP%\mml_jadx`); all class/method names below are from the APK.

### Security preferences and their defaults in this JVC build

| Pref | UI meaning | Default (this build) | Where read |
|---|---|---|---|
| `vnc_encryption` | "Whether to encrypt the connection to the viewer" | **false** (`Ke.b = false`, also written by `Me.e()` on first run) | `Me.A()` → `VncServerService.e0()` → SDK `Di.G(1/0)` |
| `vnc_authtypes` | "Types of user/password authentication to negotiate with viewer" — values `0=Reverse`, `1=None`, `2=Password`, `3=Username + password` (`arrays.xml`) | **`[1]` = None** (`authtypes_defaults`) | `Me.j()` → `VncServerService.e0()` → SDK `Di.E(int[])` |
| `vnc_signature_validation` | "Internet signature validation — whether to authenticate the viewer's key (requires authentication or encryption to be enabled)" | **true** (`getBoolean(..., true)`) | `Me.Y()` |
| `vnc_accept_prompt` | "Whether to prompt to accept or reject incoming connections" | **false** (`Ke.c = false`) | `Me.X()` → `VncServerService.f0()` auto-accepts (`Di.f(true)`) when off; `t=L` listen + on shows `VncServerAcceptDialog` (`Gi`) |
| `vnc_allow_view_only` | allow view-only viewer | true | `Me.C()` → blacklists remote-control methods that inject |
| `vnc_clipboard` / `vnc_clipboard_on_connect` | clipboard sync | true / false | `Me.z()` / `Me.M()` → `Di.q(1/2, …)` |

So the stock JVC configuration is: **no encryption, auth type None, no accept prompt**; signature validation is on
but its own summary says it only applies when authentication or encryption is enabled.

### Architectural flow (who talks to the SDK)

- `Di` is the SDK facade (implemented by `com.realvnc.vncserver.android.implementation.j`).
  Security calls used by the app: `G(1/0)` encryption, `E(int[] authtypes)`, `s(1024)` start keygen,
  `I(byte[])` set key pair, `f(z)` accept/reject connection, `g(z)` accept/reject remote key,
  `j(z)` accept/reject auth, `z(user, pass)` provide credentials ("provideAuth").
- JNI (`u.java`): `a(String,String)` = provideAuth, `a(boolean)` = acceptAuth, `i(boolean)` /
  `b(boolean)` = acceptRemoteKey; native error strings include `VNCServerCoreGetServerSignature failed`,
  `InvalidSignature`, `RemoteKey: can't create signature array`.
- Server key pair: `VncServerService.p1()` calls `Di.s(1024)` (1024-bit key generation, state `KEYGEN`);
  the key pair comes back via `C0(Di, byte[])` and is stored app-privately as file `VNCMobileServer.key`
  (read back with `d.I(bytes)` on start). Used for signature/encryption modes, not for plain None.
- Transport security: RFB `003.008` / `004.001`, server ID `VNCAutomotive-MobileSolution-Server/…`;
  `libvncserver.so` embeds **rustls 0.20.6** (TLS 1.2/1.3, ring 0.16.20) — encryption is TLS when enabled.
  Error `vnc_40`: "RFB protocol or AES checksum is corrupted, or there is no matching authentication key with
  the H/U side" → an AES-checksum/paired-key mode exists in VNC Automotive (exact wire form **UNKNOWN**).
- `authtypes` are the **server's** negotiation list (`Di.E`), not the viewer's; the viewer picks among them.
  Values 0–3 are app-level labels; their RFB wire security-type numbers are inside the native lib (**UNKNOWN**).

### Command string and signature (`vnccmd:`)

- `defpackage.C0332li` extends `AbstractC0354mi` and parses `vnccmd:` strings: fields `k=v` separated by `;`,
  strictly `v=1` first, type field `t` limited to 1–16 chars `[A-Z0-9_]`; invalid → error 44.
  Fields can carry base64-ish values decoded by `C0332li.i()` using `AbstractC0641zk.a(..., 16)` — the custom
  decoder uses alphabet `A-Za-z0-9+/` (standard) with a variant table; `sig` is a field decoded this way and
  must be ≤ 32 bytes (`VncServerService.U0` throws error 44 if longer).
- Connection command types observed in code: `AAP`, `USB` (bearers), `L` (listen; `vnccmd:v=1;t=L;p=5900`),
  `C` (connect; `vnccmd:v=1;t=C;a=%s;p=%d`). A `D` type appears **only** in the viewer-signature checks
  (`VncServerService.U0` branches on `t == "D"` and `t == "L"`); its producer is not in this app (comes from
  the head-unit/viewer side or another RealVNC component) — **UNKNOWN** exact meaning.
- Viewer signature callback `Pi.j(Di, byte[] bArr, byte[] bArr2)` → `VncServerService.U0`:
  - `bArr2` = viewer signature bytes; converted to lowercase hex (`AbstractC0242hf.a`) and used as the
    identity string.
  - Trust store: default SharedPreferences key **`prev_connected_viewers`** — a `StringSet` of hex signatures.
  - If `vnc_signature_validation` and type `D`: compares `bArr2` with the `sig` field of the current command
    string and calls `Di.g(false)` on mismatch.
  - If type `L` and signature is not in `prev_connected_viewers`: state `REQUESTING_TRUST_VIEWER`, shows
    `TrustViewerDialog` (`Xi`) — "A viewer never connected to before has provided the following signature.
    Do you want to continue with the connection? Signature: %s". Accept → `g1(true)` adds the hex signature
    to `prev_connected_viewers` and calls `Di.g(true)` (acceptRemoteKey); Reject/Cancel → `Di.g(false)`.
  - This is trust-on-first-use by hex fingerprint; there is no pairing PIN/number comparison.

### Reverse authentication (viewer asks the phone for credentials)

- `Pi.g(Di, boolean needUser, boolean needPassword)` → `VncServerService.H0`:
  - State `REQUESTING_AUTH`.
  - If `needUser == false` and a cached password exists, it is supplied automatically without a dialog.
  - Otherwise `VncServerAuthReqDialog` (`activity/b.java`): "The viewer has asked for login details.",
    username and/or password fields (max length 255), "Incorrect credentials for viewer" on rejection.
  - On submit: `VNCMobileServer.q0` → binder `G` → `VncServerService.i1` → `Di.z(str, str2)` → JNI
    `provideAuth`. Cancel → `provideAuth(null, "")`.
  - Entered password is persisted as **`vnc_login_password_key`** in **EncryptedSharedPreferences**
    (`encryptedSharedPreferences`, `MasterKey` alias `vnc_aes256_gcm_key`, AES256-SIV keys/AES256-GCM values,
    via androidx.security); the username is not persisted.
  - Error 41 = "Login Details Rejected", 45 / 51 = "Authentication credentials have been rejected".

### Viewer-supplied credentials (viewer sends username/password to the phone)

- `Pi.a(Di, String, String)` → `VncServerService.c0`: state `AUTHENTICATING`;
  `VncServerAuthDialog` (`Ji`) shows — in plain text — "A viewer has provided the following username and
  password. Do you want to allow it to connect? Username: %s Password: %s".
  Accept → `VNCMobileServer.r0(true)` → binder `t` → `h1(true)` → JNI `acceptAuth(true)`
  (reject/cancel → `false`). This path corresponds to the `Password` / `Username + password` auth types.
- `vnc_accept_prompt`: `VncServerAcceptDialog` (`Gi`) "A viewer at %s is attempting to connect to %s Server.
  Allow the connection?" → binder `d` → `f1` → `Di.f(z)`. Default false → implicit accept in `f0()`.

### Open points for our implementation

- Wire security type for `None`/`Password`/`User+pass`/`Reverse` (app values 0–3) is inside `libvncserver.so`
  — needs a live/capture check (or trial with plain RFB None first, which matches the JVC defaults).
- Whether the Display Audio HU viewer requests encryption/auth even though the server defaults are off; TLS
  shape (standard RFB TLS/VeNCrypt vs RealVNC extension) and the AES-checksum "H/U key" mode are **UNKNOWN**.
- `t=D` command string producer/meaning is **UNKNOWN**.
- Key-pair format in `VNCMobileServer.key` and whether it is required for the HU to connect in default mode is
  **UNKNOWN** (likely only when signature validation with auth/encryption is active, per the pref summary).

---

## 2. Clean-room rules

1. **Do not** decompile-copy, translink, or reuse any dex/Java code, JNI glue, `.so` libraries, licence
   payloads, certificates/keys, icons or strings from the MM-Link APK.
2. Implement only from public standards and from **black-box observable wire behaviour**:
   - RFB: RFC 6143 (3.8 handshake, security types None/VncAuth, ServerInit, SetEncodings,
     FramebufferUpdate, PointerEvent, KeyEvent, CutText, SetDesktopSize, standard encodings Raw/CopyRect/JPEG).
   - TLS via platform `SSLSocket` with an in-app generated self-signed cert (key stored in
     Android Keystore or app-private file).
   - Android Open Accessory protocol (public AOA docs) for USB accessory.
   - UPnP Device Architecture + SSDP (public) for advertiser; service type string is protocol
     metadata observed on the wire (not code).
   - H.264 via Android `MediaCodec`; VA-specific framing only if independently derived from captures.
3. Keep a provenance note (like `app/src/main/assets/aa/PROVENANCE.md`) stating where each protocol
   detail came from (RFC section / capture file / log line).
4. Do not bundle RealVNC SDK or try to reuse its JNI; the fork remains Apache-2.0/own code only.
5. Only test against hardware we own.

---

## 3. Integration architecture in AA-Bridge

AA-Bridge today: the **phone runs the Android Auto receiver** (gearhead), renders AA (or the Cockpit
status / web pane) into a private `VirtualDisplay` (`CarDisplay`), encodes it with `CarVideoEncoder`
(H.264 Baseline, Annex-B), and ships it to the head unit over CarbitLink/QDLink/ADB
(`CarSession` → `AdbTransport`/`QdTransport`/`SocketTransport`). Touch/key from the HU comes back
through `MirrorHost.onTouch/onKey`.

MM-Link support adds **one more way to talk to the head unit**: instead of CarbitLink mirroring,
AA-Bridge acts as an RFB server for a JVC Kenwood Display Audio HU.

```
 AA (gearhead) / Cockpit UI / Web pane
              │
        CarDisplay  (VirtualDisplay 1024×600 or HU-requested size)
              │
   ┌──────────┴───────────┐
   │                      │
CarVideoEncoder     MmlDisplaySource ──► RFB encoder (Raw / JPEG / VA H.264 RFB4)
(H.264 Annex-B)             │
                            ▼
                     MmlRfbServer ──► bearer ──► Display Audio HU (RFB viewer)
                            ▲                       │
                            │                       ▼
                  PointerEvent / KeyEvent ◄── touch / keys
                            │
                 existing input injection path (MirrorHost-equivalent)
```

### 3.1 New package `dev.caraalink.mml` (proposed)

| File | Responsibility |
|---|---|
| `MmlServer.kt` | Orchestrates bearer + RFB server; lifecycle states (idle/listening/handshaking/connected). |
| `MmlBearer.kt` | `interface MmlBearer { fun open(): Stream; fun close(); }` — `AapBearer` (USB accessory), `TcpBearer` (listen 5900), later `UsbTetherBearer`. |
| `MmlUsbFilter.kt` | Accessory string matching (`com.jvckenwood` / `mmlink` / `1.0` / `mmlink` / `serial_number` / URI) and open via `UsbManager.openAccessory()` (extend existing `dev.caraalink.usb.UsbAccessoryConnection`). |
| `RfbConnection.kt` | RFC 6143 state machine: version, security negotiation, ClientInit/ServerInit, SetEncodings, FramebufferUpdateRequest, PointerEvent, KeyEvent, CutText, SetDesktopSize. |
| `RfbSecurity.kt` | TLS socket wrapper + security type negotiation + VncAuth (DES challenge) and/or None, depending on what the HU offers (observed). Trust prompt hook. |
| `RfbEncoders.kt` | `RawEncoder`, `JpegEncoder` (Android `Bitmap.compress`/`YuvImage`), `VaH264Encoder` (reuses `CarVideoEncoder` output; only after capture confirms framing). |
| `MmlDisplaySource.kt` | Frame tap: either reuse `CarVideoEncoder` H.264 stream for VA H.264, or a dedicated `ImageReader` on the same virtual display for Raw/JPEG. Also supplies `ServerInit` desktop size/name. |
| `MmlInput.kt` | Maps RFB PointerEvent/KeyEvent coordinates to the virtual display's touch/key injection (same target the CarbitLink path uses). |
| `MmlAdvertiser.kt` (phase 4) | SSDP advertisement + UPnP description + command-string actions (`vnccmd:v=1;t=L;p=…`, `t=C;a=…;p=…`). |

### 3.2 Existing files to touch (small)

- `app/src/main/res/xml/accessory_filter.xml`: add
  `<usb-accessory manufacturer="com.jvckenwood" model="mmlink" version="1.0" />`
  (description/serial matched in code; verify whether `<usb-accessory>` accepts those attributes on
  the target API — it accepts `manufacturer`, `model`, `description`, `version`, `serial`).
- `AndroidManifest.xml`: optional separate receiver/activity for the MM-Link accessory attach and
  the custom action, so CarbitLink auto-launch logic is untouched; add `POST_NOTIFICATIONS` already
  present; no new dangerous permission needed (`INJECT_EVENTS`/`READ_FRAME_BUFFER` are **not**
  needed because we own the virtual display and inject through our own input path).
- `AppSettings.kt`: `mmLinkEnabled`, `mmLinkBearer` (USB / TCP / auto), `mmLinkPort` (5900), trusted
  viewer table.
- `CarSession.kt`: link-mode dispatch — add `LinkMode.MMLINK` next to Carbit/QD; keep `CarDisplay`
  and `AaSessionProbe` untouched during the session.
- `SettingsActivity`/`root_preferences.xml` + Compose Settings screen: MM-Link page (toggle, bearer,
  port, "Pairing request" trust dialog, recent log).
- `AppState`/`ConnectionState`: a small `MM_LINK` link label so the Cockpit strip shows the active
  link instead of Carbit/QD.

### 3.3 What is NOT needed (simpler than the original app)

- No `MediaProjection`/`READ_FRAME_BUFFER`: AA-Bridge already renders to its own virtual display.
- No `AccessibilityService`/`INJECT_EVENTS`: input is injected into our own virtual display.
- No hidden `IRotationWatcher`: orientation of the virtual display is under our control.
- No separate H.264 encoder if we reuse `CarVideoEncoder` (30 fps, Baseline, 1024×600 matching the
  actual HU; QDLink/HU size comes from `CarScreenInfo`).

---

## 4. Phased delivery plan

Each phase ends with a **go/no-go gate**; later phases are cancelled if the previous gate fails.
Estimates assume part-time work and a real HU available for Phase 1+.

### Phase 0 — Capture kit & clean-room guard (0.5 day, no HU needed)

- Add `docs/mm-link-capture.md` (already drafted in chat: logcat, PCAPdroid/Wireshark, btsnoop, usbmon).
- Add clean-room provenance stub `app/src/main/assets/mml/PROVENANCE.md`.
- Define the exact capture checklist to request from the owner of the HU.
- Test the capture instructions once on the phone (logcat tags + PCAPdroid on a dummy TCP session).
- **Gate:** captures reproducible by the user without root for WiFi/logcat; usbmon path documented for root.

### Phase 1 — Spike A: USB accessory + RFB handshake (2–4 days, needs HU)

Goal: prove the Display Audio HU can see and start talking to AA-Bridge as an MM-Link server.

1. Add MM-Link accessory filter + `MmlUsbFilter` matching logic; unit-test the string matching
   against all six checks (`manufacturer/model/description/version/serial/URI`).
2. Claim the accessory with `UsbManager.openAccessory()` and **hex-dump the first 64 bytes** of the
   bulk stream to the diagnostics log (no parsing yet). Compare with the usbmon/logcat capture of the
   official app.
3. Implement `RfbConnection` up to reading the client version string and offering security types.
   First try the standard pair (None / VncAuth over TLS) **only if** the captured official session
   shows it; otherwise add the exact security type number the HU sends.
4. If TLS is offered: generate an on-phone self-signed cert (subject `CN=AA-Bridge`), log the
   HU's TLS ClientHello/cert, show a trust dialog on first connection (TOFU) and persist the
   viewer fingerprint.
5. **Gate:** `RFB 003.008` (or `004.001`) version exchange + chosen security type complete, and the
   HU sends `ClientInit` (or the equivalent observed next step). If the HU refuses unknown auth,
   stop and review captures before writing more.

### Phase 2 — MVP: standard RFB video + touch (3–6 days, needs HU)

Goal: Android Auto (and the Cockpit status screen) visible on the HU and controllable by touch.

1. `MmlDisplaySource`: tap the existing `CarDisplay` virtual display into an `ImageReader`
   (1024×600, 30 fps) — or render the same `CarPresentation` to a second surface only if the
   ImageReader tap costs too much. Provide `ServerInit` with the HU's expected width/height/name.
2. `RfbEncoders`: Raw (always) + standard JPEG (when HU advertises it) first. Keep VA H.264 for
   Phase 3. Update only dirty regions or the full frame (MVP: full frame at 30 fps, measure CPU).
3. `MmlInput`: RFB PointerEvent → `MotionEvent` (scale to virtual display, correctness of buttons
   0/1/2 and wheel), KeyEvent → AA key path / web pane as `MirrorHost` does; verify tap/scroll/
   keyboard in YouTube pane and in AA.
4. `CarSession` link-mode: "MM-Link (USB)" starts `CarDisplay` in AA mode with `MmlServer` attached;
   stopping it tears down the accessory cleanly; no interference with CarbitLink/QDLink.
5. Trust/security UX: first-connect dialog on phone ("Display Audio wants to view / control this
   phone" with Allow/Deny and the TLS fingerprint), stored in prefs.
6. **Gate:** 10-minute session with AA maps/YouTube visible, touch and back/home working, no crash
   on unplug/replug. Record fps, CPU, latency.

### Phase 3 — Performance & compatibility (2–4 days, needs HU)

1. VA H.264 (RFB4): feed `CarVideoEncoder` Annex-B frames through the RFB4 framing derived from the
   capture; handle key-frame requests (`Restart the H.264 encoder to generate an I-Frame`), config
   NAL, `SetEncodings` toggling, and `binaryAccelerationRequest` if the HU uses it.
2. `SetDesktopSize` / orientation: follow `Considering sending DS in response to orientation change`
   only after observing the HU's actual behaviour; keep phone orientation locked to landscape for
   AA if needed.
3. Quality/battery: bitrate caps, drop-to-JPEG fallback on encoder failure, adaptive frame skip on
   static screens, diagnostics counters (fps, bytes, RTT, keyframes).
4. **Gate:** CPU/battery not worse than CarbitLink mirroring for the same AA session; no visual
   artifacts over 20 minutes.

### Phase 4 — WiFi/TCP bearer + UPnP advertiser (3–5 days, only if the HU supports wireless MM-Link)

1. `TcpBearer` listening on `vnc_port` (default 5900), **manual connect by IP** first (settings field
   + "advertise" toggle) — lets us validate the protocol without UPnP.
2. `MmlAdvertiser`: SSDP `ssdp:discover`/NOTIFY, UPnP device/service description
   (`urn:upnp-vncautomotive-com:service:MobileSolution:1`, `MobileSolution1-1`, `/service.xml`),
   command-string action handling for `vnccmd:v=1;t=L;p=5900` and `t=C;a=%s;p=%d`, multicast lock.
   Exact XML and SOAP action names come from the PCAPdroid capture.
3. Optional USB tethering bearer (`TETHER_STATE_CHANGED`, enable tethering, bind advertiser to the
   tethered interface) only if the HU only does MM-Link over USB tethering.
4. **Gate:** HU discovers the phone over WiFi and starts a session without typing IPs.

### Phase 5 — Bluetooth bootstrap & polish (2–3 days, optional)

1. `initializeBTNetworking` equivalent (socket/SPP bootstrap) only if the HU needs a BT handshake
   to start WiFi discovery; UUID and payload come from the btsnoop capture.
2. Boot autostart (optional, mirroring `StartOnBootReceiver`), notification with link state,
   diagnostics screen.
3. Docs, release notes, final tests.

### Phase 6 — Tests, regression, release (1–2 days)

- Pure-JVM unit tests (no Android) for: RFB packet parser/serializer (version, security, ServerInit,
  SetEncodings, FramebufferUpdate, Pointer/Key), `vnccmd` parser, accessory string matcher.
- Loopback integration test: a tiny JVM RFB client against `MmlRfbServer` over a local socket.
- Manual HU matrix (cold plug, replug, HU reboot, phone reboot, screen lock, rotation, 3rd-party
  AA app, phone call during session, YouTube web pane touch, OCR/coordinate check).
- Regression: AA-only and CarbitLink/QDLink modes unchanged; `CarDisplay` refresh-rate/rotation
  behaviour intact (existing tests + one live session).
- Release only when the user asks (`rilis`), per standing rule.

---

## 5. Risk register

| Risk | Impact | Mitigation / decision point |
|---|---|---|
| No real Display Audio HU available | Blocks Phases 1–4 | Phase 0 capture kit; stop before writing protocol code. This is the #1 dependency. |
| HU requires RealVNC proprietary reverse-auth or security type we cannot derive | Handshake fails | Capture and implement exact wire behaviour clean-room; if it is cryptographic and not documented, reassess with the user (possibly unsupported HU firmware). |
| VA H.264 framing not derivable from a TLS-encrypted capture | No H.264 | Fallback path: standard JPEG/Raw over RFB (the official app itself ships JPEG fallback). If HU requires VA H.264, we can still probe `SetEncodings` values from logcat. |
| Clean-room/legal exposure | Cannot ship | Strict separation from APK internals, never bundle `.so`; provenance doc; only public standards + observed messages. |
| USB accessory filter collision with CarbitLink/QDLink | Auto-launch wrong mode | Separate intent filter + receiver; route by accessory manufacturer/model; test with both HU types. |
| Phone on Android 16 restricts background USB/foreground service | Session dies | Use `FOREGROUND_SERVICE_CONNECTED_DEVICE`; keep screen on policy like existing sessions; test on TECNO CM7. |
| CPU/battery cost of software JPEG/Raw at 30 fps | Bad UX | Reuse `CarVideoEncoder` for H.264; dirty-rect updates; static-frame skip; measure in Phase 3 gate. |
| Touch coordinate/rotation mismatch | Unusable input | `MmlInput` scaling tests on device; `SetDesktopSize` handling; log raw coordinates. |
| Audio expectations | AA sound only on phone | Open question for user/HU; document; no code until observed. |

## 6. Decisions/questions for the user

1. **HU model & access**: which JVC Kenwood Display Audio unit (firmware/app version) and can it be
   borrowed/powered for a capture + test session? Without it the project stops at Phase 0.
2. **Scope preference**: USB accessory only (likely enough for a wired Display Audio unit) or also
   WiFi/UPnP and Bluetooth bootstrap?
3. **Priority**: MM-Link is a separate mode alongside CarbitLink/QDLink (recommended, does not touch
   the working AA stream path). Confirm that adding a new link mode + accessory filter is fine.
4. **Capture budget**: are you able to run the Phase 0 captures (logcat, PCAPdroid over WiFi if the
   HU supports it, btsnoop, usbmon if the phone can be rooted / a PC with usbmon)? We need at least
   `mm-link-logcat.txt` and one capture from the official app to start Phase 1.
5. **Green light**: approve Phase 0 scaffolding (docs only) now, or wait until captures arrive.

## 7. Definition of done for "MM-Link support"

- With a Display Audio HU connected over the chosen bearer, AA-Bridge replaces MM-Link: the HU
  displays Android Auto (and AA-Bridge UI) and touch/keys control it, with no RealVNC components and
  no `MediaProjection` / `AccessibilityService` tricks.
- Existing AA path (CarbitLink/QDLink) untouched and regression-tested.
- Settings, diagnostics and logs exist for the new mode; docs updated.
