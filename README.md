# PC Hub

An Android app for your home PCs. Wake one, open its desktop and shut it down, all from your phone.

<p>
  <img src="docs/ready.png" width="240" alt="A PC that is on, with a large Connect button and Shut down below it">
  <img src="docs/off.png" width="240" alt="A PC that is off, with a large Wake button">
  <img src="docs/desktop.png" width="240" alt="A PC's desktop on the phone, with a pointer and buttons for the keyboard and closing">
</p>

*Ready to connect, switched off, and on the desktop. The PCs and the desktop here are made up.*

It replaces three separate things: a Wake-on-LAN app, a Remote Desktop app, and walking to the PC to turn it off. Nothing has to stay switched on at home, and there is no account or cloud service.

This is a personal project, built for one person's phone and PCs. The code is here to read, not to use: see [Licence](#licence).

## What it does

- **Shows which PCs are on.**
- **Wakes a PC** that has been fully shut down, over your home network.
- **Opens its desktop inside the app** with one tap. The screen works like a laptop trackpad, and the desktop takes the shape of your phone when you turn it.
- **Shuts it down** with one tap.
- **Locks with your fingerprint** every time you open it, or your phone's PIN.

It works on your home Wi-Fi only. Sound, and copy and paste, don't work yet.

> **Shut down is immediate and forced.** There is no "are you sure?", and unsaved work is lost.

## What you need

- A phone with Android 16 or later and an ARM processor, which nearly all have. It has been tested on one Pixel.
- Desktop PCs with Windows 10 or 11 **Pro**. Windows Home can't be opened with Remote Desktop.
- Remote Desktop turned on: in Windows, Settings > System > Remote Desktop.
- Wake-on-LAN turned on in the PC's BIOS. The name differs by maker, for example "Power On By PCI-E". A network cable is the safest choice.
- To build it: a Windows PC with Java 21, the Android SDK, and `adb`.

## Set it up

These steps are here for the owner and for reference. There is no ready-made download, as the PC setup file is made for one phone's key.

### 1. Put the app on your phone

Create `local.properties` in this folder with the path to your Android SDK, for example `sdk.dir=C:/Android/sdk`. Turn on USB debugging on the phone, connect it, then run:

```powershell
.\gradlew.bat assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk
```

The app is signed with your PC's own Android debug key, `.android\debug.keystore` in your user folder. Keep a copy somewhere private. Updates can only install over the app if they are signed with the same key.

### 2. Make the PC setup file

Open PC Hub once, so it makes its key. Then copy the public half of that key from the phone and build the setup file:

```powershell
mkdir local
adb pull /sdcard/Android/data/dev.pchub/files/phone.pub local/phone.pub
powershell -ExecutionPolicy RemoteSigned -File tools\build-setup.ps1
```

This makes one file, `setup\PC Hub setup.cmd`. **Don't give it to anyone else:** a PC that runs it lets your phone shut it down.

### 3. Set up each PC

1. Copy `PC Hub setup.cmd` to the PC and double-click it.
2. Approve the administrator prompt and wait for the QR code. If it says a restart is needed, restart.
3. In PC Hub, tap **+** and scan the code.
4. Give the PC a fixed address in your router, so the app can always find it.

Run the file again whenever you need the QR code again. It refuses to run on laptops and on PCs managed by a company or school.

## Use it

Pick a PC from the list at the bottom. The big button says **Wake** when the PC is off and **Connect** when it is ready. The first time you connect, type your Windows password. After that it is saved.

On the desktop:

| To | Do this |
| --- | --- |
| Move the pointer | Slide one finger |
| Click | Tap |
| Right-click | Tap with two fingers |
| Drag | Tap, then touch again straight away and slide |
| Scroll | Slide two fingers |
| Zoom | Pinch |
| Move around while zoomed in | Slide two fingers |
| Type | Tap the keyboard button. Esc, Tab, Ctrl, Alt, Win, the arrows and Del are above the keyboard |

To rename or remove a PC, tap its name at the top or hold its row in the list.

## If something doesn't work

- **The PC won't wake:** check the BIOS setting first, then try the network maker's own driver in place of Microsoft's. Some PCs never wake from a full shutdown.
- **Sign-in is refused:** use the password of your Microsoft account, not your Windows PIN. If you changed it recently, sign in at the PC once with the new one.
- **You reinstalled the app:** uninstalling destroys its key. Repeat steps 2 and 3 on every PC.

## How it keeps things safe

- The phone's SSH key is made in its secure hardware and never leaves it. On the PC it belongs to a limited account and can run one command: shut down.
- The PC's firewall accepts that connection from your home network only.
- Windows passwords are encrypted on the phone and unlocked by your fingerprint or PIN. They are never in the QR code.
- The QR code does hold the PC's name, addresses and Windows username, so don't post a photo of it.
- The app remembers each PC and warns you if a different one answers in its place.
- Never open Remote Desktop to the internet to use this away from home.

## Undo it

Run this on the PC, from the folder that holds the file:

```powershell
& ".\PC Hub setup.cmd" remove
```

It removes the SSH server, the account and the firewall rule. It doesn't turn Fast Startup back on or change the network adapter's settings back.

## How it's built

Kotlin and Jetpack Compose, with [FreeRDP](https://github.com/FreeRDP/FreeRDP) for the desktop.

| Folder | What's in it |
| --- | --- |
| `app` | The Android app |
| `docs` | The pictures above |
| `tools` | The PC setup, a wake test, and a viewer that shows the phone in a browser |
| `licenses` | [Other people's work used here](licenses/README.md) |

## Licence

All rights reserved. You may read this code on GitHub, but not use, copy, change or share it without written permission. The full notice is in [LICENSE](LICENSE). [Parts made by other people](licenses/README.md) keep their own licences.
