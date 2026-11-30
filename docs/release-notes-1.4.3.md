# AA Bridge 1.4.3

A smoothness release. Two settings in the video path were fighting each other, and one of them made
the stream worse exactly when the phone was already struggling.

## The stream cap is now a ladder, not a switch

**Settings → Video → Stream cap** replaces the old "Lighter stream" on/off switch:

| Tier | Sends at most | When it fits |
|---|---|---|
| Off | what the car asks for (1920x720 @ 4 Mbps here) | a head unit that keeps up |
| Light | 1600x900, 30 fps, 3 Mbps | slightly behind, want the sharpest picture that still moves |
| Medium | 1280x720, 30 fps, 2.5 Mbps | what "Lighter stream" used to do |
| Strong | 960x540, encoder budgeted at 24 fps, 1.5 Mbps | a decoder that cannot keep up with 720p |

Each step down sends fewer pixels, but also *more bits per pixel* than the step above it. Smaller
never means blockier here — a lower resolution carrying a healthier bitrate looks better than a
larger one starved of bits.

An install that had "Lighter stream" on comes up on **Medium**, the same cap as before.

## Why it stuttered anyway

Three things in the frame path, all of which got worse under load:

- **A keyframe request per dropped frame.** The car pulls frames far faster than 30/s; every frame
  that had to be skipped asked the encoder for a new keyframe. An encoder answers each of those with
  a full intra frame, so while struggling, most of the bitrate went into keyframes and the picture
  came in lurches. Requests are now at most one per 400 ms.
- **The stall check ran ~50 times a second.** One timer was posted for every unanswered car request,
  on the main thread — the same thread that composites the picture. Now at most one check exists at
  a time, and it re-arms itself only while requests are still waiting.
- **Held requests could pile up without limit.** One slow frame then answered a burst of stale
  requests at once, which reads as the picture jumping. At most two are held now; further requests
  wait for the next real frame.

## The Strong tier also tells the encoder to budget for 24 fps

Every real CarbitLink capture is **pull mode** (`wantFps=0`): the car pulls whenever it wants rather
than asking for a rate. The encoder was therefore always configured for a hard 30 fps, so no cap's
frame rate ever reached it. It now follows the tier — which changes the encoder's rate-control
target and therefore how many bits it budgets per frame, not how many frames AA produces. AA's own
frame rate is the **Target frame rate** setting, and that remains the thing that decides how many
frames there are to send.

## Diagnosing it yourself

The session log now carries one line per video configuration:

```
video: car asked 1920x720 @ pull, sending 1280x480 24fps 1500000bps (AA configured at 60fps)
```

That line alone separates the two causes: if `sending` is already small and `dropped` still climbs,
the head unit is the limit; if `encoded` is far below `sent`, the phone is.

**If your AA frame rate is set to 60 fps, set it to 30.** The stream cap tops out at 30, so a 60 fps
session doubles the decode/encode cost and then throws the extra frames away. That is the one
setting worth checking before changing the tier.

## Notes

- Nothing else changed.
- **Audio is still on the phone by default.** Pair over Bluetooth and set
  **Mic / speaker → Bluetooth if connected** to hear it through the car.
- Hotspot and shared-network support is still experimental.
- Same signing key as 1.4.0–1.4.2, so this installs over them without uninstalling.
