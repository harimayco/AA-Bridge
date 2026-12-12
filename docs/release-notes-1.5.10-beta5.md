# AA Bridge 1.5.10-beta5

Test build. The "protected content" failure was caused by this app, not by the phone's DRM.

## What was actually wrong

Android asks the **embedding app** before a WebView may play DRM at all. Widevine arrives as a
permission request carrying `RESOURCE_PROTECTED_MEDIA_ID`. This pane denied every permission it was
ever asked for:

```kotlin
override fun onPermissionRequest(request: PermissionRequest) {
    request.deny()          // <- including protected media
}
```

That denies the structured-clone microphone, the camera, **and the DRM licence**. The page loads,
the player starts, and then playback dies with "protected content" — exactly what you saw. Signing
in, spoofing a desktop user agent, and every other step were beside the point: the licence was never
going to be granted.

For the record, from the same inspection of AA Karbit: its APK contains `PermissionRequest` and
`android.webkit.resource.PROTECTED_MEDIA_ID`, and **no** Widevine, MediaDrm, HDCP, ExoPlayer or
media3 code at all. It does not work around DRM; it grants the one permission this app was refusing.

## The fix

Protected media is now the **only** thing granted. Microphone, camera, MIDI and everything else stay
denied, and a request that asks for both gets only the DRM part.

```
[web-pane] granted protected media (DRM) to the page
```

That single line is the sign the licence handshake was allowed to start.

## One line of evidence added

For pages that need DRM, the pane also records whether the phone exposes Widevine at all:

```
[web-pane] Netflix: device widevine=true
```

Independent of what the page decides. `false` would mean no protected stream can ever play here, and
the answer would be "not this device", not "not this app".

## What to expect

- **Netflix** now has a real chance: desktop user agent (beta4) so the player is served, and the DRM
  permission (this build) so the licence can resolve.
- **Vidio premium** benefits from the same fix; its free content never needed it.
- If Netflix still refuses, the log will say where: `device widevine=…`, the page's own verdict line,
  or neither — and each of those is a different answer.

Keep in mind that even when it works, the desktop page in a 30% split is cramped: use ⤢.
