# AA Bridge 3.0.0-alpha7 — stability fixes from the alpha6 logs

alpha6 made Android Auto unstable in the field (31 Dec logs). Two bugs from
alpha5, both proven in the log, both fixed here:

## 1. UpdateUiConfigRequest was sent on the main thread

Every send failed with `NetworkOnMainThreadException` after the TLS record had
already been produced (13:50:21 and 13:50:42 in the logs), so the
no-reconnect path never actually sent anything. The send now runs on the same
executor as touch, and the negotiated margins are only recorded after a
successful write.

## 2. Adaptive early reconnect hammered a tearing-down server

The 0.8 s start + five rapid 1.2 s silent retries left gearhead deaf for
minutes (`no VERSION_RESPONSE` cycles while the port stays open) on resizes
#1 and #3, while alpha3/4's patient attempt after a 2.6 s wait simply worked.
Reverted to the proven timing: 2.6 s wait, full 5 s version timeout, one
silent retry. Pacing (1.5 s), decoder retention and the 20% drift threshold
stay -- none were implicated.

## 3. Field 11 disabled until proven

Even the legacy UiConfig field 11 correlates with first-attempt deaths right
after a head-unit-server restart in the alpha6 logs (EOF/reset ~0.25 s after
discovery, second attempt healthy; the same pattern occurred once pre-field-11,
so gearhead warm-up may share the blame). Discovery no longer advertises
field 11 (back to the proven 255B wire format) and the runtime sender stays
dormant behind that; settles take the reconnect path. Code and tests remain.

Everything else from alpha5/6 is unchanged.
