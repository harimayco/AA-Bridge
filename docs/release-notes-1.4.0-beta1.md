# AA Bridge 1.4.0-beta1

**Beta.** A performance release to be tried on a real car before it becomes 1.4.0. The picture now
does less repeated work on its way from Android Auto to the car screen, and the phone backs the
stream off by itself when it starts to throttle.

No new features. If 1.4.0 looks fine on your car, this should look the same or steadier.

> **This is a pre-release.** It is not offered to people on the stable build, and installing it does
> not change anything for them. If you try it, please check the debug overlay and report whether
> `Mirror` fps and `dropped` improved — that is the whole question this beta exists to answer.

## What changed underneath

- **Constant bitrate.** The encoder used a variable bitrate, which spends the same average budget in
  bursts — exactly the spikes a cheap head-unit decoder cannot absorb. It now asks for CBR when the
  phone's encoder supports it (the log says `bitrateMode=cbr`), and falls back to the default
  silently when it does not. This also makes "Lighter stream" mean what it says: the cap is a
  ceiling, not an average.
- **Keyframes every 2 s instead of 3 s.** After a dropped frame the picture needs a keyframe to
  recover. Three seconds of artefacts felt long; two recovers faster without costing much bitrate,
  especially now that the frame is smaller.
- **The decoder no longer waits.** Feeding a frame blocked up to 10 ms waiting for a free input
  buffer — 30% of a 30 fps frame budget spent asleep. It is taken without waiting now: if no buffer
  is free the decoder is behind, so that frame counts as dropped and the picture resyncs on the next
  keyframe instead of everything slowing down.
- **Thermal back-off.** Summer, a windscreen mount and a phone doing two codecs is a lot. When
  Android reports the phone getting hot, the stream is capped by itself:

  | Phone thermal status | Sends at most |
  |---|---|
  | moderate | 1280x720, 30 fps, 2.5 Mbps |
  | severe | 1280x720, 24 fps, 1.5 Mbps |
  | critical or worse | 960x540, 20 fps, 1.0 Mbps |

  This applies whether or not "Lighter stream" is on — the preset is a preference, heat is a fact.
  The log names the reason: `thermal status 3 -- capping the stream`.

## "Lighter stream" now has two sources

The cap is the tighter of **Settings → Advanced → Android Auto → Lighter stream** and the thermal
status above. So on a hot phone, turning the preset on may change nothing — the thermal cap is
already lower. It still applies on the car's next video request, without a reconnect.

## Notes

- **Audio is still on the phone by default.** Pair over Bluetooth and set
  **Mic / speaker → Bluetooth if connected** to hear it through the car.
- Hotspot and shared-network support is still experimental.
- Nothing here changes what Android Auto is allowed to show; it is the same picture, made cheaper.
