# AA Bridge 1.4.4-beta1

A pre-release to try on a head unit that still looked "patah-patah" (jerky) even at the smallest
stream cap. If that is your car, this build targets the cause rather than shrinking the picture
further.

**1.4.3 had a bug worth naming:** it capped how many car frame requests were held, and quietly
dropped the rest. If the car really does block on each request — which the earlier capture suggests
— a dropped request is the car waiting forever. That is a freeze, not a soft picture. This build
removes that cap entirely by never needing more than one.

## What changed

- **One held request, one answer.** The car pulls frames far faster than they are produced. The
  app used to keep a two-deep queue of encoded frames; when it fell behind, one slow frame then
  answered a burst of stale requests back to back, which reads as the picture jumping rather than
  moving. Now only the *newest* frame is kept, and every request is answered immediately from it,
  or held for the next one — never more than one at a time. No request is ever dropped.
- **Every request still gets an answer.** If no frame arrives within 200 ms, the empty frame
  CarbitLink itself uses goes out and a repaint is asked for, so a still screen still recovers.
- **Fewer keyframe requests.** At most one per 400 ms instead of one per skipped frame. An encoder
  answers each request with a full intra frame, so the old rate poured bitrate into keyframes
  exactly when the encoder was already behind.
- **`SurfaceView` instead of `TextureView`.** The decoded picture now renders into its own hardware
  layer instead of being composited through the GPU. On a phone decoding one stream and encoding
  another, that copy was real work every frame.

## What did *not* change, and why

Requesting **push mode** from the car (so it stops pulling at its own rate) is the change most
likely to fix judder outright — but it cannot be done with the messages we have confirmed. Our
`CONFIG_CAPTURE` reply carries only codec, width, height and one extension byte: **there is no frame
rate field to ask for**. Push mode is also unverified on real hardware; every capture so far is pull
mode. Rather than guess at a wire format, this build answers at the encoder's own cadence, which
gets most of the same benefit inside the protocol we do know.

## Trying it

1. **Settings → Video → Target frame rate = 30 fps.** If it is 60, that alone doubles the decode and
   encode cost for frames the stream cap then throws away.
2. Leave **Stream cap** on Off first, then try Light/Medium. With the pacing fixed, a higher cap may
   now be smooth where it was not before — the cap was never the real problem.
3. The log has one line per video configuration and a `stats 5s` line that now reads

   ```
   stats 5s: requests=N sent=N encoded=N held=0/1 hasFrame=true/false | Mirror Xfps/Ykbps ...
   ```

   `held` should sit at 0 or 1. If `encoded` keeps up with `sent` and the picture is still jerky,
   the limit is the head unit's decoder, not this phone.

## Notes

- Pre-release: it is tagged and downloadable but never marked "latest", so nobody on a stable build
  is offered it.
- Same signing key as 1.4.0–1.4.3, so it installs over them (and they install over it).
- Audio is still on the phone by default. Hotspot and shared-network support is still experimental.
