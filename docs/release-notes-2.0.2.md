# AA Bridge 2.0.2

A patch release carrying the December fixes from upstream (alimorgaan 1.3.1/1.3.2), adapted to
this fork.

## Android Auto messages are reassembled per channel

The phone interleaves frames from other channels inside a multi-frame message — seen live, a
playback-status frame landing between a video frame's FIRST and LAST. The receiver assembled one
message at a time in arrival order, so an interleaved frame corrupted both messages. Frames are
now buffered per channel (decryption still happens in arrival order), with the same drop logging
for orphan frames. A unit test reproduces the exact interleave.

## Driving status: unrestricted

We advertised the driving-status sensor (13) but never answered its requests, so Android Auto
assumed the car was moving. It now receives `DrivingStatusData{status = UNRESTRICTED}`, as
openauto sends.

## A stuck head-unit server is reported in seconds

Gearhead's server can accept TCP and then never answer until it is stopped and started again.
That used to surface only after the 60-second startup watchdog.

- The version read times out after 5 seconds; a silent server ends the retry loop after one
  attempt and the restart steps are shown immediately.
- The AA surface is only shown once the server actually answers the version request.
- The phone's Home screen gains a NOT_RESPONDING state (plate code `STUCK`, server lamp alert)
  with the Stop → Start steps; the car screen keeps its not-responding page without flickering
  rebuilds on every retry.

## Not taken from upstream

- Updater "newer only": already present here in a fuller form.
- README/sponsor/screenshot changes: docs only, this fork's README stays as it is.
- Arabic wording changes: this app has no Arabic resources; new strings are English + Indonesian.

Everything else is 2.0.1 unchanged.
