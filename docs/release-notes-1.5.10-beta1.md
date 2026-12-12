# AA Bridge 1.5.10-beta1

Two things this build adds, both test builds — nothing is released yet.

## Night theme actually arrives

Android Auto picks its theme from a night-mode sensor event, and this app is the only thing that
sends one. It used to answer "unknown" whenever no location had been cached — permission not
granted, GPS off, or nothing had asked for a fix yet — and then sent nothing at all. A session
started at night therefore stayed on the **day** theme for as long as it lasted.

Now it always answers:

- a missing or stale fix is refreshed in the background, at most once every 10 minutes (the sensor
  is polled every 5 seconds, so a request per poll would be absurd);
- with no location at all it falls back to the sun's position at the time zone's own meridian,
  assuming the equator. For Indonesia that is within minutes of the real sunset.

The fallback has its own unit test against Jakarta's real sunrise and sunset.

## Steering-wheel media buttons

Short version: **the wheel's buttons never reached this app**, and the log proved why. The CarbitLink
link carries touch only — zero key events in a whole session — while the head unit reported
`bluetoothPolicy: 0` and an empty Bluetooth address. If the wheel's keys arrive at all, they arrive
over **Bluetooth**, and only once the phone is paired with the unit.

What this build adds:

- one `MediaSession` for the length of a car session, so Android routes the phone's media buttons to
  the app that is playing Android Auto's audio — before this they were dropped;
- receipt of both key events and AVRCP transport calls (some Bluetooth stacks send the latter);
- the media keycodes advertised to Android Auto in `keycodes_supported`, without which AA discards
  key events it was not told to expect;
- `sendKey`, which delivers a press to AA as an input report — **unverified on a real unit**, this
  project has never sent a key event before.

Routing: if the web panel is open, the key goes to the page — Next and Previous are sent as a **real
tap** on the player's own buttons, because YouTube ignores scripted clicks. Otherwise the key goes to
Android Auto, where a music app will act on it.

Settings → Android Auto → **Steering wheel media buttons** turns the whole thing off if a player on
the phone loses its buttons.

### To test it

1. Pair the phone with the head unit over **Bluetooth** first — without that nothing can arrive.
2. Open the YouTube panel and press Next on the wheel. The log should show `media button … -> key 87`
   then `media key 87 -> web pane` and `media next: tapping the player's own button`.
3. Close the panel and press Next again: `media key 87 -> Android Auto` and `TX INPUT key 87`.
4. If nothing at all appears in the log, the head unit is not forwarding the buttons — that is the
   unit's own setting, not the app.
