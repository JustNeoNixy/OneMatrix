# OneMatrix

Matrix addon for the OneClient Social tab, with end-to-end encryption. Read and write [Matrix](https://matrix.org) messages from inside Minecraft. OneMatrix adds a Matrix tab to OneClient's Social window (in game and on the main menu), and, if you use [Chatting](https://modrinth.com/mod/chatting), lets you open rooms and DMs as chat tabs.

It's still early, so expect some bugs.

## What it does

- A **Matrix** tab next to Chats / Friends / Groups in the in-game Social window, and a Matrix chip in the main menu's Messages panel
- Room list with avatars, last message and unread counts; favorite rooms stay at the top
- Images and avatars show up in the chat. Send images with the Screenshot button (newest file from your screenshots folder) or Paste image (clipboard)
- Encrypted rooms work (see below)
- Pop-up notifications for new messages (OneMatrix settings: off, DMs only, everything)
- Optional Chatting tabs for rooms and DMs, with unread counts and an `MX` tab with everything in one place
- Works on any server and in singleplayer

Messages sent from the game carry an invisible tag so other clients can tell they came from OneMatrix.

## Setup

1. Install OneMatrix with [OneConfig](https://modrinth.com/mod/oneconfig), [Fabric API](https://modrinth.com/mod/fabric-api), [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin) (1.14.4 or newer, older ones break login) and [Chatting](https://modrinth.com/mod/chatting). The Social tab needs OneClient (PolyPlus).
2. Press Right Shift, open OneMatrix > Account, enter your Matrix ID (`@you:matrix.org`) and password, and press Log in. The homeserver is found from the ID; if that fails, fill in Homeserver URL.
3. Verify the new "Minecraft (OneMatrix)" device if you want encrypted rooms.
4. Open the Social window and pick Matrix.

Your password and recovery key are wiped from the settings once used. Keys and the message cache live in `onematrix-data` in your game folder. Don't share that folder.

Only password login works for now. Servers that want "Sign in with browser" aren't supported.

## Verifying the device

- **From another device:** accept the request in Element, then click `[They match]` in the chat when both show the same emojis
- **Recovery key:** paste it into the settings and press Verify

## Commands

They only run on your computer and are never sent to the server.

| Command | |
| --- | --- |
| `/mx verify` | Start verification from another device |
| `/mx status` | Who you're logged in as |
| `/mx logout` | Log out and delete local Matrix data |
| `/mx fixtabs` | Let Chatting show tabs outside Hypixel |
| `/mx me <room> <action>` | Send an emote |

## Versions

Minecraft 1.21.1, 1.21.11 and 26.1 to 26.4 on Fabric. 1.8.9 is out: the Matrix library needs a newer Java.

## Building

1. Put the [Chatting](https://modrinth.com/mod/chatting) jar for each version you build in `libs/` (see `libs/README.md`). It's only used to compile.
2. `./gradlew :26.4:buildAndCollect` (also `:1.21.1`, `:1.21.11`, `:26.1`, `:26.2`, `:26.3`). The jar lands in `build/libs/<version>/`. `./gradlew :26.4:runClient` starts the game.

Versions are handled with [Stonecutter](https://stonecutter.kikugie.dev) comments, like Chatting does.

## Downloads

Builds for every version are on the [nightly release](https://github.com/JustNeoNixy/OneMatrix/releases/tag/nightly). Tags like `v0.2.0` get their own release.

## Issues

Open an issue on GitHub.
