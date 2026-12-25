# Push notifications: what the server must do

The Android app (1.3.0+) registers each phone with `POST /devices` on sign-in, on every app open and once a day
in the background, so the server always has a fresh FCM token. Settings → **Reliable reminders → Send a test to
this phone** calls `POST /devices/{id}/test` and reports `push_configured` back to the person.

For reminders to arrive on Samsung, Honor and Pixel phones the server should:

1. **Have FCM credentials.** A Firebase service-account key for the `whenthefis` project, used with the FCM HTTP v1
   API. If `push_configured` comes back `false`, this is what's missing.
2. **Send reminders as high priority with a notification block.** `android.priority: "HIGH"` and an
   `android.notification` with `channel_id: "reminders"` (others: `summaries`, `activity`). A notification block is
   shown by Android itself even when the app is asleep or swiped away. A data-only message needs the app to wake,
   which Samsung, Honor and Pixel battery savers often delay.
3. **Only use high priority for things the person sees.** FCM quietly downgrades apps whose high-priority messages
   don't show a notification. Silent `type: "sync"` messages should be normal priority.
4. **Also include the data keys** the app reads for its buttons and deep links: `type` (`task_reminder`),
   `task_id`, `due_date`, `profile_id`, `notification_id`, `title`, `body`, `deep_link`. Please also send
   `due_time` (`HH:MM`, UK time) when the task has one: on Android 16 phones (Samsung One UI 8 Now Bar, Pixel status
   bar) the app turns a timed reminder into a Live Update with a countdown to that time.
5. **Set a sensible TTL** (for example 1 hour for a reminder) so a phone that was off doesn't get a pile of stale
   reminders all at once.
6. **Drop dead tokens.** When FCM answers `UNREGISTERED` or `INVALID_ARGUMENT` for a token, remove that device;
   the app registers again by itself.
