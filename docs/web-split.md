# Web split: YouTube / TV beside Android Auto

A right-hand pane in the car presentation that shows a web page, with Android Auto on the left.
Nothing about the Android Auto stream changes: the AA `TextureView` is the same one, decoded the
same way, and the encoder is untouched. The pane is extra content inside the same
`VirtualDisplay`, so it reaches the car through the existing capture path.

## Coming and going

- **Opens on select.** Tapping the tile in Android Auto is a subscribe; the split is already on
  screen, no second tap on the single item.
- **A control row inside the pane** for every action: back, keyboard, `½`, `WEB+`, `⛶` full web,
  close. It is a normal child of the pane's layout, not an overlay. An overlay anchored to the
  presentation root never appeared on a real head unit; a control that is not on screen is worse
  than no control, so the row now lives in the same layout that already draws the page -- if the
  page is drawn, the row is drawn. It costs a strip of height and that is the right trade.
- **A phone-side shortcut** (Settings -> Open YouTube on the car screen) requests the same pane
  through `WebLauncherBus`. It exists because a tile that vanishes from Android Auto's list
  otherwise leaves no way in at all.
- **The divider still drags**, and is still the only continuous control. The bar covers the cases
  where dragging is awkward on a bumpy road.

## How it appears in Android Auto's app list

Two independent facts, both required:

1. `res/xml/automotive_app_desc.xml` declares `<uses name="media"/>`, which is what makes Android
   Auto consider the package at all.
2. Android Auto lists **one tile per `MediaBrowserService`, labelled and iconed by that service's
   own `android:label` / `android:icon`** -- not by the app's. `YoutubeMediaService` and
   `TvMediaService` are therefore two tiles from one APK, each with its own mark.

Each service plays nothing. Its item calls `WebLauncherBus.request(target)`, which reaches the live
presentation in this same process. A `MediaSession` is attached only because Android Auto drives
media apps through transport controls -- without it the tile is listed but does nothing.

Requires **Developer mode -> Unknown sources** in Android Auto, since the package is not
Play-approved.

## Why the split is a hand-written `ViewGroup`

`SplitLayout` measures and lays out its three children itself. A weighted `LinearLayout` would
re-measure both panes -- including the AA `TextureView` -- on every divider move event. One float
plus one layout pass is the whole cost here; the drag is capped at ~33 Hz for the same reason.

Switching the pane on does **not** rebuild the presentation. Dismissing it would destroy the AA
surface and restart the decoder: a black flash and a lost GOP for what is only a layout change.

`fraction` runs 0..1. At 0 the web fills the screen and the AA pane is parked at zero width rather
than hidden, so its surface and decoder stay alive and coming back is instant.

## Keyboard

An input method is never shown on the virtual display the car is looking at, so the keyboard is
ours (`CarKeyboard`). It appears when a page element takes focus and disappears when it loses it,
which is signalled by a single injected document-level listener.

**Where it sits is a setting.** *Full-width keyboard* (Settings -> Advanced -> Web panel, on by
default) spans the whole car screen across both panes. Turned off, it stays inside the web pane so
Android Auto remains readable while typing. Either way it stops above the control row instead of
covering it. The presentation owns the view and places it; the pane only forwards keys into the
focused page element.

That listener needs one bridge: `AaBridgeHud.editable(boolean)` -- two void methods, no data in,
no return value. It is the only `addJavascriptInterface` in the app. The worst a hostile page can
do with it is raise our keyboard. The alternative is polling focus every few hundred milliseconds,
which is exactly the timer this project does not want running on a phone already decoding AA.

Keys are delivered as real key events to the focused page element, never as script injected into
the site, so nothing here depends on YouTube's markup.

## Ads

`web_skip_ads` (Settings -> Advanced -> Web panel, on by default) injects a skipper that clicks
YouTube's own Skip button the moment it exists.

It is **not an ad blocker**: the ad still plays until YouTube offers the button, and an unskippable
ad is untouched. Taking the clicker from `BotBlake/yt-ad-autoskipper` and leaving the rest behind
was deliberate — that project is written against the desktop DOM (`ytd-*`, `#movie_player`) and the
pane loads `m.youtube.com`, so its selectors were copied, not its code. Its extension plumbing
(`chrome.storage`, service worker, options page) does not exist here, and its
`HTMLElement.prototype.addEventListener` patch was not carried over.

Cost was bounded on purpose: no permanent timer, the observer only watches class changes and child
insertions, checks are coalesced to one per 300 ms, and once the player element is found the
observer moves off the document onto it. `ad: skip clicked` / `ad: playing, no skip button yet` in
the `web-pane` log is the evidence that it worked, or that the site ignored the click.

## Performance rules this follows

- No `WebView` exists while the pane is closed. Created on open, `destroy()`ed on close; a WebView
  keeps a renderer process alive whether or not it draws.
- No auto-play: `mediaPlaybackRequiresUserGesture` is on. The phone is already decoding AA; a video
  that starts by itself is the difference between "works" and "the car stutters".
- No polling of any kind.
- No file access, no mixed content, no downloads, non-http schemes blocked.
- `car-web` log line prints `PerfStats.summary()` 15 s after the pane opens, so a capture shows AA's
  frame rate with the pane actually running rather than an assumption that it is fine.

## Account / sign-in

The WebView cookie jar is per app data directory, not per instance, so `WebLoginActivity` (Settings
-> Login YouTube) signs in the same session the car pane uses. No token is copied anywhere.

It opens Google's sign-in URL for YouTube directly, with `continue` pointing back at
`m.youtube.com`, so there is no account menu to hunt for and an already-signed-in account is
redirected instead of asked twice.

`UNKNOWN`: Google sometimes refuses sign-in from a WebView ("this browser or app may not be
secure"). `WebProfile` presents a Chrome user agent to get past the cheap check, but that is not a
guarantee. If sign-in is still blocked, the account has to be paired through `youtube.com/tv`.
