# AA Bridge 1.6.0

The split panel becomes a place to watch things: four sites, sign-in that works from the phone, and
steering-wheel controls. Plus a night theme that actually arrives.

## The web panel

| | |
|---|---|
| **YouTube** | `m.youtube.com` |
| **Netflix** | `netflix.com` — asked for its **desktop** page, which is the only one it will play in |
| **TV Live ID** | the channel list served from the app's own assets, so it works without a network |
| **Vidio** | `vidio.com` |

Two rows of two tiles in the floating dock. The bar above the page carries back, forward, reload, the
page's own title, home, full screen, close, and a fold-away control — all drawn as paths, so no
device font can turn them into boxes.

**YouTube and TV Live ID are no longer listed in Android Auto's app list.** Android Auto lists every
media browser it can find, and the two entries it had could not be hidden while they existed; on a
real unit AA re-asks for that list on every refresh and reopened the TV pane four times after it had
been closed. The panel now opens only from the dock, which is where a driver asks for it.

## Sign-in, on the phone

Settings → **Login YouTube / Netflix / Vidio**. Each opens the site's own sign-in page on the phone,
where the real keyboard and clipboard work; because every WebView in the app shares one cookie jar,
the panel on the car's screen is signed in as soon as the phone is.

Next to it, **Import cookies**: paste a JSON export from Cookie-Editor, EditThisCookie or Get
cookies.txt, and every cookie goes into that same jar, followed by a reload of the login page and of
the car panel if it is open. The shapes the common extensions emit are all accepted — an array,
`{"cookies":[…]}` or a single object — and expiry may be seconds or milliseconds.

Cookies are credentials, and the app treats them as such: the pasted text is never written to prefs or
a file, no cookie value ever reaches the log, and only a count and the domains are recorded.

## Steering wheel

A media session lives for the length of a car session, so Android routes the phone's media buttons to
the app that plays Android Auto's audio. Next, previous and play/pause then go where the driver is
looking: to the web panel when it is open — Next and Previous are sent as a **real tap** on the
player's own buttons, because YouTube ignores scripted clicks — and to Android Auto otherwise, where
a music app acts on them. Settings → Android Auto → *Steering wheel media buttons* turns it off.

The CarbitLink link carries **touch only** (a full session's log shows zero key events), so these
buttons arrive over Bluetooth: the phone has to be paired with the head unit for them to do anything.

## Night theme

Android Auto picks its theme from a night-mode sensor event, and this app is the only thing that sends
one. It used to answer "unknown" whenever no location had been cached and then send nothing at all, so
a session started at night stayed on the day theme for its whole life. It now refreshes a missing or
stale fix in the background — at most every ten minutes — and with no location at all falls back to
the sun's position at the time zone's own meridian.

## What changed under Netflix

Three separate problems, each found in a log rather than guessed at:

1. Netflix answers a mobile user agent with "open the Netflix app", so the pane asks as desktop Chrome
   on Linux instead.
2. Android asks the **embedding app** before a WebView may play DRM. This pane denied every
   permission request, which blocked the licence along with the microphone and camera. Protected media
   is now the only thing granted.
3. Vidio's login row pointed at `/users/sign_in`, which Vidio reads as a user channel called
   "sign_in" and renders as a page about nobody. It now points at `/users/login`.

**Known limit, stated plainly.** On the test unit the page, the sign-in and the Widevine licence all
work — and then the CDM runs out of sessions (`ERROR_DRM_RESOURCE_BUSY`), so playback does not start.
The likely cause is the Netflix home page creating a player for each preview tile against a software
L3 CDM with a low session limit. Opening a title's own page rather than browsing the home page is the
thing to try first. Netflix is there because it was asked for; it is not yet a promise.

Vidio's pages load and it needs no user-agent trick, but playback has not been verified on a unit yet.
