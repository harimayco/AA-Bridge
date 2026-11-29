# AA Bridge 1.4.0

Wireless gets a second way in: the car can now reach the phone over a hotspot or a shared Wi-Fi
network, not only over Wi-Fi Direct. Also in this release: four long-standing bugs, a way to calm
the picture down on slow head units, and a properly signed, R8-optimised release build.

> **Upgrading from 1.3.0?** This build is signed with a new release key, so Android will refuse to
> install it over an older version. Uninstall AA Bridge once, then install this — your saved
> settings and remembered car will need to be set up again.

## New: connect over a hotspot or a shared Wi-Fi network

Until now the wireless path only spoke Wi-Fi Direct. Some head units will not form that group at
all, or only join a normal Wi-Fi network. AA Bridge now offers two more ways to connect, and finds
the car by itself:

- **Use this phone's hotspot** — the car joins the phone's hotspot and AA Bridge looks for it there.
- **Phone and car on the same Wi-Fi** — both on one router, or the phone joined the car's own
  hotspot. Nothing else to tap.

Discovery tries mDNS first (CarbitLink advertises `_EasyConn._tcp`), then probes the local network,
then sends CarbitLink's "connect back to me" hello. The waiting screen shows the phone's address on
that network, for head units that want an address typed in by hand.

The ports are only listened on while a waiting session you started yourself is running, only from
private (LAN) addresses, and never auto-started. Wi-Fi Direct remains the default.

## New: "Lighter stream" for slow car screens

Some head units ask for 1920x720 at 4 Mbps and then cannot decode it, which shows up as stutter.
**Settings → Advanced → Android Auto → Lighter stream** caps what the car receives at 1280x480,
30 fps and 2.5 Mbps regardless of what it asks for. Softer picture, steadier playback. Off by
default; it takes effect on the next video request, no reconnect needed.

## Fixed

- **Update check could offer a downgrade.** A build ahead of the latest release (a tester's
  pre-release) was told an older version was available, which then failed to install. Versions are
  now compared part by part, so `1.10` correctly beats `1.9`.
- **Ending a connection could stop someone else's Android Auto session.** Car Preview in Developer
  tools runs its own session; the car connection shutting down used to kill it too.
- **A dropped video frame corrupted the picture.** When the decoder had no free buffer, the
  following frames were still fed in, so they referenced data the decoder never had — visible as
  garbled blocks for seconds. It now holds the last good frame until the next keyframe.
- **Diagnostics showed numbers nothing measured.** Bytes written and reconnect attempts were always
  `0`; both are now recorded for real.
- **A setting that did nothing.** "Auto-reconnect" was not wired to anything; it now controls the
  reconnect after a USB drop. Three settings that cannot work (USB role override, AA sample rate,
  AA stereo) are disabled and say so, instead of appearing adjustable.
- **The hotspot search swept the wrong network.** It scanned the Wi-Fi the phone had joined even
  when a hotspot was up, wasting seconds on someone else's router.
- **The hello went to the wrong port.** A real head unit advertises its port over mDNS (10931, not
  the documented 10930), so the "connect back" request went nowhere and looked like a car refusing.

## Build and release

- Release builds are now minified and resource-shrunk with R8. The mapping file is uploaded with
  each release so a reported crash can be read back into source lines.
- Two workflows: **Debug build** on every push to `develop` and every pull request (unit tests,
  debug APK, plus an unsigned release build so an R8 break is caught before `main`), and **Release**
  on `main`.
- A release refuses to overwrite an existing version — bump `versionCode`/`versionName` to publish,
  or re-run the workflow manually with `force_republish` if you really mean to replace it.
- Release APKs are signed from the `AABRIDGE_KEYSTORE_*` secrets and published as `AA-Bridge.apk`,
  which is what the download link in the README points at.

## Notes

- **Audio still plays on the phone by default.** Android Auto is told this head unit has no media
  sink, so music stays on the phone. Pair the phone with the car over Bluetooth and set
  **Settings → Advanced → Android Auto → Mic / speaker → Bluetooth if connected** to hear it
  through the car. Audio over the mirror link is not implemented: CarbitLink's audio framing has
  never been captured.
- Hotspot and shared-network support is **experimental**. Whether a given head unit dials the
  phone after joining a network is not confirmed for every model. If it sits on "Waiting for your
  car", leave the car's phone-link page open and send logs from **Developer tools**.

## Upgrading

Uninstall the previous version once (see the note at the top — the signing key changed), then
install `AA-Bridge.apk`. If Android still refuses, check **Settings → Apps → AA Bridge** for a
leftover install and remove it.
