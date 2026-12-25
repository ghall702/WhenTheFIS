Add **repeat reminders** ("keep reminding until it's done") to tasks, for the Android app and the website.

**Data**
- Add a nullable integer column `reminder_repeat_minutes` to tasks. Allowed values: `60`, `120`, `180`, or `null` (off). Reject anything else with `400 validation_failed`.
- Return it on every task in `GET /tasks`, `GET /tasks/{id}`, and the create/PATCH responses.
- Accept it on `POST /tasks` and `PATCH /tasks/{id}`. PATCH stays strict-partial: omit it to keep the value, send `null` to switch it off.
- Bump `revision` when it changes, like any other field.

**Feature flag**
- Add `"features": { "reminder_repeat": true }` to the `GET /config` response. The Android app only shows the option once it sees this. Keep any other fields in `/config` as they are.

**Sending (scheduler)**
- After a task occurrence's first reminder has been sent (from `reminder_offsets` or the person's defaults), and while that occurrence is still not done, send another reminder every `reminder_repeat_minutes`. The first repeat goes out that many minutes after the first reminder.
- Stop as soon as the occurrence is completed (for a "both" task, stop for each person once they've ticked their own), snoozed (restart the cycle when the snooze ends), archived, deleted, paused, or handed over away from the person.
- Never send during the person's quiet hours. Skip those slots and carry on once quiet hours end.
- Stop at the end of the occurrence's UK day (23:00 Europe/London), and never send more than 12 repeats per occurrence.
- Use the same per-person and per-device rules as normal reminders (notify_enabled, devices that have reminders on, include_either).
- Each repeat should replace the previous one, not stack. Reuse the same FCM `collapse_key` / `android.notification.tag` per occurrence, for example `task:{task_id}:{due_date}:{profile_id}`.
- Record repeats in the notifications inbox like other reminders, but mark them `category: "task_reminder"` with `repeat: true` so they can be grouped or hidden.

**FCM message for a repeat** (HTTP v1)
- `android.priority: "HIGH"`, `android.ttl: "3600s"`.
- `android.notification`: `channel_id: "reminders"`, `tag` as above, title such as "Still to do: {task title}", body such as "Due {time}. Reminding every {N} hours until it's ticked."
- `data` (all strings): `type: "reminder_repeat"`, `repeat: "true"`, `expires_in: "3600"`, `task_id`, `due_date`, `due_time` (HH:MM if timed), `profile_id` (for "both" tasks), `notification_id`, `title`, `body`, `deep_link: "whenthef://task/{task_id}?date={due_date}"`.
- The app removes each repeat from the phone after `expires_in` seconds (one hour), so the next one arrives on a clean slate.

**Website**
- In the task form, under Reminders, add "Keep reminding until it's done" with the options Off, Every hour, Every 2 hours, Every 3 hours. Show the line: "Nudges again until it's ticked, skipping quiet hours. Each nudge clears itself after an hour."
- Show "Reminds every N hours until done" on the task detail when it's set.

**OpenAPI and tests**
- Add `reminder_repeat_minutes` to the task schema and `features.reminder_repeat` to the config schema in `openapi.json`.
- Add tests for: validation (only 60/120/180/null); the cycle stopping on complete, snooze, archive, delete and pause; quiet hours skipped; the 23:00 cut-off; the 12-repeat cap; collapse/tag reuse; and a "both" task stopping per person.
