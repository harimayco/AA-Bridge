# Web split: YouTube / TV beside Android Auto

A right-hand pane in the car presentation that shows a web page, with Android Auto on the left and
a divider between them. Nothing about the Android Auto stream changes: the AA `TextureView` is the
same one, decoded the same way, and the encoder is untouched. The pane is extra content inside the
same `VirtualDisplay`, so it reaches the car through the existing capture path.

## How it appears in Android Auto's app list

Two independent facts, both required:

1. `res/xml/automotive_app_desc.xml` declares `<uses name="media"/>`, which is what makes Android
   Auto consider the package at all.
2. Android Auto lists **one tile per `MediaBrowserService`, labelled by that service's own
   `android:label`** -- not by the app's label. `YoutubeMediaService` and `TvMediaService` are
   therefore two tiles from one APK.

Each service plays nothing. Its single item calls `WebLauncherBus.request(target)`, which reaches
the live presentation in this same process. A `MediaSession` is attached only because Android Auto
drives media apps through transport controls -- without it the tile is listed but does nothing
when tapped.

Requires **Developer mode -> Unknown sources** in Android Auto, since the package is not
Play-approved.

## Why the split is a hand-written `ViewGroup`

`SplitLayout` measures and lays out its three children itself. A weighted `LinearLayout` would
re-measure both panes -- including the AA `TextureView` -- on every divider move event. One float
plus one layout pass is the whole cost here; the divider drag is capped at ~33 Hz for the same
reason.

Switching the pane on does **not** rebuild the presentation. Dismissing it would destroy the AA
surface and restart the decoder: a black flash and a lost GOP for what is only a layout change.

## Performance rules this follows

- No `WebView` exists while the pane is closed. Created on open, `destroy()`ed on close; a WebView
  keeps a renderer process alive whether or not it draws.
- No auto-play: `mediaPlaybackRequiresUserGesture` is on. The phone is already decoding AA; a video
  that starts by itself is the difference between "works" and "the car stutters".
- No JavaScript polling. Keys are delivered as real key events to the focused page element, and
  nothing injects script into the site.
- No JavaScript bridge, no file access, no mixed content, no downloads, non-http schemes blocked.
- `car-web` log line prints `PerfStats.summary()` 15 s after the pane opens, so a capture shows AA's
  frame rate with the pane actually running rather than an assumption that it is fine.

## Account / sign-in

The WebView cookie jar is per app data directory, not per instance, so `WebLoginActivity` (Settings
-> Login YouTube) signs in the same session the car pane uses. No token is copied anywhere.

`UNKNOWN`: Google sometimes refuses sign-in from a WebView ("this browser or app may not be
secure"). `WebProfile` presents a Chrome user agent to get past the cheap check, but that is not a
guarantee. If sign-in is still blocked, the account has to be paired through `youtube.com/tv`
instead.
