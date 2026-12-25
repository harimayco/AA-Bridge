# AA Bridge 2.0.2-beta1

Test build. Carries three fixes from upstream (alimorgaan, 1.3.1/1.3.2), adapted to this fork.

## Android Auto messages are reassembled per channel

The phone interleaves frames from other channels inside a multi-frame message (seen live: a
playback-status frame landing between a video frame's FIRST and LAST). The receiver assembled one
message at a time in arrival order, so an interleaved frame corrupted both messages. Frames are
now buffered per channel and decrypted in arrival order, with the same drop logging for orphan
middle/last frames. Comes with a unit test that reproduces the interleave.

## Driving status: unrestricted

The phone asks for the driving-status sensor (13) — we advertised it but never answered, so
Android Auto assumed the car was moving. It now receives
`DrivingStatusData{status = UNRESTRICTED}`, as openauto sends.

## A stuck head-unit server is reported in seconds, not a minute

Gearhead's server can accept TCP and then never answer the version request until it is stopped
and started again. Previously that surfaced only after the 60 s startup watchdog.

- The version read now times out after 5 s; a silent server ends the retry loop after one
  attempt and the restart steps are shown immediately (phone Home gets a **NOT_RESPONDING**
  state with the Stop → Start steps, the car screen keeps its not-responding page without
  flickering on every retry).
- The AA surface is only shown once the server actually answers the version request
  (`onAnswered`), instead of sitting on "Starting" through silent retries.
- `MenuHint` now takes any number of menu items (used for the two-step Stop → Start hint).

## Not taken from upstream

- The updater's newer-only comparison: already present here, in a fuller form.
- README/sponsor/screenshot changes: docs only, left as they are in this fork.
- Arabic wording changes: this app has no Arabic resources any more; the new strings are
  English + Indonesian.

Version 2.0.2-beta1 (code 46). Nothing is released until it is asked for.
