Add an **account-wide "to-do digest"**: a push notification every 1, 2 or 3 hours through the day that lists what the person still has to do today. Each person turns it on once in their settings, rather than per task.

Example of how it should look on the phone:

> **✨ Rise and shine, it's 10am ✨**
> 🦋 Today, you need to: 🦋
> • Wash up · 16:00
> • Take tablets · 12:00
> • Charge Chester's tracker
> • Bins (missed yesterday)

## Settings (per person)

- Add to profiles:
  - `digest_every_minutes`: nullable integer, `60`, `120`, `180`, or `null` (off). Default `null`.
  - `digest_start`: `HH:MM`, default `"08:00"`.
  - `digest_end`: `HH:MM`, default `"21:00"`.
- Return them on the profile in `GET /me` and accept them on `PATCH /me` (the same endpoint as `notify_enabled` and `quiet_start`). Reject other values with `400 validation_failed`.
- Bump the profile's revision when they change.
- Website: in the person's notification settings, add a **"To-do digest"** section:
  - The options Off / Every hour / Every 2 hours / Every 3 hours, plus "From" and "Until" times.
  - Help text: "A list of what's left today, every hour or two. Each one replaces the last, and nothing is sent in quiet hours."
- Add `"features": { "todo_digest": true }` to `GET /config` alongside `reminder_repeat`. Keep everything else in `/config`.

## When to send

- For each person with `digest_every_minutes` set and `notify_enabled` true:
  - Send at `digest_start`, then every `digest_every_minutes`, up to and including `digest_end`, in UK time (Europe/London).
  - Example: every 2 hours from 08:00 to 21:00 sends at 08:00, 10:00, 12:00, 14:00, 16:00, 18:00 and 20:00.
- Never send during the person's quiet hours. Skip those slots.
- Skip a slot when the person has nothing left to do today. Don't send an empty digest.
- Exception: if everything got done since the last digest, send one last cheerful digest (see the copy section) instead of skipping. Send it at most once a day.
- Send only to that person's devices that have reminders on (the same device rules as reminders).

## What goes in the list

- **Never include anything already ticked off, cancelled or skipped.** Check this at the moment the digest is sent, not when it was scheduled.

- Include the person's own jobs that are due today and not done.
- Include household jobs ("shared" column) that are due today and not done.
- Include "either" jobs when `include_either` is true.
- Include missed jobs from earlier days that are still open, marked "(missed yesterday)" or "(missed Mon)".
- Order: missed jobs first, then timed jobs by time, then untimed ones.
- Each line is the task title, plus " · HH:MM" when it has a time. Leave out Good Stuff plans and other people's private categories.
- Calendar events (appointments) due later today can be included with their time. Put them after the jobs.
- If there are more than 12 items, send the first 12. The app shows "+N more" itself when it gets more than 12 lines.

## Copy (title and body)

- **Title:** a friendly greeting with the time, chosen by time of day. Vary the emoji so it doesn't feel robotic.
  - Before 12:00: "✨ Rise and shine, it's 10am ✨" or "☀️ Morning! It's 9am ☀️"
  - 12:00–17:00: "🌼 Good afternoon, it's 2pm 🌼" or "🍵 Afternoon check-in, it's 3pm 🍵"
  - After 17:00: "🌙 Evening, it's 7pm 🌙" or "🕯️ Nearly there, it's 8pm 🕯️"
  - Times as "10am", "2pm", "12:30pm" (UK style, no leading zero).
- **Body:** "🦋 Today, you need to: 🦋". Use "🦋 Still to do today: 🦋" for later digests.
- **All done (sent once):** title "🎉 All done for today! 🎉", body "Everything's ticked off. Enjoy your evening ✨", no lines.

## FCM message (HTTP v1): data-only

Send it **data-only**: no `android.notification` block. That way the app builds the list itself, replaces the previous digest and removes it when it's stale.

- `android.priority: "HIGH"`, `android.ttl` = the interval in seconds (e.g. `"7200s"` for 2-hourly), `android.collapse_key: "digest:{profile_id}"`.
- `data` (all values are strings):
  - `type`: `"digest"`
  - `category`: `"summary"`
  - `channel`: `"summaries"`. This makes a sound but doesn't pop up over what you're doing. Use `"reminders"` instead if it should pop up.
  - `tag`: `"digest:{profile_id}"`. Each new digest replaces the previous one on the phone.
  - `expires_in`: the interval plus 10 minutes, in seconds (e.g. `"7800"` for 2-hourly). The app removes it then if no new one has arrived.
  - `title`, `body`: as above.
  - `items`: a JSON array encoded as a string, one object per line, with the job it's about:
    `"[{\"task_id\":\"…\",\"due_date\":\"2026-12-26\",\"text\":\"Wash up · 16:00\"},{\"task_id\":\"…\",\"due_date\":\"2026-12-25\",\"text\":\"Bins (missed yesterday)\"}]"`.
    Use `task_id: null` for calendar lines that aren't jobs. As soon as a job is ticked (on any phone, the kitchen display or the website), the app takes that line off the digest showing on the phone. When none are left, it turns the digest into "All done".
  - `lines`: the same texts as a plain JSON array of strings, for older app versions.
  - `deep_link`: `"whenthef://today"`.
  - `notification_id`: if you record it in the inbox.
- Record digests in the notifications inbox as `category: "summary"`. Keep only the latest digest per person per day, so the inbox doesn't fill up.

## OpenAPI and tests

- Document the three profile fields, `features.todo_digest`, and the digest push payload in `openapi.json`.
- Tests:
  - validation (only 60/120/180/null; valid HH:MM)
  - slot times for every 1/2/3 hours between start and end
  - quiet hours skipped
  - nothing sent when nothing is due
  - the single "All done" message
  - list contents and order (missed first, then timed, then untimed; household included; Good Stuff and other people's private categories excluded)
  - the 12-item cap
  - the same collapse key and tag on every digest for a person
