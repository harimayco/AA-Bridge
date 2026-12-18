# AA Bridge 2.0.0-beta1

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

## Not yet in this build

- **Advanced** still opens the old preference screen. It inherits the theme not at all yet; moving
  it onto the same components is phase 3 of the revamp.
- Nearby cars, Help and About keep their structure; they pick up the new buttons, colours and the
  labelled back arrow automatically.
- The car-side UI (dock, bar, panel) is unchanged.

## Version

2.0.0-beta1 (code 34). Nothing is published until it is asked for.
