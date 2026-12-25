# AA Bridge 2.0.1

A patch release on 2.0.0: lighter mirroring, and a phone call no longer ends your session.

## Performance pass 1

The phone-to-head-unit path was measured healthy, but one waste stood out in the logs: the virtual
display ran at the phone's default 60 Hz while Android Auto sends 30 fps, so the compositor and
the encoder ingested twice as many frames as ever changed — mirror encodes hit a sustained
59–60 fps against AA's 30.

- The virtual display is now created at the encoder's frame rate (30 Hz, Android 14+ via
  `setRequestedRefreshRate`; older Android keeps the default). Watch for
  `virtual display 1024x592 refresh=30Hz` in the log.
- The in-app logcat capture now filters INFO lines to the tags diagnostics actually read;
  WARNING and above always pass.

## A phone call no longer ends the session

Reported: talk briefly on an incoming call, hang up, and the connection was gone — back to the
Closed screen.

- When the phone switches to its own UI for a call, gearhead asks for NATIVE video focus. That
  used to stop the whole session (it was read as the Exit button). Focus is now acknowledged and
  the session kept.
- `SHUTDOWN_REQUEST` now honours its reason: only `USER_SELECTION` (the Exit button) is final.
  Any other reason is acked and the established-session loop reconnects, exactly like a dropped
  link. The Exit button still exits.

Everything else is 2.0.0 unchanged, including the known Netflix CDM session limit noted there.
