# AA Bridge 3.0.0-alpha1 — MM-Link (first cut)

Experimental, **nothing about MM-Link has been tested against a real Display Audio head unit yet**
(no unit was available). Everything that does not need the car was built clean-room from the
reverse engineering notes in `docs/mm-link-plan.md` (section 1.8).

## What works without a head unit

- **Clean-room RFB server** (`dev.caraalink.mml.RfbServer`, pure Kotlin, unit-tested):
  RFB 3.8, security type **None** (the stock JVC MM-Link default), ServerInit 32bpp,
  SetEncodings / FramebufferUpdateRequest / PointerEvent / KeyEvent, Raw and **Tight-JPEG**.
- **MM-Link session** over the existing AA path: `CarSession.startMml()` renders the same
  AA / Cockpit / web pane into an `ImageReader` (1024x600, 30 fps); the RFB server
  sends frames to the viewer and maps pointer + Home/Escape/Back keys back into the display.
- **TCP listener bearer** (`vnccmd:v=1;t=L;p=5900` in MM-Link terms): Settings → *MM-Link (alpha)*
  → *Start MM-Link listener (TCP)*. Port 5900 by default (Advanced → *MM-Link port*).
  Testable with any standard VNC viewer on the same Wi-Fi, or `127.0.0.1:5900` on the phone.
- **USB accessory bearer**: `accessory_filter.xml` now also declares the exact MM-Link strings
  (`manufacturer=com.jvckenwood`, `model=mmlink`, `version=1.0`). When that accessory attaches,
  `UsbLinkForegroundService` opens it and serves RFB directly on the accessory streams.
  The AAP bearer framing is **not** reverse-engineered yet, so whether the HU accepts raw RFB on
  the bulk pipe is the first thing the car test will show.
- **Command string helper** (`MmlCommand`: parse/format `vnccmd:v=1;t=…`), unit-tested.
- Settings strings in English + Indonesian; version 3.0.0-alpha1 (code 48).

## How to try it without a car

1. Install the APK, start Android Auto's head-unit server as usual (MM-Link still needs AA running).
2. Settings → *MM-Link (alpha)* → *Start MM-Link listener (TCP)*.
3. On a PC or another phone on the same Wi-Fi, open any VNC viewer (Raw or Tight/JPEG) and
   connect to `<phone-ip>:5900` (the phone's IP is in Android's Wi-Fi details). On the phone itself
   a VNC viewer can use `127.0.0.1:5900`.
4. The viewer should show the same AA/Cockpit screen as the car, and mouse clicks should act as
   touches. Logs are in the app's diagnostics (`mml` tag).

## Not in this alpha (needs the real HU / a capture)

- Password / Username+password / Reverse auth, viewer signature/trust (`TrustViewerDialog`),
  TLS (`vnc_encryption`), 1024-bit server key pair (`VNCMobileServer.key`).
- VA H.264 (RFB4) encoding — JPEG/Raw only for now.
- UPnP/SSDP advertiser + command-string actions, USB tethering and Bluetooth bootstrap.
- Real Android Auto performance at 30 fps through software JPEG (measure on device).
- Actual wire security-type numbers / TLS shape / SecureDisplay `t=D` command string.

## Regression risk

The AA/CarbitLink/QDLink paths are unchanged except `CarSession` gained the MML branch
(`startMml`, ImageReader instead of encoder) and `UsbLinkForegroundService` gained the MM-Link
actions and the `com.jvckenwood/mmlink` accessory branch.
