# Messages (com.grimsystems.imessage), version 0.1

## Build status
**Not compiled and not run.** The authoring environment had no Android SDK.
The first GitHub Actions run is the first real compile, so expect to fix errors.

## Build the APK
1. Put these files (including `.github`) in a GitHub repository.
2. Open the Actions tab, then "Build APK".
3. Download the `Messages-apk` artifact and install it (debug-signed).

Or open the folder in Android Studio and run `assembleDebug`.

## Written (untested on a device)
SMS send/receive as default app, sent and delivery status, conversation list, search,
pin, delete, swipe, contacts, chat bubbles, copy/forward/delete, local-only reactions,
drafts, confetti, notifications with inline reply, light/dark, app lock,
iPhone-style keyboard with numbers, symbols and a small emoji page.

## Not written yet
- MMS (pictures, video, audio, group messages). **Incoming MMS is not saved**, so do not
  use this as your main SMS app.
- Attachments, camera, voice notes, media viewer
- Internet messaging, accounts, sync, typing indicators, read receipts (needs a server)
- Group chats
- Autocorrect and predictive text
- Balloons, invisible ink, other effects
- Message editing and multi-select (SMS cannot edit a sent message)
- True backdrop blur, separate in-app PIN, storage management
- Dual-SIM selection
