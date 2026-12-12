# AA Bridge 1.5.10-beta4

Test build. Changes only how Netflix is asked for its page.

## Why Netflix said "open the app"

Netflix decides what to serve from the **user agent**, before any account or DRM question is asked.
A mobile browser — which is what the pane has always claimed to be — gets a page that says "open the
Netflix app" and no player at all. Signing in first makes no difference: the block is upstream of
that.

## What this build does instead

For the Netflix pane only, the WebView now asks as **desktop Chrome on Linux**:

```
Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/<engine version> Safari/537.36
```

The engine version is read from the WebView's own agent instead of typed in, so the two never
disagree about which Chromium they are. Along with the desktop agent, three settings that a desktop
page needs:

| Setting | Why |
|---|---|
| `useWideViewPort` + `loadWithOverviewMode` | a desktop page has no mobile viewport; without these it renders as a column with a third off-screen |
| third-party cookies | Netflix fetches its licence and media from other origins (nflxvideo.net) |
| mixed content allowed | the same requests are not all https from its point of view |

Every other site keeps the mobile agent and the stricter profile it has always had.

## What this does **not** promise

Playback still depends on the device's Widevine being usable from a WebView, and on Netflix
accepting a browser it does not officially ship. If it refuses, the page says so in words rather than
returning an error, so the pane now reads that page and records it:

```
[web-pane] Netflix: the page says browser-not-supported
[web-pane] Netflix: the page says asks-for-the-app
```

That is the line to look for. If it says either of those, no further setting here will change it —
the remaining options are to keep Netflix out of the dock, or to watch it in the phone's own app.

One practical note: the desktop Netflix page in a 30% split pane will be cramped. It is usable in the
pane's full-screen mode (the ⤢ button), which is also the only way the video is large enough to watch.
