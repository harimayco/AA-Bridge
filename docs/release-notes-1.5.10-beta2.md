# AA Bridge 1.5.10-beta2

Test build. The two features from beta1 are unchanged; this adds what came out of testing it.

## YouTube and TV Live ID are gone from the Android Auto app list

They appeared there because Android Auto lists **every** media browser it can find, and the app
declared two of them. That is also why they could not simply be hidden: while the declaration exists,
AA shows the entry. Worse, AA asks for that list again on every refresh, and on a real unit that
reopened the TV pane four times after it had been closed.

Both entries and their services are gone. The pane now opens only from the floating dock, which is
where a driver asks for it. Two things follow:

- the auto-open behaviour disappears with them — nothing opens by itself any more;
- the app now has a single media session (the one that listens for the steering wheel), so the tile
  sessions can no longer take those buttons.

## Netflix and Vidio have their own tiles

```
[ YouTube ] [ Netflix ]
[ TV Live ID ] [ Vidio ]
```

Two rows of two, in that order. Four tiles across one row would squeeze their labels at car-screen
width.

Be warned, in plain words: **Vidio should work, Netflix probably will not.** Netflix's web player
demands DRM and an approved browser, and a WebView is neither. Rather than promise it and let you
discover otherwise, the pane now logs the final URL and title of every page it finishes loading:

```
[web-pane] loaded https://www.netflix.com/browse title=Netflix
```

So the answer to "does it play" is read from the log, not guessed at. If Netflix shows "your browser
is not supported", that is the honest end of it — there is no trick worth shipping for it.

## Unchanged from 1.5.10-beta1

- **Night theme**: always sent now, with a time-zone fallback when no location is available.
- **Steering wheel buttons**: a media session for the length of a car session, keys forwarded to the
  web pane when it is open and to Android Auto otherwise. Remember that the buttons only arrive over
  Bluetooth, so the phone has to be paired with the head unit.

## Not in this build

The vehicle name. The head unit sends `carBrand: "test-car-brand"` (with `carConfig` and `carModel`
as their own placeholders) and there is no real brand or model anywhere in the protocol, so the app
shows what the car says. Left as it is, by request.
