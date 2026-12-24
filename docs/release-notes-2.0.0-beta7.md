# AA Bridge 2.0.0-beta7

A UI revamp. Same features as 1.6.0; the screens a driver sees first were rebuilt so they explain
themselves.

## Home: one card, same shape in every state

The status screen used to be a ring, a headline, a paragraph and a stack of text links whose wording
changed per state while the layout did not. It is now:

- **one status card** — icon, what is happening in one sentence, and only the actions that state has.
  READY offers *Connect without a cable*; NEEDS_TAP offers *Open Android Auto*; NOT_FOUND offers
  *Try again*; CONNECTED offers *Disconnect* when wireless. Same card, so it is never re-learnt.
- **Shortcuts** — a small card that is always there. Its first row is **Open Android Auto**, for
  changing Android Auto's settings or restarting its head-unit server, without hunting for the app.
- **a status strip** at the bottom with three parts — Server (*Running* / *Off*), Link (*Cable* /
  *Wireless* / *Link*), Car (*Connected* / *Not connected*) — each with an icon **and a word**, so the
  state is not carried by colour alone.
- *Send logs* moved out of the main screen into Settings.

The large radial glow and the 176dp animated ring are gone; the status is in the card.

## Setup: shows where you are

- **Step X of 4** with a progress bar at the top.
- **Skip for now** on steps 2–4, so a half-finished setup is never a dead end — Home picks up from
  the same point later and its *Open Android Auto* button is the shortcut.
- The active step is bordered in teal; finished steps turn into a tick; upcoming steps are dimmed.
- Every step's button is the same solid style; "I did this" is a quiet secondary link.

## Settings: grouped by what you are trying to do

```
Car            Wireless car (if remembered) · Open Android Auto · Open the web panel on the car
Accounts       YouTube · Netflix · Vidio          (their own marks, "Sign in on the phone")
Help and about Help · Send logs · Check for updates · Support · About
Advanced       Advanced
```

- The three login rows use the sites' own icons instead of three identical person glyphs.
- Rows open or go somewhere and show a trailing arrow; *Forget* stays a visible text button.
- The back arrow now has an accessible label ("Back" / "Kembali"); it had none.

## Visual language

- **Three surface levels with a visible border** (`#111A20` card, `#17252D` active card, `#2F424C`
  border at 1.85:1 against the background) — cards used to be within 1.3:1 of the background and
  vanished in daylight.
- **One type scale** (title 20, body 16/24, secondary 14/20, label 12–14). The 10–11sp uppercase
  micro-labels are gone; only section headings use small caps.
- Primary buttons are solid teal with dark ink (10.8:1); secondary links are 48dp tall, which they
  were not before.
- Copy is one language at a time.

## Language follows the system

English is the default, Indonesian is in `values-in`. On a phone set to Indonesian every screen here
is Indonesian; on any other phone it is English. The web-login strings that used to be Indonesian
inside the default resources moved to `values-in`, so nothing is mixed on one screen any more.

## Ad skip in fullscreen

Auto-skip only worked in the pane, not in the player's fullscreen: there WebView paints the video
with a **native fullscreen view on top of the page**, so the Skip button stays in the DOM but
nothing is tappable, and the synthesised tap lands on the WebView underneath it.

In fullscreen the skipper now finishes the ad through the video element (`currentTime` to its end)
instead — and still only once YouTube's own Skip button is present in the DOM, the same rule as
the tap path. Normal mode is unchanged (the proven real tap). The log says which path ran:

```
[web-pane] html fullscreen on
[web-pane] ad: skipped in fullscreen (seek)
[web-pane] html fullscreen off
```

The skipper also reports its own cost once every 15 s while a page has it installed, so "it is
cheap" can be checked rather than believed:

```
[web-pane] ad skipper cost: avg=0.05ms max=1.20ms ticks=30
```


## Colours: slate + one accent

The teal/cyan neon palette is gone. The phone UI now uses a quiet slate base with a single blue
accent for anything interactive and green/amber used only for status:

| Role | Colour |
|---|---|
| Background | `#0B0F14` |
| Card / active card | `#141B23` / `#1C2631` |
| Border | `#33424F` |
| Text / muted | `#F2F5F8` / `#94A3B8` |
| Accent (buttons, links, active step) | `#6EA8FE` |
| Success (connected, done) | `#34D399` |
| Warning (needs attention) | `#F5B94A` |

Contrast was measured for every pair (text 15.9:1 on cards, muted 6.8:1, ink on accent 7.4:1, ink on
warning 9.5:1). The car-side UI is untouched: it never used these tokens.

## Language: a chip at the top, and a row in Settings

The phone's language is still followed by default (English default resources, Indonesian in
`values-in`), but it can now be overridden in the app:

- **Top bar of Home**: a small pill with a globe icon and the language code on screen (**EN** / **ID**),
  next to the settings gear. Tapping it opens a three-way choice: *System default*, *English*,
  *Bahasa Indonesia*.
- **Settings → General → Language**: the same choice, with the current selection written out and the
  code at the right.
- The choice is stored (`app_language`) and applied on every start through AppCompatDelegate, so it
  works on Android 10–16, not just 13+. Changing it recreates the screen and the new strings arrive
  immediately.


## No Arabic left in the UI

The support ask was written in Egyptian Arabic and marked `translatable="false"`, so it stayed Arabic
on every phone in every language; a whole `values-ar` translation and an RTL wrapper in the support
dialog and banner existed only for it.

- All 13 support strings are now English in `values/` and Indonesian in `values-in/` — the same two
  languages as the rest of the app.
- `values-ar` is removed; a phone set to Arabic falls back to English instead of a half-translated
  Arabic UI.
- The support dialog and banner no longer force right-to-left layout (that wrapper existed for the
  Arabic text only).
- One leftover Arabic quote in a Kotlin comment is gone too.

Nothing else in the app (Kotlin, resources, assets) contains Arabic characters any more.


## Language switch: it was applied to the wrong kind of Activity

Picking Bahasa Indonesia stored the choice and called `AppCompatDelegate.setApplicationLocales()`,
but the home screen never changed. Cause: `MainActivity` extended `ComponentActivity`, and
AppCompatDelegate only applies locales to `AppCompatActivity` — so every phone screen (Home,
Setup, Settings, Nearby, Help, About) was untouched, and only `WebLoginActivity` / `SettingsActivity`
(the two AppCompat ones) would have switched.

- `MainActivity` now extends `AppCompatActivity` (its theme already descends from Theme.AppCompat,
  as the other two do).
- Added `res/xml/locales_config.xml` (`en`, `in`) and `android:localeConfig` on the manifest, which
  is what Android 13+ needs before it will accept a per-app locale, and which also lists the app in
  the system per-app language screen.
- Changing the language now recreates the screen and the strings switch immediately.


## Cockpit: the Home screen rebuilt around one instrument strip

The generic card stack is gone. Home is now a left-aligned cockpit block:

- **Kicker + status sentence**: a coloured dot and a mono label (`READY`, `CONNECTED`,
  `ACTION NEEDED`...), the status as a 30sp Space Grotesk sentence, and one quiet explanation.
- **Instrument strip**: `SERVER ● RUNNING | LINK ○ WIRELESS | CAR ● CONNECTED` in IBM Plex Mono,
  separated by hairlines — replaces the three-circle bar that looked like a tab bar and duplicated
  the card text.
- **One primary action**: a single solid signal-amber button (or none, when the state has nothing
  to do). Everything else is a flat row under **OTHER WAYS** with a line icon and chevron.
- **Open Android Auto** stays pinned below a hairline, in every state.
- No more support banner on Home, no byline or build hash in the top bar, no bottom bar.

Colour and type:

| Role | Value |
|---|---|
| Background | `#0B0C0E` with a 4.5%-opacity dot grid |
| Surface / hairline | `#141619` / `#2A2E34` |
| Text / muted | `#F3F1EC` (warm white) / `#8B9198` |
| Accent (primary action, "needs you") | **`#FF8A3D`** signal amber |
| Healthy | `#3FB68B` |

- Fonts bundled in `res/font` (no download at runtime): **Space Grotesk** (Regular/Medium/Bold)
  for headings, body and buttons, **IBM Plex Mono** (Medium/SemiBold) for labels, status values
  and build tags.
- Top bar is now just the wordmark, a compact `EN ▾` language chip and the gear.
- Settings, Setup, Nearby, Help, About and the support dialog inherit the new palette, hairlines
  and type; back arrow is neutral, row icons muted, cards are 14dp with hairline borders.


## Cockpit hero: a car, a gauge, and airflow hairlines

Home gains its signature element above the status: a front line-art car inside a gauge arc, with
fine airflow lines flowing behind it.

- The car is drawn in one Canvas (body, glasshouse, mirrors, grille, headlights, wheels, plate),
  so there is no photo and almost no APK cost. The plate carries a short mono code
  (`READY`, `SEARCH`, `LINK`, `LINKED`, `ACTION`, `NO CAR`, `WIFI`).
- Six 1dp airflow hairlines curve around the car and flow with a moving dash phase; they take the
  status colour at 10% opacity idle and 16% while searching or connecting.
- The gauge behind the car has 13 ticks and an active arc that sweeps to the state's level over
  650 ms; the headlights light with the state (off when ready).
- Kept light on purpose: the drawing lives in a 168dp band, the paths are a handful of points, there
  is no blur and no shadow pass, and the whole animation freezes when the system animator scale is
  off (reduced motion). The hero is decorative and hidden from screen readers; the status words
  below it carry the meaning.
- The dot + kicker row above the title is gone -- the plate and gauge now say it.


## Reconnect after opening YouTube: the settle was sometimes never scheduled

Reported: connect, open YouTube, and Android Auto sometimes never re-shaped itself; resizing the
split then also did nothing. Three ways a settle could be lost, all now fixed:

- **Pane already open when the presentation was created.** That path built the pane but never
  scheduled a settle, so a handshake negotiated before the pane existed kept the full-panel shape
  until the next drag. It now schedules one, like the normal open path.
- **Web fullscreen toggle.** Entering/leaving web-fullscreen only changed the fraction; leaving it
  never reported the restored pane. Both ways now schedule a settle.
- **Re-tapping the site that is already open** returned early without reporting either. It now
  reports the settle too.

A settle that fires before the split is laid out is also retried (up to 3 times, 400 ms apart)
instead of being dropped for good.

## Reconnect pacing is cancellable, and the latch is honest

- Each reconnect request now carries a **generation**. A newer settle supersedes the delayed start
  and any gave-up retry of the older one, instead of several anonymous delayed starts each killing
  the previous probe mid-handshake.
- The new resolution/aspect is only recorded as *applied* when the handshake **establishes**. If
  every attempt fails, it is forgotten, so the next drag, reopen or preset triggers a fresh
  reconnect instead of being told the size is already in effect.
- Every settle is now logged with its decision, so a missing reconnect can be told apart from a
  skipped one:

```
split settled 352x592 -> 720x1280 -- reconnecting AA (#2)
split settled 480x592 -> 720x1280 decision=skip applied=720x1280 drift=3.1%
AA reconnect probe started at 720x1280 (attempt 1)
```

  The old "AA reconnected in place" line was printed at probe start, before any handshake; it now
  says *probe started*, and the applied shape is confirmed from the established callback.
- By design, unchanged: a drag inside the same resolution class with under 8% aspect drift still
  does not reconnect -- and the settle (1.5 s) plus gearhead's hold (~2.6 s) still makes a resize
  take roughly four seconds to land. That is the black-screen trade-off, now visible in the log.

## Not yet in this build

- **Advanced** still opens the old preference screen. It inherits the theme not at all yet; moving
  it onto the same components is phase 3 of the revamp.
- Nearby cars, Help and About keep their structure; they pick up the new buttons, colours and the
  labelled back arrow automatically.
- The car-side UI (dock, bar, panel) is unchanged.

## Version

2.0.0-beta7 (code 40). Nothing is published until it is asked for.
