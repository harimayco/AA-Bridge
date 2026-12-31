# AA Bridge 3.0.0-alpha5 — faster split resize, keyboard reopen fix, Settings cleanup

Test build on top of alpha4.

## Split resize: four optimizations

Android Auto locks the encoded resolution at service discovery (research: mrmees
open-android-auto docs; DHU docs), so a shape change still normally means a full
reconnect. This build attacks the wait from every side:

1. **Adaptive early reconnect** — the blind 2.6 s wait before the new probe is now
   0.8 s, and the reconnect probe uses a 1.2 s version timeout with 4 silent retries
   (400 ms apart) instead of one 5 s timeout. Arriving during gearhead's teardown
   is retried in-probe instead of declaring the server stuck.
2. **Fewer reconnects** — same-resolution aspect drift threshold for triggering a
   reconnect raised 8% -> 20%; smaller drifts are rescaled live by the presentation.
3. **No black gap** — the AA video decoder survives a reconnect at the same size
   (recreated only when the negotiated size changes), so the last frame stays on
   screen until the new stream's keyframe lands.
4. **UpdateUiConfigRequest (default, no setting)** — discovery now advertises
   AdditionalVideoConfig (field 11: insets mirroring the legacy margins,
   margin_configs, resize_actions). On a settle that stays in the negotiated
   resolution with changed margins, the app sends 0x8009 on the video channel
   instead of reconnecting; the phone's 0x800A ack completes the resize in place.
   No ack within 1.5 s (or send failure) falls back to the normal reconnect.
   Watch logs for `UPDATE_UI_CONFIG acknowledged` vs `unacknowledged -- reconnecting`.

## Car keyboard reopen fix (`WebPane`)

After Hide keyboard the field keeps focus, so re-tapping it fired no `focusin` and
the keyboard never returned. The focus watcher now also re-reports the focused
editable on click, reopening the keyboard with cursor position intact.

## Settings cleanup

- Removed "Open the web panel on the car" row (the in-car dock opens it).
- Removed the whole MM-Link section from Settings: the dashboard mode picker is
  the one control — switching to Carbit/QDLink stops the MM-Link listener.
- Unused strings/imports removed (EN + ID).

Unit tests: AdditionalVideoConfig insets/actions + field-11 gating, pacing values
updated for the 1.5 s gap.
