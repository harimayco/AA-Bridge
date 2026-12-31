# AA Bridge 3.0.0-alpha6 — fix: field 11 uses the legacy UiConfig schema

Regression fix for alpha5, which broke Android Auto boot on the owner's phone
(AA 18.1): the phone showed the Android Auto logo, then its projection service
died; every retry after a head-unit-server restart died the same way.

## Cause (from the 31 Dec logs)

alpha5 advertised the GAL>=4.3 `AdditionalVideoConfig` in VideoConfiguration
field 11 (32 bytes; discovery response 255B -> 287B). On a phone that never
negotiated GAL 4.3, fields 6/7 of that message are read by the legacy UiConfig
parser as `supported_actions` / `cutouts` -- invalid enum values and a cutout
rect with right < left. The phone accepted discovery, opened every channel and
sent codec config, then died 0.2-3 s in, before the first video frame; its
server then refused connections until the head unit server was restarted, and
the cycle repeated identically 3/3 times. The runtime 0x8009 path was never
reached in those logs.

## Fix

Field 11 (and the UpdateUiConfigRequest payload) now use the legacy UiConfig
schema: margins only, with the legacy Insets field order (top, bottom, left,
right) -- the variant open-headunit ships against real Android Auto phones.
No fields 5-8 are sent. Discovery response shrinks back to ~267B.

Everything else from alpha5 is unchanged (adaptive reconnect, decoder
retention, drift threshold, keyboard fixes, Settings cleanup). If this build
still dies at boot on the same phone, the next step is dropping field 11
entirely back to the proven alpha4 wire format.

Unit test updated to lock the legacy UiConfig contents.
