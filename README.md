<p align="center"><img src="docs/logo.png" width="128" alt="Zrpc logo"></p>

# Zrpc

Zrpc puts whatever you want on your Discord profile, straight from your Android phone. The song you're playing, the app you're in, a game on a console you don't own, or something you made up.

Apps like this need your Discord token, and whoever has your token has your account. So keeping it safe is a big part of what Zrpc does. More on that [below](#what-happens-to-your-token).

> **Read this first**
> Zrpc connects to Discord with your **user token**, and Discord's Terms of Service count that as self-botting. People rarely get in trouble for only setting a presence, but it can happen. Use it at your own risk.

Zrpc isn't made by Discord or connected to them in any way.

## What it can do

- **Custom RPC**: write your own. Name, details, pictures, two buttons, a timer or countdown, party size. You see a preview while you edit, and there are 32 presets if you don't want to start from nothing. You can save your setups and share them as JSON.
- **App Detection**: shows the app you're using right now. You pick which apps are allowed to show up.
- **Media RPC**: shows what you're listening to, with the artist, the progress and the album cover if you want it. Works with any player. Video apps show as "Watching".
- **Console RPC**: say you're on a PlayStation, Xbox, Switch or Steam Deck. Nobody has to know.
- **Experimental RPC**: mixes apps and media using your own text, like `{title} by {artist}`. You can also use `{app}` and `{album}`.

You can pick a start time too. If it already passed, the timer counts from there. If it's later today, Zrpc waits and starts on its own.

It keeps going with the screen off and reconnects when your internet drops. You can also set your status (online, idle, do not disturb, invisible) and which device Discord shows.

## Setting it up

1. Get the APK from [Releases](../../releases) and install it. You need Android 8.0 or newer.
2. Log in with Discord inside the app, or paste your token.
3. Pick a mode and turn it on.

Some modes need a permission first:

- App Detection needs **Usage access**.
- Media RPC needs **Notification access**. Zrpc only uses it to see what's playing.

**Does it stop when the screen turns off?** Set Zrpc's battery usage to *Unrestricted*, or turn on *Keep CPU awake* in Settings.

### Pictures

Pictures work without any setup. You can paste a link or pick one from your gallery.

Discord can only show pictures that are online, so anything from your gallery gets uploaded to a public image host (atm.rip or qu.ax, with catbox.moe as a backup). **Anyone with the link can see it, so don't use anything private.** App icons and album covers are only uploaded if you turn on *Allow image uploads*. Your token is never part of an upload.

If you have your own Discord application, you can put its ID in Settings and use the pictures you uploaded there by name.

## What happens to your token

- It's encrypted on your phone, and the key can't be copied off it.
- It only ever goes to Discord. The app blocks it from being sent anywhere else.
- It stays out of logs, crash reports and backups.
- You need your fingerprint or PIN to see it or copy it, if your phone has a screen lock. A copied token is cleared from the clipboard after 30 seconds.
- Logging out deletes it, along with the key.

There's an app lock too, if other people use your phone.

It isn't magic. If your phone is rooted and something bad is running on it, no app can fully protect you. [SECURITY.md](SECURITY.md) explains how it all works and where it stops.

## Building it yourself

You need JDK 17 and Android SDK 35.

```bash
./gradlew :app:testDebugUnitTest   # run the tests
./gradlew :app:assembleDebug       # the APK ends up in app/build/outputs/apk/debug/
```

It's Kotlin with Jetpack Compose. If you want to look around, everything is in `app/src/main/java/io/github/zrpc/`:

- `security/` is everything that touches the token. Start here if you want to check my work.
- `discord/` talks to Discord and uploads pictures
- `rpc/` runs in the background and decides what to show
- `data/` has settings, saved setups and presets
- `log/` has the logs and crash reports
- `ui/` has the screens

Found a bug? [Open an issue](../../issues) and tell me what happened. The Logs screen in the app helps a lot.

## License

GPL-3.0, see [LICENSE](LICENSE).
