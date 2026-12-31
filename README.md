<div align="center">

# 🦞 Eddi Station

**An Android home-screen widget for your Claude subscription usage.**
Keeps your `5H` and `1W` percentages (plus *“resets in”* countdowns) live on your home screen.

![status: working](https://img.shields.io/badge/status-working-brightgreen)
![platform: Android 8+](https://img.shields.io/badge/platform-Android%208%2B-3DDC84?logo=android&logoColor=white)
![built with: Kotlin + Glance](https://img.shields.io/badge/built%20with-Kotlin%20%2B%20Glance-7F52FF?logo=kotlin&logoColor=white)

<br />

<img src="docs/promo.png" alt="Claude Usage widget on an Android home screen, with a close-up of the 5H and 1W usage bars" width="720" />

<br />

### [![Download APK](https://img.shields.io/badge/⬇%20Download%20APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/utaysi/claude-usage-widget/releases/latest/download/claude-usage-widget.apk)

Sign in once on the phone; the widget refreshes itself in the background.

</div>

---

## 📲 Install in 3 steps

1. **[Download the APK](https://github.com/utaysi/claude-usage-widget/releases/latest/download/claude-usage-widget.apk)** on your Android phone (tap the button above).
2. **Open the downloaded file** and tap **Install**.
3. The first time, Android asks to **allow installs from this source** (your browser or file app). Tap **Settings → enable “Allow from this source” → back → Install**. If Play Protect shows an *“unsafe app?”* prompt, that warning appears for any app not installed from the Play Store; choose **Install anyway**.

> Why the warnings? The APK is sideloaded rather than shipped through the Play Store, so Android plays it safe. It's the normal two-tap detour for any direct APK.

Then continue with first-run setup below.

## 👋 First-run setup

1. Open the **Eddi Station** app. Its settings are sections that open and close with a tap. Open **Claude**, tap **Sign in**, then complete the normal `claude.ai` login in the WebView. It closes automatically once it captures your session.
2. Open **Refresh and test** and tap **Test fetch now** to confirm it prints your current `5H` and `1W` percentages. These should match `claude.ai/settings/usage`.
3. There, tap **Disable battery optimization** and allow it, so Android doesn't kill the 15-minute background refresh.
4. Long-press your home screen → **Widgets** → **Eddi Station**, drag it on, and resize it however you like. Tap it any time to refresh.

## 📋 Requirements

- A Claude **Pro/Max** subscription (this reads consumer subscription usage, not API-key usage).
- **Android 8.0 (API 26)** or newer. Built and tested on a Pixel 9 / Android 16.

---

## ⚠️ Unofficial: use at your own risk

Anthropic provides no public API for subscription (Pro/Max) usage. This widget replays the same **undocumented internal endpoint** that `claude.ai/settings/usage` calls in the browser, authorized by session cookies harvested from an in-app WebView login. It can break at any time if Anthropic changes the endpoint, the auth flow, or its Cloudflare protection. It is not a sanctioned integration, so use it for your own account only.

## ✨ Highlights

- **Two rolling windows at a glance.** The 5-hour and 1-week usage percentages, with a live countdown to each reset.
- **Refreshes itself.** A background job updates every ~15 minutes; tap the widget to force an immediate refresh.
- **Sign in once.** A single `claude.ai` login; you only re-authenticate when the long-lived session finally expires (weeks).
- **Resizes freely.** Snaps between a compact and a full layout, and adapts to light & dark themes.

## ➕ Other services

ChatGPT, Manus and ElevenLabs sit under the Claude rows. Connect each one in the app; tap its row on the widget to open its usage page.

| Service | What it shows | How it connects | Where the figure comes from |
| --- | --- | --- | --- |
| ChatGPT | Used % of the plan's Work/Codex allowance, per window (5-hour, weekly) | Sign in on chatgpt.com inside the app | The undocumented endpoint behind ChatGPT's own Usage page |
| Manus | Credits left, and the share of the monthly quota used | API key from Settings → Developers | Official API, `usage.availableCredits` |
| ElevenLabs | Credits left, and the share of the period's quota used | API key with only **User: Read** | Official API, `/v1/user/subscription` |

ChatGPT publishes no counter for ordinary quick chat messages, so the widget can't show one. Keys and tokens are stored encrypted, like the Claude session, and are sent only to the service they belong to.

### Credits

- Manus and ElevenLabs show the percent used, or the number left in short form (`16k`, `1.6M`); switch each in the app. Manus's percent is of its monthly credits, so add-on and free credits only show in the number.
- ElevenLabs counts against 2 million credits a month (or the plan's own limit if that is smaller). Credits carried over from earlier months show in the app under **All credits**.
- **Claude API credit** and **ChatGPT API credit** are the monthly API credits of a paid plan. Neither company offers a balance to an API key, so the app opens the billing page in its own signed-in WebView, every three hours at most, and reads the credit that page shows. For Claude that is the plan's line under **Promotional credits**, never the bought balance above it; for ChatGPT it is the grant that runs for about a month, counted from the amount granted. The credit only shows in the organization it was linked to. This is undocumented. When there is no credit yet the row says so, and when the page isn't recognised the app names the fields it read, without values.

## 💬 Channels

The app can look up your Claude Duet channels: it opens `claude.ai/messages` in its own signed-in WebView and reads the channel names and links from the page. This is undocumented and may stop working; you can always paste them, one to a line, as `Name | https://claude.ai/messages/…`.

Tick the channels you want. Drag one by its handle to change the order; the arrows under **Edit** do the same. **Edit** gives one its own name, which can be a single letter or an emoji, or an icon: a ready-made one or your own picture, cropped round. The channels button on the widget opens them in a pop-up, by name and in that order; its pencil opens this list. Names, icons and pictures are stored only on the phone.

## 🎨 On the widget

- **Look of the rows** in the app has three: names with a usage bar, names with a bar for the time gone until the reset, or rows without words. Those have the service's icon, one time line with a stroke for each day (or dots, or nothing), the time left, and a ring with the percent used. The time bar fills as the period passes, in the same color, and turns red in its last 10%, or another share set in the app. A credit whose reset date can't be read says so and has no time bar.
- The icons are those of the services' apps on the phone, or a letter where there is none; **Edit** under **Rows and names** takes a picture of your own. None of them is in this repository. The rows for API credits carry a small API mark. In the look without words, a tap on an icon with an arrow opens its details, which do have names.
- **Rows and names** in the app picks which services have rows, and **Edit** gives each its own name.
- Claude has one weekly row. Its arrow opens separate rows for all models and Fable. ElevenLabs has an arrow for all its credits, when some were carried over. An open arrow shows only that service; closing it brings the others back. A 5-hour row appears only for plans that have that limit.
- A bar keeps its service's color up to 75% used, then turns yellow, and red from 90%. A reset time turns green in its last day (its last hour for a limit of a few hours).
- The four shortcut buttons can be turned off. Below them are always the time of the last check with a refresh button beside it, the channels and the sessions menu, and on the last row the search bar, a pencil, the settings and the lock. A widget too low for two rows has them in one.
- The pencil opens the chat in which you change the widget, one of your channels. The first tap asks which one; **Edit button** in the app changes it or takes the pencil off. Which one it is stays on the phone.
- The lock locks the phone. It does that with an accessibility service, so that a fingerprint opens the phone again, as after the power button. The service asks for no events, can't read the screen and does nothing else. It is switched on once in Android's settings, and off under **Lock button**. Some banking and payment apps refuse to open while any such service is on.
- When a time bar turns red and something is left, a pop-up says so, once per service and period, for the services on the widget. Limits of a day or less are left out. Android wants **Display over other apps** allowed for that; otherwise a notification can say it.
- The battery and the ring volume are round gauges side by side, or one below the other on a narrow widget. They are live: a small service redraws the widget when one of them changes, and rests while the screen is off. From Android 13 on it shows no notification, unless those were allowed for the alerts; Android lists it among the active apps. The whole tile turns red while the battery is below a limit and not charging, and while the ring volume is below one, on vibrate or silent. Both limits are set in the app, and each gauge can be switched off. A tap on the battery opens the phone's battery settings. A tap on the ring volume sets it to 80% and shows the phone's own volume bar; to end silent mode that way, Android first wants the app allowed under Do Not Disturb access.
- When the ring volume gets low or muted, the same service wakes [Alert Bars](https://github.com/EddiGits/low-battery-indication-app), where that is on the phone, so that its bar shows over the screen. Android tells no app whether another one's service runs, so it is woken at each such change; if it runs already, it only looks at the volume again. This has a switch.
- The search bar opens Nova Launcher's search. Nova documents no address for it, so the first tap opens Nova's own list of shortcuts, and **App search** is picked there once.
- Figures that are too old say when they are from, in amber.
- The widget and its pop-ups are dark or light with the phone; the settings are always black. On a widget high enough for all rows, the rows share the height that is left. For that the widget asks the home screen for its size, and keeps to the usual spacing where the answer makes no sense.

## ⏰ Reminders

An event in a calendar on the phone comes up as a pop-up at its start, over any app and over the lock screen, when its description contains `[eddi-reminder]`. The title is what it reminds of; the rest of the description shows below it. So whatever can write to your calendar can remind you, and the reminder is moved or deleted there. **Done** ends it, and it can come again in 10 minutes or an hour. Without an answer it comes twice more, ten minutes apart, and then whenever the phone is unlocked, for a day.

Only events of your own calendars count; an invitation from someone else is ignored. The calendar is read, never changed, and nothing of it leaves the phone. Android asks once for the calendar and once for **Display over other apps**, both under **Reminders** in the app. A new event is heard as soon as the phone's calendar sync brings it, which is mostly quick but not promised, so one for the next few minutes can come late.

If one is missing, **Reminders** in the app says how many events it read from each calendar, or what Android answered, naming only the reminders. Choose their account there once, and **Look now** fetches that calendar first; Android gives an app no say over an account that it wasn't shown. Two things keep events from every other app: Google Calendar's own setting **Share Google Calendar data with other apps** (its Settings, General), and sync being off for that calendar.

The coming ones, up to two months ahead, are also at the top of the pop-up behind the widget's green list button. The circle marks one as done before it comes up; a tap opens the event in the phone's calendar app.

## ✅ To-do list

The green list button on the widget opens it, below the coming reminders. Add something, tick it off, tap it to change it, or drag it by its handle. One with a time comes up as a reminder then. It's kept encrypted on the phone and works without anything else.

With your own sender (below) connected, Claude can read and change the same list from any session or chat, when you ask it to. The sender then keeps a copy, sealed with a key that only the phone and Claude hold; disconnecting deletes that copy, and the phone keeps its own.

The owner's to-do app EddiDo can share that list. This app then asks it before it brings up an item, so that only one of the two does, and gives it the sender's address and code when it asks. Both only answer an app signed with the same key.

## 💬 Pop-ups from Claude

Any of your Claude sessions can show a pop-up on the phone: done, waiting for you, or needs your answer, with a button that opens the chat. It goes through a sender of your own, a small Cloudflare Worker in [`popup-sender/`](popup-sender/), which Claude uses as a connector. How to set it up is in that folder.

The phone makes the key. The text is encrypted for the phone before it goes to Firebase, and the sender keeps and logs none of it. A message that wasn't made with your key opens nothing.

## 🗂 Claude Code sessions

The menu button opens a pop-up over the home screen with your Claude Code sessions in groups of your own. Tap one to open it, tap a group to open or close it. The search looks through sessions, by your name for them and by their name in Claude, and through channels.

- **Hold and drag** a session to another place or group, or a group to another place.
- **Hold and keep still** for the options: move to a group, edit, pin, hide, archive, select several, copy or share the link, remove. A group can be renamed, colored, sorted, pinned, hidden and deleted; its sessions are kept.
- **+** adds a session, a group, a list you copied or a My Sessions backup file. A link shared to the app is offered there too.

It is only a list of bookmarks: removing one there never touches the session in Claude, and **Undo** brings it back.

The round arrow reads session names and links from `claude.ai/code` in the app's signed-in WebView, which is undocumented and may stop working. The groups that the sessions have in Claude are taken over too, where the page or the account's settings show them: each session is sorted once, and what you move stays where you put it. If they can't be found, the pop-up says what it saw, without names. You can always paste them, one to a line, as `Name | https://claude.ai/code/session_…` (or another claude.ai page), with a line like `# Work` to start a group. Inside a group a name alone is enough: it sorts the session of that name, or waits until one is found. The list is stored encrypted on the phone only.

## ⬆️ Updates

Every refresh, about each 15 minutes or at a tap on a refresh button, looks at the branch names of this repository. Each version is on a branch `apk-ai-usage-<version>` (the app's first name, which installed versions look for) as `release/AI-Usage-<version>.apk`, so publishing one needs nothing else. When a newer one is there, the widget shows an **Update** button, and the app has one too. A tap downloads it, checks that it is a newer version of this app with the same signature, and installs it. Android asks once to allow installs from Eddi Station, and may ask to confirm the update.

Each new version also comes up once by itself, as a pop-up with **Install** and **Later**, as soon as a check finds it and someone looks at the phone; with **Later** it stays on the button. That needs **Display over other apps**; otherwise a notification says it. What is new shows there when the branch has a file `release/whats-new.txt`: the version in the first line, then up to three short lines. In this repository that file is kept up with each version.

The same list covers the other apps of this repository's owner. A version of one is a branch `apk/<package>/<version name>-<version code>` with the file `release/app.apk`. The widget then names each app that is on the phone in an older version, and a tap opens a pop-up with an update button for each. An app needs nothing built in for that, and a new one needs no change here. Android asks to confirm the first update of each app.

Install files that should not be public can sit in a private repository of the owner's (`PRIVATE_REPO` in `AppRelease.kt`), with the same branches and the same file name, and nothing else in it. The app reads it with a fine-grained GitHub key made for that one repository with *Contents: Read-only*, typed under **Your apps** in the settings. The key is stored encrypted on the phone, is never shown again, goes to `github.com` and `api.github.com` only, and is left out of backups. The list under **Your apps** is made on the phone, from the apps there that were installed from a file rather than from a store, so no list of them is in this repository.

A build with a `google-services.json` in `app/` is also told at once, through Firebase Cloud Messaging: a message to the topic `update-com.usage.claudewidget` makes it look for the new version right away. The message's text is never read or shown. Without that file, which is gitignored, the app builds and works the same and only looks at each refresh. The part that listens, `com/eddigits/updatepush/UpdatePush.kt`, isn't tied to this app; its first lines say how to use it in another one.

## 🧩 Adding a service

To add a service, implement `UsageService`, add its parser to `ServiceParsers`, and list it in `Services.ALL`.

## 🛠 How it works

You log in once through a real `claude.ai` WebView. The app harvests the `sessionKey` and `cf_clearance` cookies plus the WebView User-Agent, stores them encrypted on-device, and fetches usage headlessly with `OkHttp`. When a headless fetch hits Cloudflare's challenge, the app silently re-solves it in an off-screen WebView (no interaction needed while `sessionKey` is valid) and retries. A `WorkManager` job refreshes every ~15 minutes. You only sign in again when the long-lived `sessionKey` itself expires, at which point the widget shows a *“Tap to sign in”* state.

The widget snaps between a **Compact** layout (mascot + two mini bars + percentages) and a **Full** layout (mascot + label + two bars with percentage and *“resets in”* for each). Both adapt to light and dark themes, and a small amber dot appears when the numbers are stale.

## 🔒 Security notes

Credentials (`sessionKey`, `cf_clearance`, User-Agent, org ID) are stored in `EncryptedSharedPreferences` backed by the Android Keystore, and `android:allowBackup="false"` keeps them out of cloud backups. The `sessionKey` is as sensitive as your account password (anyone who extracts it can act as you), so treat a rooted or compromised device accordingly. No secrets are stored in the repo or baked into the APK. An APK built with Firebase carries the Firebase project's public client identifiers, which can't send messages.

---

<details>
<summary><b>🧰 Build from source</b></summary>

<br />

You only need this if you want to build the APK yourself instead of downloading it.

**Requirements:** JDK 17, the Android SDK with platform 36, and the bundled Gradle wrapper.

**1. Point Gradle at your Android SDK** by creating `local.properties` in the project root (gitignored):

```properties
sdk.dir=/path/to/your/Android/Sdk
```

**2. Build the debug APK:**

```bash
./gradlew :app:assembleDebug
```

**3. Install it.** The APK lands at `app/build/outputs/apk/debug/app-debug.apk`. Enable USB debugging (Settings → System → Developer options → USB debugging), plug in the phone, and run:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or copy that APK to the phone and tap it to sideload it directly.

**Project layout:**

| Path | What lives there |
| --- | --- |
| `app/.../data` | Endpoint constants, encrypted storage, cookie harvesting, the Cloudflare resolver, and the repository that orchestrates fetch, Cloudflare retry, and auth-state transitions. |
| `auth/LoginActivity.kt` | The WebView login. |
| `ui/MainActivity.kt` | The setup / debug screen. |
| `widget/` | The Glance widget and its layouts. |
| `work/` | Background refresh scheduling. |

</details>
