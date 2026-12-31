# MM-Link capture kit (for when the family car is available)

Goal: record one official **MM-Link 1.3.0 ↔ Display Audio HU** session so the unknown pieces in
`docs/mm-link-plan.md` (1.8) become facts.

## Before you start

- Phone with MM-Link 1.3.0 installed and the HU's USB cable.
- Laptop with `adb`, Wireshark; PCAPdroid on the phone (for the Wi-Fi attempt).
- Note the start/end clock time of each capture (HH:MM:SS) so logs line up.

## 1. Logcat (always, easiest)

Use adb over Wi-Fi so the USB port stays free for the HU:

```
adb connect <phone-ip>:5555
adb logcat -c
adb logcat -v threadtime > mm-link-logcat.txt
```

Then start MM-Link and connect to the HU as usual. Stop with Ctrl+C. Useful lines:
`VncServerService`, `VncServerCore`, `Got SetEncodings`, `Encoding changed to`,
`TrustViewer`, `Auth`, `AAPBearer`, `vnccmd`, `network advertiser`.

## 2. USB accessory path (what v3.0.0-alpha1 implements first)

For the official app, the HU claims the phone as USB accessory (`com.jvckenwood`/`mmlink`).
To see the raw bearer bytes on the wire you need either:

- a rooted phone: `cat /sys/kernel/debug/usb/usbmon/0u` (or `usbmon` via adb shell) during the
  session, or
- a USB analyzer between phone and HU.

Smallest useful capture: first 2 KB in each direction after `openAccessory()`.

## 3. Wi-Fi / UPnP path (if the HU supports wireless MM-Link)

1. Connect MM-Link to the HU over Wi-Fi.
2. Start PCAPdroid on the phone before connecting, stop after the session.
3. Open the pcap in Wireshark and save/filter:
   - `udp.port == 1900` → SSDP advert (service type `urn:upnp-vncautomotive-com:service:MobileSolution:1`).
   - `http` → `service.xml` body and SOAP actions (the `vnccmd:` command string exchange).
   - `tls.handshake` → TLS ClientHello/ServerHello (cipher suites, certificate, ALPN).

## 4. Bluetooth bootstrap (only if the HU needs it)

Developer options → Enable Bluetooth HCI snoop log, reconnect, pull `/sdcard/btsnoop_hci.log`,
open in Wireshark and filter RFCOMM/SPP. Save the UUIDs and first payload.

## What to send back

- `mm-link-logcat.txt`
- one pcapng (Wi-Fi) and/or raw USB first bytes (USB)
- HU model + firmware/app version + which bearer (USB / Wi-Fi / tethering) you used
- `btsnoop_hci.log` if available

With those, fill in: wire security type numbers, TLS shape, `t=D` command meaning, signature/trust
requirements, VA H.264 (RFB4) framing and whether the HU accepts plain RFB None + JPEG.
