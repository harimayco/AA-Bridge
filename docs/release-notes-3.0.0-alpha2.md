# AA Bridge 3.0.0-alpha2 — dashboard link-mode picker

Follow-up to alpha1 (whose TCP listener was verified with an external VNC viewer on a laptop;
still no Display Audio head unit tested).

## Dashboard: two link modes, one tap apart

- Home gains a **Link mode** segmented picker right under the status strip:
  **Carbit / QDLink** ⇄ **MM-Link**. Tapping a mode switches for real — MM-Link starts its
  listener (or takes the JVC accessory), Carbit/QDLink stops any MM-Link session so the usual
  cable / Wi-Fi Direct / hotspot flows own the screen again. A live session always wins over
  the remembered preference, so plugging either kind of car in flips the picker by itself.
- In MM-Link mode the dashboard shows a card with **`ip:port` for a VNC viewer**
  (tap to copy), "waiting for a viewer" / "viewer connected" state, or the USB-linked state
  over a cable. Tapping the card while nothing is listening starts the listener.
- The status strip's link lamp reads **MM-Link** while its session runs, Home's disconnect row
  covers MM-Link too, and the foreground-service notification shows `MM-Link · ip:port`.
- Settings → *MM-Link (alpha)* now follows the live listener state and writes the same
  remembered mode the dashboard uses.

## State

Snapshot gained `mmLinkActive` / `mmLinkAddress` / `mmLinkPort`; the listener fills the address
from the phone's private IPv4 at bind time. Carbit/QDLink behaviour is unchanged apart from
recording the mode preference when a session starts.
