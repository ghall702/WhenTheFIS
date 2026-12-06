# When The F Is — Android

Native Android phone app for **When The F Is**, the shared household & business checklist.
Kotlin · Jetpack Compose · Material 3 · Hilt · Room · Retrofit/OkHttp · WorkManager · FCM · Glance.

## Install

Download `dist/WhenTheFIs.apk` on your phone (or the `WhenTheFIs-apk` artifact from the latest
**Android APK** workflow run), open it and allow "Install unknown apps" for your browser/files app.
Requires Android 8.0+.

## What's in it

| Area | Details |
| --- | --- |
| Sign-in | Login, create account (admin approval), forgot password. Tokens in encrypted storage; `401 token_expired` is refreshed automatically by an OkHttp `Authenticator`. Server URL can be overridden on the sign-in screen and in Settings. |
| Today | Aurora banner with progress, day-by-day navigation, sticky filter chips (Me · Shared · each person · Everyone) with a `done/total` pill, Overdue / Today / Done / Coming up sections, pull to refresh. |
| Gestures | Swipe right = done/undo (spring bounce + heavy haptic). Swipe left = snooze (15m/1h/3h) or hand over. Tap the circle to tick, tap the card to open. Snackbar Undo. |
| Calendar | Horizontal date strip (−30 … +120 days) with per-day dots, filters, that day's occurrences. Uses `/range`, prefetched in 6-week windows. |
| Tasks | Search, category filter, archived; detail screen (steps, notes, hand-overs, next 10 dates, tick per person for "Both" tasks); editor with UK recurrence (once, daily, days of week Mon-first, weekly, fortnightly, monthly, yearly, custom), due time, reminder, assignee type, waiting on, steps. |
| Copilot | Animated aurora header, quick chips, Markdown replies, camera / photo library / PDF attachments (downscaled, base64 `dataUrl`), voice: tap to toggle or hold to talk (`SpeechRecognizer`, en-GB), optional read-aloud (TTS). |
| Offline | Room cache hydrated from `/bootstrap`. Ticks and snoozes are applied instantly and queued in an outbox with their `Idempotency-Key`; WorkManager replays them when online. GETs use an HTTP cache, so `If-None-Match` / `304` is handled by OkHttp. |
| Push | Data-only FCM: `reminder`/`snooze` (high priority, **Done** and **Snooze 15m** buttons that work without opening the app), `summary`/`evening`, `activity`, `test`, and silent `sync` (background `/bootstrap`). Taps deep-link to `whenthef://task/{id}?date=…`. |
| Kitchen display | Full-screen board (kitchen icon on Today, or Settings) with a column per person plus Shared: missed jobs first, then to-do, then done. Tap a card to tick. Display preferences: six sizes (XS–XXL) that change how many jobs fit per column (it tells you roughly how many), show/hide done and missed jobs, keep screen awake. Laid out for landscape; in portrait the columns sit side by side when they fit, otherwise swipe or tap the name chips. Refresh button, plus auto-refresh every 5 minutes and rollover at midnight. Private categories are hidden. |
| Widgets | Four resizable Glance widgets: **My tasks**, **Everyone's tasks** (grouped by person), **Shared jobs**, **Coming up**. Each adapts to its size (tiny = next job only), has its own filter chip (tap to cycle Me → Shared → Everyone → each person), a refresh button, and ticks from the home screen. Add them from the launcher or Settings → Home-screen widgets. |
| Settings | Name & colour, reminders, hand-over alerts, morning summary, evening check, quiet hours, widget filter, registered devices with test push / remove, sign out. |

All task dates are computed in `Europe/London`, never device time or UTC.

## Building

```bash
./gradlew :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk` (minified, signed with the committed debug key so CI and local builds update each other).

### Firebase / push

Push needs `app/google-services.json` (package `uk.georgehall.whenthefis`). It is **gitignored** because
this repository is public. Without it the app builds and works, minus push.

For CI, add a repository secret `GOOGLE_SERVICES_JSON_B64` containing the base64 of the file:

```bash
base64 -w0 app/google-services.json
```

### Tests

```bash
./gradlew :app:testDebugUnitTest
```

## Layout

```
app/src/main/java/uk/georgehall/whenthefis/
  core/        UK time, encrypted session store
  data/remote  Retrofit API, DTOs, headers + token refresh
  data/local   Room entities, DAO (cache + outbox)
  data/repo    Hub / Auth / Account repositories, slot actions
  domain/      Models, person filter, task draft → TaskInput
  sync/        WorkManager workers and scheduler
  push/        FCM service, notifications, Done/Snooze receiver
  widget/      Glance widget
  ui/          Compose screens (today, calendar, tasks, copilot, settings, auth, notifications)
```
