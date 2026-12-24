# Lumi

Lumi is a free, open source Android app that posts videos to your WhatsApp status without losing quality, up to 4K at 120 fps.

**[Download the app](https://github.com/simpletoolsco/lumi/releases/latest)** · [Website](https://simpletoolsco.github.io/lumi/) · [How to post a WhatsApp status without losing quality](https://simpletoolsco.github.io/lumi/whatsapp-status-without-losing-quality/)

![Lumi on Android, picking the quality for a WhatsApp status and trimming a video](https://simpletoolsco.github.io/lumi/img/share.png)

WhatsApp normally squeezes status videos down to 720p. Lumi links to your account as a linked device, the same way WhatsApp Web does, and uploads the video itself, so WhatsApp doesn't squeeze it.

> **Read this first.** Lumi is not made by WhatsApp or Meta, and it isn't an official way to use WhatsApp. Linking any unofficial app carries a risk: WhatsApp can log it out, limit your account or ban it. It can also stop working any day if WhatsApp changes something. Use it at your own risk.

## What it does

* Posts videos straight to your status, or sends them to your own chat so you can forward them yourself
* Trims, crops, rotates and mutes, and splits long videos into parts
* Lets you pick 720p, 1080p, 2K, 4K or the original file
* Follows your WhatsApp status privacy
* Deletes statuses you posted with it
* English, Malay and Indonesian

There are no ads, accounts or tracking. It allows up to 15 posts an hour, to keep your account inside normal use.

## How it works

| Folder | What's in it |
| :--- | :--- |
| `app/` | The Android app, in Kotlin with Jetpack Compose. Video editing uses Media3 |
| `engine/` | A small Node.js program that links to WhatsApp with [Baileys](https://github.com/WhiskeySockets/Baileys) and uploads the video |
| `tools/` | Scripts that patch Baileys, pack the engine and collect the license texts |

The app runs its own copy of Node.js on the phone. There is no Lumi server in between. Your WhatsApp login stays on the phone, encrypted with a key that Android's Keystore protects.

Besides WhatsApp, the app only contacts GitHub, for two small files. Lumi sends nothing about you with them, but like any website, GitHub can see your IP address.

* `simpletoolsco.github.io/lumi/status.json`, a pause switch. If WhatsApp changes something that could put accounts at risk, posting can be paused in every copy until it's safe
* A file in the Baileys project on `raw.githubusercontent.com`, to look up the current WhatsApp Web version

The official app also checks `github.com/simpletoolsco/lumi` for updates. A copy you build yourself never does, and it doesn't ask for permission to install apps.

## Build it

You need Android Studio (JDK 17 or newer, Android SDK 36), Node.js and Python 3. It runs on 64 bit ARM phones with Android 8 or newer.

```
cd engine
npm ci --ignore-scripts
cd ..
python -I tools/pack_engine.py engine app/src/main/assets/engine.zip
./gradlew :app:assembleDebug
```

The app ends up in `app/build/outputs/apk/debug/`. Run the pack step again whenever you change something in `engine/`.

There are two checks. They use made up people and a made up login, and post nothing:

```
node tools/test_audience.mjs    # who a status would go to
node tools/test_vault.mjs       # that the saved login is encrypted and still works
```

A copy you build yourself doesn't update itself. To get a newer version, get the new source and build it again. It also has a different signature from the official app, so one can't be installed over the other.

## Making your own version

Please change these before you share it:

* The app name and icon, so people don't mix it up with Lumi
* `applicationId` in `app/build.gradle.kts`
* The pause address in `Pause.kt`, or your copy follows our pause switch
* The support email and links in `Ui.kt` and `app/src/main/assets/faq*.json`

## The files in jniLibs

These are Node.js 24.24.0 and the libraries it needs, taken from [Termux](https://github.com/termux/termux-packages) packages. `tools/patch_elf_names.py` renames them so Android will install them. Nothing else in them is changed.

## License

Lumi is free software under the [GNU General Public License, version 3](LICENSE). You can use, change and share it. If you share your own version, you have to share its source code under the same license.

The parts made by others keep their own licenses. Their full texts are in `app/src/main/assets/licenses/notices.json` and on [the website](https://simpletoolsco.github.io/lumi/licenses/).

Found a security problem? Please email crisp.status.app@gmail.com first, so it can be fixed before it's public.

Made by Pocketlight. WhatsApp is a trademark of its owner. Lumi is not connected to WhatsApp or Meta.
