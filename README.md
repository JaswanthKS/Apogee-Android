# Apogee: Habits & Tasks

Apogee brings habits, daily tasks and health goals together on an Android phone and a Wear OS watch. Track progress on the phone and use the watch for quick updates.

| Module | Minimum API | Version | Build code |
| --- | --- | --- | --- |
| [Phone](app/build.gradle.kts) | 26 | 1.0.0 | 1 |
| [Watch](wear/build.gradle.kts) | 30 | 1.0.0 | 100001 |

Both modules target API 36 and share the [core module](core/).

- Package name (phone and watch): `app.apogeehabits.android`
- Privacy policy: https://apps.spacecuriosity.com/apogee/privacy/
- Delete your account: in the app under Settings → Privacy & about → Delete account and backup, or see https://apps.spacecuriosity.com/apogee/delete-account/

## What it does

**Habits**
- Four kinds of habit:
  - **Yes/no**.
  - **Amount**: a target with a unit. "At least" (for example 8 glasses of water) or "at most" (for example 2 coffees).
  - **Checklist**: a routine of steps.
  - **Quit**: counts clean time.
- Schedules: every day, chosen weekdays, X times a week, X times a month, or every N days.
- Morning, afternoon, evening and anytime groups, plus your own categories.
- Several reminders per habit, with **Done**, **+1** and **In 30 min** buttons on the notification.
  - Option to remind only when the habit isn't done yet.
  - Quiet hours: reminders still arrive, but silently.
- **Habit stacking** (from Habitify): finishing one habit sends a reminder for the next.
- **Skip a day** (from Loop): illness or travel never breaks a streak.
- **Pause** a single habit, or use **Holiday mode** to pause every habit.
- Fill in or edit any past day, and add notes to any day.
- **Health Connect**: steps, exercise minutes, sleep, water, distance, active calories and food (calories, protein, carbs, fat) fill in amount habits on their own. Log meals in Google Health and Apogee reads the totals. This covers the Pixel Watch (through Fitbit / Google Health), Samsung Health, Google Fit and other apps.
  - Optional: **water you log in Apogee is written back** to Health Connect (Settings → Send water to Health Connect), so it shows in Google Health. Nothing else is written.

**Quit habits** (from Quitzilla)
- A live clean-time clock, plus money saved and how many were avoided.
- Best run, slip history with notes, and milestones from 1 day to 2 years (with notifications).
- Your own list of reasons to quit.
- A one-minute "Craving? Breathe" exercise.

**Stats**
- Current and best streak. Habits with "X times a week" count streaks in weeks or months.
- **Habit strength score** (Loop's method): recent days count more than old ones.
- A HabitKit-style day grid on every habit, plus a month calendar where you can tap any day.
- Completion rates: this week, last 30 days and all time.
- Insights:
  - Week and month reports, with the change from the previous period.
  - Perfect days.
  - Your best weekday.
  - Most consistent habit, and the habit that needs a hand.
  - Which time of day works best.
- A 6-month overview grid.
- A streak card picture you can share (for example to Instagram Stories).

**Tasks**
- One-off to-dos with:
  - Due day and time.
  - Priority.
  - Repeat: daily, weekdays, weekly, monthly or yearly.
  - Sub-steps, a category and notes.
  - A reminder with Done and Later buttons.
- Due tasks appear on Today.

**Everywhere**
- Four home-screen widgets: today's list (tick habits off from the widget), one habit with its streak, the habit grid, and this week.
- **Pixel Watch app**: today's list on the watch (tap to tick, +1 for amounts), plus a "3/5" watch-face complication.
- Material 3 Expressive design:
  - Wallpaper colors (Material You) or one of 8 accent colors.
  - Light, dark and black themes.
  - Floating nav bar, wavy progress bars and cookie-shaped badges, as in Budget Tracker.
- Confetti on a perfect day. App lock (fingerprint, face or screen lock). Vibration on tap.
- **Your data:**
  - Works offline with no account.
  - Optional Google sign-in backs up to a hidden folder in *your own* Google Drive (drive.appdata), automatically after changes and once a day.
  - On a new phone, it offers to restore the backup.
  - Export and import a JSON file, and export a CSV for spreadsheets.
  - Nothing is stored on a server.

## Project layout

| Module | What's in it |
|---|---|
| `core/` | Plain Kotlin: models, schedules, streaks, strength, quit stats, tasks, insights, backup format. No Android, so it is unit-tested (`./gradlew :core:test`). |
| `app/` | The phone app (Jetpack Compose, Glance widgets, Health Connect, Drive backup, reminders). |
| `wear/` | The Pixel Watch app (Wear Compose Material 3, complication). |

See the [root build configuration](build.gradle.kts) for plugin versions and [settings](settings.gradle.kts) for the module list.

## Setup (once)

1. **Package name.** `app.apogeehabits.android` is set in **both** `app/build.gradle.kts` and `wear/build.gradle.kts`.
   They must stay the same, or the watch can't talk to the phone.
2. **Firebase (Google sign-in only).**
   - Create a new Firebase project, or add an Android app to an existing project, using the package name.
   - Turn on **Authentication → Google**.
   - Add the SHA-1 fingerprints: debug, upload key and the Play app-signing key.
   - Download `google-services.json` into `app/`.
   - Without this file the app still builds and runs; it just has no sign-in.
3. **Google Cloud** (in the same project):
   - Enable the **Google Drive API**.
   - On the OAuth consent screen, add the `.../auth/drive.appdata` scope.
4. **Build.**
   - Open the folder in Android Studio and run the `app` configuration on your Pixel.
   - For the watch: run the `wear` configuration on the Pixel Watch (pair it with Wi-Fi debugging). It must be signed with the same key as the phone app.
5. **Release signing.** Release builds are signed with an upload key that is **not** in this repository. Keep your keystore and `keystore.properties` out of Git (both are in `.gitignore`). Play App Signing holds the final app-signing key.
6. **Play Console checklist:**
   - Publish the privacy policy and delete-account pages at the two links above (they're also in `ui/SettingsScreen.kt → Links`).
   - Health apps declaration: describe the permissions read (steps, exercise, sleep, hydration, distance, active calories, nutrition and background read) and the one write permission, hydration.
   - Data safety: Google sign-in is optional. When used, name, email and a user ID are collected for app functionality and account management, and crash logs and diagnostics are collected. Nothing is shared or sold, and there are no ads.
   - Upload the watch bundle under the Wear OS form factor. Its versionCode is the phone's + 100000.

## Roadmap

- A Wear OS tile.
- Live sync between two phones (today it's backup and restore, not two-way sync).
- Budget Tracker's "sky" themes.
- Translations.
