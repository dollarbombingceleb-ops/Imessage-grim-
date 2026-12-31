# Messages 0.4 (com.grimsystems.imessage)

An iPhone-style SMS app for Android. It is not connected to Apple's iMessage.

## Install on a phone
1. Download `Messages.apk` from the latest Release.
2. Open it and allow installs from your browser or file manager.
3. Open Messages and tap the banner to make it the default SMS app.
4. If Android blocks SMS access: Settings > Apps > Messages > menu > Allow restricted settings.

## Build with only a phone
Every change pushed to `main` is built by GitHub Actions. Open Releases for the APK.
To change one file, edit it on github.com in your browser and commit.

`Messages.apk` is the release build (signed with a debug key, not for an app store).
`Messages-debug.apk` is the debug build.

## Features
SMS send and receive with sent and delivery status, inbox with search, Edit mode, bulk delete,
pinned grid, contact info, block, hide alerts, custom photo, reactions and stars (this phone only),
reply quote, forward, copy, delete, message details, drafts, voice typing, confetti,
notifications with inline reply, app lock, light and dark, blur in conversations,
iPhone-style keyboard in the app and as an optional system keyboard.

## Not available, and why
- iMessage, typing indicators, read receipts: SMS has none, and Apple's network is closed.
- Editing or unsending a message: SMS cannot recall what was sent.
- Pictures, attachments, voice messages, group chats: need MMS, which is not written yet.
  **Incoming MMS is not saved.**
- FaceTime-style video: needs a calling service.
- Apple's SF font and icons: not licensed for this, so system font and original icons are used.
- Autocorrect, dual-SIM choice: not written yet.

## Testing
CI runs unit tests, then installs the release APK on an Android 14 emulator and saves screenshots
to the `screens` branch. It has not been tested on an itel City 100 or with a real carrier.
