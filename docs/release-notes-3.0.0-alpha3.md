# AA Bridge 3.0.0-alpha3 — MM-Link "connected" means a viewer is connected

Fix for alpha2: starting the MM-Link TCP listener set the connection phase to ATTACHED,
which the dashboard reads as a connected car — so Home said "connected" while the card
correctly said a viewer was still being waited for.

- TCP listener idle (and after a viewer leaves): phase DISCONNECTED — Home is Ready,
  the picker still shows MM-Link, the card says "Waiting for a viewer…".
- Viewer connects: phase STREAMING — Home reads Connected, as it should.
- USB accessory (a real cable is attached) keeps ATTACHED, unchanged.
