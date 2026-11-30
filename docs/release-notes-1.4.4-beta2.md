# AA Bridge 1.4.4-beta2

A measured release. This one exists because a session log from a TECNO CM7 on a 1024x600 head unit
showed what was actually happening, and it was not the car.

## What the log showed

Three numbers, all from one drive:

```
AA config: resolution=1280x720 ... carScreen=1024x600
Davey! duration=6941ms
Skipped 145 frames!  The application may be doing too much work on its main thread.
```

- **AA was configured at 1280x720 for a 1024x600 panel.** Every frame was decoded at 1280x720,
  re-encoded, and then scaled to a size that was thrown away.
- **The main thread was blocked for up to 7 seconds at a time** — 15,884 frames skipped over the
  session, median blocked frame ~1 second. A blocked main thread is why taps did nothing: touch
  events are delivered on it.
- `QueueBufferDuration=1044923` — over a **second** waiting to hand one buffer to the GPU. The
  bottleneck was the phone's graphics pipeline, not Wi-Fi and not the head unit.

## What changed

### Resolution now follows the car's own panel

New **Settings → Video → Resolution → "Match the car's own panel size"**, applied to existing
installs once (only where the setting was still on its old default).

It picks the largest size Android Auto actually offers that still fits inside the panel — for
1024x600 that is **800x480**, not 1280x720. AA's list is fixed (800x480, 1280x720, 1920x1080, …),
so an exact match is often impossible; fitting inside is the part that matters, because a session
larger than the panel is scaled down twice for nothing.

**This is the change to test first.** It removes roughly two thirds of the pixels the phone decodes
and re-encodes.

### Everything from beta1 stays

One held frame request instead of a queue, keyframe requests rate-limited to one per 400 ms, and
`SurfaceView` so the decoded picture no longer takes an extra pass through the compositor.

### What is still not done, and why

**H.264 pass-through** — forwarding Android Auto's own bitstream to the head unit without decoding
and re-encoding — is the change that would remove this cost entirely instead of reducing it. It
needs one thing that cannot be assumed: proof that the head unit's decoder accepts Android Auto's
stream parameters (profile, level, and a resolution the car never asked for). There is no capture of
that working, so it stays `UNKNOWN` rather than guessed at. If you want it next, it needs a log from
one attempt.

## Notes

- Pre-release: tagged and downloadable, never marked "latest".
- Same signing key as 1.4.0–1.4.4-beta1, so it installs over them.
- If the picture looks too soft after this, set Resolution back to "Match head unit (auto)" — that
  keeps the old behaviour and only costs frames, not correctness.
