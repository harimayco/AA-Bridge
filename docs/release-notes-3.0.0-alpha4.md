# AA Bridge 3.0.0-alpha4 — keyboard close/width, home icon fix, AA anti-wedge pacing

Test build on top of alpha3. No Display Audio head unit tested yet.

## Car keyboard (`CarKeyboard`, `AaCarPresentation`)

- Header row on the keyboard itself: **Hide keyboard** (explicit close — previously the
  only way out was Enter submitting the field) and a **Full width / In panel** switch that
  moves the keyboard between spanning the whole car screen and staying inside the web
  pane. The choice persists to the same `web_keyboard_full` preference Advanced settings
  reads. EN + ID strings.

## Web bar home icon (`BarIcon`)

- The HOME path was never closed back to the roof apex, so the left roof slope was
  missing and the button looked broken. `path.close()` finishes the house outline.

## Android Auto reconnect hardening (`AaSessionProbe`, `CarSession`)

From the 31 Dec logs: gearhead's server accepts TCP then goes deaf after bursts of
mid-handshake aborts and rapid reconnects ("no VERSION_RESPONSE … server stuck").

- **One queued reconnect**: the stuck poll's success now enters the same
  generation-guarded reconnect path, and a new probe's first connect is paced to at
  least 3 s after the previous probe's socket closed.
- **Handshake grace**: a stop landing <2 s after start (before TLS) no longer closes
  the socket at ~50 ms; it waits out the grace and then takes the graceful
  `SHUTDOWN_REQUEST` path if the version answer arrived. Final session teardown
  (`release()`) still forces an immediate close. `onAnswered` is also suppressed
  once a stop was requested.
- **Split-settle debounce**: a settle replaces the pending one; only the last shape
  standing for 900 ms reaches the reconnect decision.
- **Stuck backoff**: NOT_RESPONDING polling doubles 5 s -> 10 -> 20 -> 40 -> 60 s
  (cap), reset whenever the server answers the version request.

Unit tests added for the pacing gap and the backoff ladder.
