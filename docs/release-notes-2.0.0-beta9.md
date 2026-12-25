# AA Bridge 2.0.0-beta9

The 2.0 line: the split panel becomes a place to watch things, the phone UI is rebuilt, and the
reconnect-after-resize path no longer loses its settles. Everything from 1.6.0 is included.

## The web panel

| | |
|---|---|
| **YouTube** | `m.youtube.com` |
| **Netflix** | `netflix.com`, asked for its desktop page |
| **TV Live ID** | channel list served from the app's own assets, so it works with no network |
| **Vidio** | `vidio.com` |

Two rows of two tiles in the floating dock, opened from the dock only — YouTube and TV no longer
appear in Android Auto's app list, where they could not be hidden and where AA's refreshes kept
reopening the pane by themselves. The bar above the page carries back, forward, reload, the page
title, home, fullscreen, close and a fold-away control, all drawn as paths rather than typed
glyphs a device font might not have.

Sign-in happens on the phone (Settings → per site) and shares one cookie jar with the car pane;
a JSON cookie export can be pasted instead when a site refuses an embedded browser. The pasted
text is never stored and no cookie value is ever logged.

**Netflix, honestly:** the desktop user agent, the protected-media permission and the licence
all work now. On the test unit playback then stops at `ERROR_DRM_RESOURCE_BUSY` — the home page
opens a player per preview tile and the software L3 CDM runs out of sessions. Opening a title's
own page instead of browsing the home page is the workaround to try first.

## Steering wheel and night theme

- Next/previous/play-pause reach the app that plays Android Auto's audio and are routed to the web
  panel when it is open (as a real tap on the player's own buttons) and to Android Auto otherwise.
  They arrive over Bluetooth, so the phone must be paired with the head unit — the USB link carries
  touch only.
- The night-mode sensor event is always sent now, refreshing a missing location in the background
  and falling back to the time zone's own sun position.

## Reconnect after a resize can no longer lose its settle

Reported and fixed: connect, open YouTube, and AA sometimes never re-shaped itself; resizing then
also did nothing. The settle is now scheduled on every path into the pane (already-open pane,
web-fullscreen toggle both ways, re-tapping the open site), retried if it fires before layout,
and the reconnect itself is generation-tagged so a newer settle supersedes an older delayed start
instead of two probes killing each other mid-handshake. The applied shape is only recorded once
the handshake establishes, and is forgotten if every attempt fails, so the next drag can trigger
again. Every settle logs its decision (`reconnect` / `skip … drift=…%`).

By design, unchanged: a drag inside the same resolution class with under 8% aspect drift does not
reconnect, and a resize still takes roughly four seconds to land (1.5 s settle + gearhead's hold).

## Phone UI: Cockpit

- **Home** is a left-aligned cockpit block: a line-art car inside a gauge arc with flowing
  airflow hairlines, a mono instrument strip (Server / Link / Car with a dot *and* a word), one
  primary action, flat rows under "Other ways", and **Open Android Auto** pinned in every state
  for changing AA settings or restarting its server. No support banner, no bottom bar, no build
  hash in the top bar.
- **Setup** shows "Step X of 4" with a progress bar and a skip control; **Settings** is grouped
  into General / Car / Accounts / Help and about / Advanced.
- **Language follows the system** (English default, Indonesian in `values-in`), overridable from
  the globe + code chip in the top bar and from Settings → General → Language; the choice is kept
  across restarts on every supported Android version.
- Colours: warm near-black slate, one signal-amber accent for interactive things, green/amber
  only for status; Space Grotesk and IBM Plex Mono are bundled. No Arabic remains anywhere in
  the app — the support ask speaks the selected language like everything else.
- Ad skipping also works in the player's fullscreen (where the native fullscreen view covers the
  page, the ad is finished through the video element once YouTube's own Skip button is present),
  and the skipper reports its own cost in the log every 15 s.

## Not in this build

- "Advanced" still opens the legacy preferences screen (phase 3 of the revamp).
- The car-side UI is unchanged from 1.6.0.

## Performance pass 1: the car display runs at the encoder's frame rate

The phone-to-head-unit path was measured healthy (a handful of dropped frames per session), but
the virtual display was created at the phone's default 60 Hz while Android Auto sends 30 fps --
so SurfaceFlinger composited, and the encoder ingested, twice as many frames as ever changed.
One log shows the mirror encoding at a sustained 59-60 fps against AA's 30.

- The virtual display is now created with `setRefreshRate(fps)` (Android 11+; the encoder's own
  30 fps for the usual CarbitLink config), and recreated if the requested rate changes. Older
  Android keeps the previous behaviour.
- The in-app logcat capture now filters INFO lines to the tags diagnostics actually read
  (codecs, Chromium, audio, choreographer); WARNING and above always pass, and anything
  unparsable passes too. The capture thread no longer formats and enqueues every framework
  INFO line for the whole session.

Watch for `virtual display 1024x592 refresh=30Hz` in the log, and for the mirror's encoded fps
in `stats 5s` settling near 30.

## A phone call no longer ends the session

Reported: converse on an incoming call for a moment, hang up, and the head-unit connection was
gone -- back to the Closed screen and starting over.

Two transient events were being treated as a permanent exit:

- **Video focus.** When the phone switches to its own UI (the dialer during a call), gearhead asks
  for NATIVE video focus. The probe used to stop the whole session on that alone, on the assumption
  that NATIVE meant the driver's Exit button. It now acknowledges the requested focus and keeps
  the session; a real exit is still honoured because it arrives as a shutdown (below).
- **Shutdown reason.** Every `SHUTDOWN_REQUEST` ended the session for good, whatever its reason.
  Only `USER_SELECTION` (the Exit button, and the shutdown this app itself sends) is final now.
  Any other reason is acked and the established-session loop simply reconnects -- the same
  recovery a dropped link already had.

The log says which happened:

```
RX VIDEO_FOCUS_REQUEST mode=2 reason=… -- acking, keeping session
RX SHUTDOWN_REQUEST reason=… -- not a user exit, acking and reconnecting
RX SHUTDOWN_REQUEST reason=1 -- user exit, ending session (no auto-reconnect)
```
