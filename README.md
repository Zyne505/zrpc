<p align="center"><img src="docs/logo.png" width="128" alt="Zrpc logo"></p>

# Zrpc

A custom Discord Rich Presence app for Android. It's written in Kotlin with Jetpack Compose and Material 3, and it's built around **keeping your Discord token safe**.

Not affiliated with Discord.

> **Warning**
> Zrpc connects to the Discord gateway with your **user token**, and Discord's Terms of Service count that as self-botting. People rarely get in trouble for only setting a presence, but it can happen, so use it at your own risk.

## Features

| Mode | What it does |
| --- | --- |
| **Custom RPC** | Make your own from scratch. Set the name, details, state and activity type (Playing / Streaming / Listening / Watching / Competing), a large and a small image with hover text, up to two buttons, elapsed time or a countdown, a start time, party size, what the member list shows, and a separate Application ID for each config if you want. You get a live preview while you edit, 32 built-in presets, and you can save, load, import and export your configs as JSON. |
| **App Detection** | Shows the app you're using right now, with its icon and how long you've been in it. You pick which apps are allowed to show up. |
| **Media RPC** | Shows what's playing (title, artist, album, progress) from any player, with album art if you turn it on. Video apps show as "Watching". |
| **Console RPC** | Pretend you're on a PlayStation, Xbox, Switch, Steam Deck and more. You can add cover art, and it remembers your recent games. |
| **Experimental RPC** | Mixes your apps and media using your own templates (`{app}` `{title}` `{artist}` `{album}`). |

There's also:

- Material You theming
- a status picker (Online / Idle / DND / Invisible)
- a device type picker (mobile / desktop / web)
- images from a link or from your gallery
- in-app logs and crash reports

It keeps running with the screen off, and when the connection drops it reconnects and picks the session back up.

## Token protections

Anyone who has your token can use your account, so this is the part I care about most. Here's what could go wrong, and what Zrpc does about it.

| What could go wrong | What Zrpc does |
| --- | --- |
| Someone reads the token from storage (root, backup, copied files) | It's encrypted with **AES-256-GCM**, using an **Android Keystore** key that can't be exported (StrongBox if your phone has it). The plain token never touches the disk. If decrypting fails, the vault is wiped instead of guessing. |
| It ends up in a backup or moves to a new phone | `allowBackup=false`, plus `dataExtractionRules` that exclude everything. Neither the encrypted token nor the key leaves your phone. |
| It gets sent to the wrong server | There are two separate HTTP clients. The one with your token **refuses any host that isn't Discord** and **doesn't follow redirects**. The other one (image hosts, Play Store icons) strips `Authorization` and blocks any URL with the token in it. Gateway URLs have to be `wss://*.discord.gg`, even the `resume_gateway_url` that Discord sends. |
| Someone sits in the middle with a proxy certificate | HTTPS only, and **certificates you installed yourself aren't trusted**. |
| It shows up in logs or crash reports | Every log line is cleaned first: your exact token, anything shaped like a token, and `Authorization` / `"token"` fields. IDENTIFY and RESUME frames are never logged. Release builds also strip `Log.v/d/i` with R8. |
| The login page leaves something behind | You log in through a locked-down WebView (Discord pages only, no JS bridge, no file access). Right after you sign in, cookies, localStorage, IndexedDB, cache and form data are all wiped. |
| Someone looks over your shoulder, or something records your screen | `FLAG_SECURE` on the login and profile screens, or everywhere if you turn that on. The token is masked, **you need your fingerprint or PIN to show or copy it**, and it hides again after 20 seconds. |
| Another app reads your clipboard | A copied token is marked as sensitive, so Android 13+ hides it from clipboard previews. It's cleared after 30 seconds. |
| Someone picks up your unlocked phone | There's an optional **app lock** (fingerprint, face or PIN). It locks again after 30 seconds in the background, and you have to unlock to turn it on or off. |
| The token is old or was reset | If Discord rejects it (close code 4004), it's wiped right away and you're asked to log in again. It doesn't sit there retrying forever. |
| Someone sends you a shady config file | Zrpc won't import anything with something token-shaped inside. Configs never contain secrets. |
| A token gets committed to this repo by accident | CI runs `scripts/check-no-tokens.sh` on every push and PR. |
| You log out | The presence stops, the encrypted token is deleted, **the Keystore key is destroyed**, and the WebView session and caches are wiped. |

There are unit tests for this in `app/src/test`. They cover:

- the vault: encryption, tampering and wiping
- the log cleaning
- the list of allowed hosts, including look-alike domains
- that **no request ever reaches** a server that isn't Discord's
- the gateway flow (IDENTIFY, READY, presence), and that the token never shows up in logs or presence frames
- what happens on a 4004

[SECURITY.md](SECURITY.md) has the full story, including what Zrpc can't protect you from.

## Getting started

1. Install the APK from [Releases](../../releases) (or grab the CI artifact). You need Android 8.0 or newer.
2. Log in with Discord inside the app, or paste a token.
3. Turn on what your mode needs. App Detection needs **Usage access**. Media RPC needs **Notification access**, and it only reads media sessions.
4. If your presence stops when the screen is off, set battery usage to *Unrestricted* (Settings › Background). *Keep CPU awake* helps on stubborn phones, but uses more battery.

Images work without any setup, because Zrpc comes with its own Discord application. If you'd rather use yours, make one at <https://discord.com/developers/applications> and paste its **Application ID** in Settings. The application's name doesn't matter, your presence uses the name you type.

### Images

- **A link** (`https://...`): goes through Discord's external-assets API on discord.com.
- **An asset name**: an image you uploaded to your own Discord application's Rich Presence art assets.
- **Gallery images, app icons and album art**: uploaded to a public image host so Discord can load them. That's atm.rip or qu.ax, with catbox.moe as the backup for gallery images.

Gallery images you pick are always uploaded. App icons and album art are only uploaded if you turn on *Allow image uploads*. App icons come from the Play Store by default, and those don't need an upload.

Uploads are **public**, so don't pick anything private. They never include your token.

## Building

You need JDK 17 and Android SDK 35.

```bash
./gradlew :app:testDebugUnitTest   # runs the unit tests
./gradlew :app:assembleDebug       # the APK ends up in app/build/outputs/apk/debug/
```

## Project layout

If you want to check the token stuff yourself, start in `security/`.

```
app/src/main/java/io/github/zrpc/
├── security/   TokenVault, TokenCipher (Keystore), TokenRedactor, TokenGuard (host allowlist),
│               AppLock (biometric), SecureScreen (FLAG_SECURE), WebSessionWiper, SensitiveClipboard
├── discord/    DiscordApi (REST), gateway/DiscordGateway (WebSocket), AssetResolver, ImageServices
├── rpc/        RpcService (foreground), RpcController, PresenceComposer, source/ (AppDetector, MediaWatcher)
├── data/       Settings (DataStore), RpcConfig + ActivityBuilder, ConfigRepository, StartTime, presets
├── log/        AppLog (redacted), CrashHandler
└── ui/         Compose screens: login, home, custom, apps, media, console, experimental,
                profile, logs, settings, about
```

## License

GPL-3.0, see [LICENSE](LICENSE).
