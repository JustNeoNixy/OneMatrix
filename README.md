# Matrix Chat

Matrix Chat lets you read and write [Matrix](https://matrix.org) messages from inside Minecraft. Every room and DM can be its own tab in [Chatting](https://modrinth.com/mod/chatting), so you can talk to your friends without leaving the game.

This is an early version, so expect some bugs.

### Chat tabs

Open a room or a DM as a Chatting tab, and anything you type while that tab is selected goes to it.

- Tabs for new DMs can open on their own when someone messages you
- Unread messages show as a number on the tab, like `@friend (3)`
- An `MX` tab shows every Matrix message in one place, and typing there replies to the last room that wrote to you
- Open tabs are remembered when you restart the game
- It works on every server and in singleplayer, not just Hypixel (see [Chatting tabs](#chatting-tabs))

### Encryption

Encrypted rooms work. After you log in, the new "Minecraft (Matrix Chat)" device has to be verified once, and there are two ways to do that:

- **From another device:** accept the request in Element, then click `[They match]` in the Minecraft chat when both devices show the same emojis or numbers
- **With your recovery key:** paste it into the settings and press Verify

### Commands

| Command | What it does |
| --- | --- |
| `/mx rooms` | List your DMs and rooms, with buttons to open them |
| `/mx open <room or @user:server>` | Open a room or DM as a tab |
| `/mx close <room>` | Close its tab |
| `/mx me <room> <action>` | Send an emote |
| `/mx verify` | Verify this login from another device |
| `/mx status` | Show who you're logged in as |
| `/mx logout` | Log out and delete the local Matrix data |

Commands only run on your computer, they are never sent to the server you're playing on.

## Getting started

1. Install Matrix Chat together with [Chatting](https://modrinth.com/mod/chatting), [OneConfig](https://modrinth.com/mod/oneconfig), [Fabric API](https://modrinth.com/mod/fabric-api) and [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin) (1.14.4 or newer; older ones ship an older kotlinx-serialization and login fails with a NoClassDefFoundError).
2. Press Right Shift to open OneConfig and go to Matrix Chat > Account.
3. Type your Matrix ID (like `@you:matrix.org`) and your password, then press Log in. Your homeserver is found from the ID. If that fails, fill in the Homeserver URL field.
4. Verify the device (see [Encryption](#encryption)) if you want to use encrypted rooms.
5. Type `/mx rooms` and click `open` next to a room.

Your password and recovery key are cleared from the settings as soon as they have been used. Keys and message cache are stored in `matrixchat-data` inside your game folder, so don't share that folder.

Only password login works for now. Servers that require "Sign in with browser" aren't supported yet.

## Chatting tabs

Chatting only shows its tabs on Hypixel by default. If a tab doesn't show up, run `/mx fixtabs` (or click the `[fix]` button Matrix Chat puts in the chat) to turn that restriction off.

## Supported versions

- Minecraft 1.21.1, 1.21.11, 26.1–26.3, and 26.4 on Fabric.

1.8.9 isn't supported, the Matrix library needs a newer Java than that version runs on.

## Building

You need a JDK (Gradle downloads the right one if it can) and internet access.

1. Download the [Chatting](https://modrinth.com/mod/chatting) jar for each version you want to build and put it in `libs/`, named `chatting-<version>+<minecraft version>.jar` (see `libs/README.md`). It is only used to compile against.
2. Build a version:

```
./gradlew :26.4:buildAndCollect
```

The jar ends up in `build/libs/<mod version>/`. Use `:1.21.1`, `:1.21.11`, `:26.1`, `:26.2` or `:26.3` for the other versions, and `./gradlew :26.4:runClient` to start the game from the project.

The Fabric API and Fabric Language Kotlin versions are looked up from Fabric's maven when you build. You can set them yourself with `deps.fabric_api` and `deps.fabric_kotlin` in `stonecutter.properties.toml`.

The code is shared between versions with [Stonecutter](https://stonecutter.kikugie.dev) comments, the same way Chatting does it.

## Support

Open an issue on GitHub if something doesn't work.

## Experimental: Matrix window and notifications

This branch adds a client window (`/mx gui`, or the keybind in the settings) with a room list and
timeline, built on OneConfig's Compose UI, plus pop-up notifications for new messages
(Settings > Notifications: off, DMs only, or everything). Clicking a pop-up opens the window.

About the Social menu in OneClient: that menu is PolyPlus, which talks to Polyfrost's own servers and
has no API for other mods to add to it, so Matrix lives in its own window instead. Notifications use the
same OneConfig toasts PolyPlus uses, so they look the same.

## Downloads

Every push builds one jar per Minecraft version through GitHub Actions. Open the run in the
Actions tab and grab the artifact for your version. Pushing a tag like `v0.2.0` also attaches
all the jars to a GitHub release.
