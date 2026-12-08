# Lyric-mining fork

A personal fork of [Revera](https://github.com/caruno-git/Revera) (itself a GPL-3.0 fork of
[Myspoti](https://github.com/kota-zo/myspoti) / [Orpheon](https://github.com/kota-zo/Orpheon)) that
mines Japanese words from synced lyrics into AnkiDroid, with song clips cut from the user's own
music files. It stays under the GPL-3.0; all upstream notices and credits are kept.

## Build identity (exception to the `app.revera.dev` rule)

The `app.revera.dev` rule in `AGENTS.md`/`CLAUDE.md` is for Revera's own releases. This fork
deliberately builds as **`app.revera.dev.mining`** ("Revera Mining") with the in-app updater
off (`UPDATE_BASE_URL` blank), so it installs beside Revera and is never replaced by Revera's
updates. Do not "fix" it back. `-PreveraUpstream` builds Revera's own identity again.

The switch is `miningFork` in `base/app/build.gradle.kts`. The Wear app is unchanged
(phone-only fork).

## Remotes

- `origin`: https://github.com/Akin-Selcuk/Revera (this fork)
- `upstream`: https://github.com/caruno-git/Revera (merge from `upstream/main`)

## Build and install

```
cd base
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:assembleDebug -Pabis=arm64-v8a
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
```

## Anki setup

Note type **Lapis Music** (Lapis's fields, template and styling, plus a hidden `RevSource` field
holding the card's source data as JSON), deck **Music Mining**. Cards without a clip carry the
tag `needs-audio`.

## Plan

0. Build Revera unchanged, with its own app id (done)
1. Tap the current lyric line to send it to Hoshi Reader (`hoshi://search?text=`)
2. Built-in dictionary popup (hoshidicts, GPL-3.0) and text cards, in a `:mining` module
3. Match the user's files to Spotify tracks; play them inside mixes as the first audio source
4. Song clips (AAC) on cards, cut only from the user's own files
5. Add audio to earlier cards later, and a "Missing audio" screen

Mining code lives in its own module where possible, so merges from upstream stay easy.
