# AA Bridge 1.5.10-beta3

Test build. Adds sign-in for each site on the phone, and a way to paste a cookie export when a site
refuses to let a WebView log in at all.

## Settings → Login situs

Three entries now: **Login YouTube**, **Login Netflix**, **Login Vidio**. Each opens the same screen
as before — a WebView on the phone, where the real keyboard and clipboard work — and because every
WebView in the app shares one cookie jar, the car pane is signed in as soon as the phone is.

The addresses are the sites' own sign-in pages, not their front pages: hunting for the account menu
on a mobile site is exactly the friction this screen exists to remove. Vidio's entry goes to
`vidio.com/users/sign_in`, which redirects to its mobile form.

## Import cookies

A button on that screen, for the sites whose login flow simply refuses an embedded browser. It opens
a paste box; `Simpan` puts every cookie into the jar, flushes it, and reloads both the login page and
the car pane if one is open.

Accepted shapes are what the common extensions emit:

```
[ { "name": …, "value": …, "domain": ".netflix.com", "path": "/", "secure": true, "httpOnly": true } ]
{ "cookies": [ … ] }
{ "name": …, "value": …, "domain": … }
```

- `expirationDate` may be seconds or milliseconds; the unit is read from the magnitude.
- An expired cookie is dropped rather than imported as dead weight.
- An entry without a name or a domain is skipped — nothing is guessed.
- `HttpOnly` is honoured: the jar stores it, the page's JavaScript still cannot read it.
- Third-party cookies are enabled **only** on this screen, because sign-in flows redirect through
  other hosts. The car pane keeps them off.

**What it is not.** These are your own session cookies, and the app treats them as credentials: the
pasted text is never written to prefs or a file, no cookie value ever reaches the log, and the box is
discarded as soon as it is used. Only a count and the domains appear in the log:

```
[web-login] cookies imported=14 skipped=0 domains=[.netflix.com]
```

Exporting from Chrome on the phone is not possible without root (Chrome encrypts its cookie store),
so the JSON has to come from a desktop extension such as Cookie-Editor, EditThisCookie, or
Get cookies.txt.

## Honest expectations

- **Vidio**: sign-in should work; the cookie route is a fallback if its form misbehaves.
- **Netflix**: sign-in may work and a pasted session may show as logged in, but playback still needs
  DRM and an approved browser. If Netflix refuses to play, cookies will not change that.
- **YouTube**: already worked through Google's page; the import path is there because "all three"
  was asked for, and it is useful when Google rejects the embedded browser.

## Unchanged

Everything from beta1 and beta2: night theme that always arrives, steering-wheel buttons, no tiles in
the Android Auto app list, and the Netflix/Vidio tiles in the dock.
