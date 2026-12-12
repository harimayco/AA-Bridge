# AA Bridge 1.5.10-beta6

Test build. One wrong address, found in the live site rather than guessed at.

## Vidio's login URL was pointing at nobody

The login screen for Vidio used `https://www.vidio.com/users/sign_in`. Fetching it shows what that
really is:

```
/users/sign_in  ->  302  ->  https://m.vidio.com/@sign_in/channels
<title>Streaming Channel Mr 2026</title>
```

Vidio reads the first path segment as a **user name**, so `sign_in` became a channel called "sign_in"
and the screen opened a page about a user who does not exist. Nothing to sign in to, which is exactly
what it looked like.

The real page, verified against the live site:

```
https://m.vidio.com/users/login
<title>Halaman Login - Login Vidio.com | Vidio</title>
```

That is what the Vidio row opens now. The form itself is rendered by script, so it appears a moment
after the page does — normal for this site and for Netflix alike.

## Unchanged

Everything from beta1 through beta5: night theme, steering-wheel buttons, no tiles in the Android
Auto app list, Netflix/Vidio tiles in the dock, per-site sign-in with cookie import, the desktop user
agent for Netflix, and the DRM permission that was being refused (beta5).
