# AA Bridge 1.4.2

Two changes, both about the update itself: where the app looks for one, and whether the file it
downloaded is the file that was published.

**Install this one by hand.** Builds before this release looked for updates in the original
repository, so they will not see 1.4.2 on this one. Download it once from the README link; from then
on the app updates itself as usual.

## The update check follows this repository

The address was hard-coded to `alimorgaan/AA-Bridge`. On a build from this fork that means the app
watches a repository that is not publishing these builds — it either finds nothing new or offers
someone else's APK, which fails to install.

It is now a build-time value, `UPDATE_OWNER`/`UPDATE_REPO`, defaulting to `harimayco/AA-Bridge` and
overridable with `-PupdateOwner=… -PupdateRepo=…`. Moving the project again does not need a new
release just to repoint the check.

## A damaged download is caught before the installer

GitHub publishes a SHA-256 for every release asset. The app now hashes the finished download and
refuses it, with "Update download was damaged — try again", when the two disagree. Before this, a
truncated download went straight to the installer and surfaced as "app not installed", where it
looks exactly like a broken APK.

Releases published without a digest still install: unverified is the old behaviour, not a reason to
block an update. The check runs off the main thread, so it never freezes the dialog.

## Notes

- Nothing else changed. Same picture, same performance behaviour as 1.4.1.
- **Audio is still on the phone by default.** Pair over Bluetooth and set
  **Mic / speaker → Bluetooth if connected** to hear it through the car.
- Hotspot and shared-network support is still experimental.
- The signing key is the same one as 1.4.0 and 1.4.1, so this installs over them without uninstalling.
