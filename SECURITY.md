# Security

## What we protect

Your Discord user token. Anyone who has it can act as you on Discord, so Zrpc treats it like a password.

## Where the token goes

1. **In**: you log in with Discord inside the app (Zrpc reads the token once from the page's storage after you sign in), or you paste it yourself. Before it's saved, Zrpc checks that it works with `GET https://discord.com/api/v10/users/@me`.
2. **On your phone**: it's saved as AES-256-GCM ciphertext in the app's private storage. The key lives in the Android Keystore (in secure hardware, TEE or StrongBox, if your phone has it) and can't be exported.
3. **Out**: it only goes to
   - `https://discord.com/api/...` (your profile, the image proxy and application assets), and
   - Discord's gateway, inside IDENTIFY / RESUME frames. That's `wss://gateway.discord.gg`, or another `*.discord.gg` address if Discord sends one for reconnecting.

Nothing else ever gets it. That's not just a promise: the code enforces it (`security/TokenGuard.kt`) and there are tests for it.

The [README](README.md#token-protections) has a table of everything that could go wrong and what Zrpc does about each one.

## What we don't do, on purpose

- No analytics, no telemetry, no crash uploads. Crash reports stay on your phone until you decide to share them, and the token is removed from them first.
- No server of our own. Images go to a public image host (atm.rip, qu.ax or catbox.moe) without any account data. Gallery images are uploaded when you pick them, app icons and album art only if you turn on *Allow image uploads*.
- No `QUERY_ALL_PACKAGES`. Zrpc only sees apps you can launch.
- No `addJavascriptInterface` in the login WebView, and remote WebView debugging is off.

## Known limits

Zrpc can't protect you from everything:

- **Root, or malware with root**: it can hook into the app and read the token from memory while Zrpc is running. Keystore encryption protects what's saved on your phone, but it can't help if Android itself is compromised.
- **Discord's side**: the token has to be sent to Discord, that's how it works. If it ever leaks some other way, **change your Discord password**. That kills every existing token.
- **No certificate pinning**: Discord changes its certificates through its CDN, so pinning would break the app. Certificates you added yourself aren't trusted though, which blocks the usual "install this certificate" trick.
- **Phones without a screen lock**: there's nothing to check before showing or copying the token. The app warns you about this.
- **Self-botting**: using a user token on the gateway is against Discord's Terms. That puts your account at risk, but it doesn't leak your token.

## Reporting a vulnerability

Please open a private security advisory on this repo (Security › Advisories › Report a vulnerability) instead of a public issue. And **never** put a real token in a report.
