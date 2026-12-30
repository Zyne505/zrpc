# Security

Your Discord token is basically your password. Anyone who has it can use your account. This page explains what Zrpc does with it, and what it can't protect you from.

## Where your token goes

**Into the app.** You log in with Discord inside Zrpc, or paste the token yourself. If you log in, Zrpc reads the token from the page once. Either way it asks Discord if the token works before saving it.

**On your phone.** It's encrypted with AES-256-GCM. The key is in the Android Keystore, in secure hardware if your phone has it, and it can't be taken out. If decrypting ever fails, Zrpc deletes the saved token instead of guessing.

**Out of the app.** It only goes to two places:

- `https://discord.com/api/...` for your profile and pictures
- Discord's gateway (`wss://gateway.discord.gg`, or another `*.discord.gg` address if Discord sends one for reconnecting)

That's a rule in the code (`security/TokenGuard.kt`), and there are tests for it.

## How it's protected

- **Wrong server.** Zrpc has two separate network clients. The one with your token refuses every site that isn't Discord and doesn't follow redirects. The other one never gets the token, and blocks any link that has it inside.
- **Someone listening in.** HTTPS only, and certificates you installed yourself aren't trusted. That stops the "just install this certificate" trick.
- **Backups.** Turned off completely, so neither the token nor the key leaves your phone that way.
- **Logs and crash reports.** Everything is cleaned before it's written. Your token, anything that looks like a token, and login headers are all removed.
- **The login page.** It only opens Discord pages, and it can't reach your files or the app's code. Cookies and everything else it saved are wiped right after you sign in.
- **Screenshots.** Blocked on the login and profile screens. You can turn that on for the whole app.
- **Showing or copying the token.** Needs your fingerprint or PIN if your phone has a screen lock. It hides again after 20 seconds, and a copied token is cleared from the clipboard after 30.
- **Someone picking up your phone.** There's an optional app lock. It locks again after 30 seconds in the background.
- **Old tokens.** If Discord says the token is no longer valid, Zrpc deletes it and asks you to log in again.
- **Shared setups.** Zrpc won't import a file that has something token-shaped in it.
- **Logging out.** Stops the presence, deletes the token, destroys the key and clears the login page's data.
- **This repo.** Every push is scanned in case a token gets committed by accident.

## Things Zrpc doesn't do

- No analytics or tracking. Crash reports stay on your phone unless you share them.
- I don't run a server, so nothing gets sent to me.
- It can't see every app on your phone, only the ones you can open from the home screen.
- Pictures go to a public image host (atm.rip, qu.ax or catbox.moe) without any account info. Gallery pictures are uploaded when you pick them. App icons and album covers only if you turn on *Allow image uploads*.

## What it can't protect you from

- **A rooted phone with malware on it.** Something with root can read the token from memory while Zrpc is running. Encryption doesn't help there.
- **Your token leaking somewhere else.** If that happens, **change your Discord password**. That kills every old token.
- **A phone with no screen lock.** There's nothing to check before showing the token. Zrpc warns you about it.
- **Discord's rules.** Using a user token like this is against their Terms. That's a risk to your account, even if your token never leaks.

Zrpc also doesn't pin Discord's certificates. Discord changes them, and the app would stop working every time.

## Found a problem?

Please don't post it as a public issue. Go to Security › Advisories › Report a vulnerability on this repo, and only I will see it. **Never put a real token in a report.**
