# Phone Search

One search for the whole phone. Results come on a card for each kind, in this order: apps, screens
inside apps, long-press options, phone settings, Claude Code sessions, chats, Codex, own links,
contacts, files, sums, web. A card with no match isn't shown. Tap to open, the house button puts a
result on the home screen, long-press for favourites and more.

- Plain Java, no libraries, and no INTERNET permission.
- `Index` reads the phone and keeps what it read; `Search` and `Entry` do the matching; `Opener` opens.
- `assets/settings.txt` holds the settings by name. The row keys come from Android's own Settings app.
- Other apps' long-press options: fixed ones are read from each app's file. The rest is only given to
  the phone's assistant (`LauncherApps.hasShortcutHostPermission`), hence `AssistService`, off unless chosen.
- Screens that an app keeps closed to others can't be opened, so they aren't listed.
- Build: `gradlew :app:assembleDebug`, tests: `gradlew :app:testDebugUnitTest` (pictures in `app/build/preview`).
- `tools/other-app` is the source of `app/src/test/resources/other-app.apk`.
