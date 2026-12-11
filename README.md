<div align="center">

<img src="docs/icon.png" width="96" alt="Pester icon" />

# Pester

**The reminder app that won't take "later" for an answer.**

Pester takes over your screen when a habit is due and keeps coming back, louder each time, until you actually answer it.

[![Build APK](https://github.com/joeyyy09/pester/actions/workflows/build.yml/badge.svg)](https://github.com/joeyyy09/pester/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/joeyyy09/pester?label=download&color=ff6b2c)](https://github.com/joeyyy09/pester/releases/latest)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?logo=kotlin&logoColor=white)
![No internet permission](https://img.shields.io/badge/internet-none-222)

<br/>

<img src="docs/screenshots/today.png" width="24%" alt="Today screen" />
<img src="docs/screenshots/takeover.png" width="24%" alt="A takeover" />
<img src="docs/screenshots/habits.png" width="24%" alt="Habits screen" />
<img src="docs/screenshots/detail.png" width="24%" alt="Habit detail" />

</div>

---

## Why Pester?

Normal reminders are easy to swipe away. You see one, think "later", and that's the last you hear of it.

Pester works differently:

- **It takes over the screen.** When something is due, it shows full screen, even over the lock screen or whatever app you have open.
- **Ignoring it doesn't work.** Go back to what you were doing and it returns 10 minutes later, one level louder, up to a final alarm-style call.
- **You have to answer.** Hold the ring to mark it done, or tap **Not today** and choose to move it, skip it or clear it. Every answer counts toward your streaks and stats.

It's offline, it doesn't ask for the internet permission, and battery use is close to zero because nothing runs between reminders.

## Download

1. On your phone, open **[github.com/joeyyy09/pester/releases/latest](https://github.com/joeyyy09/pester/releases/latest)**.
2. Tap **`pester.apk`** under *Assets*, then open the file to install it. Android asks you to allow installs from your browser the first time.
3. Open Pester. The setup screen walks you through the permissions it needs.

> **"App was denied access" when you turn on *Display over other apps*?**
> Android 13 and newer block that permission for apps installed from an APK. Open **Settings → Apps → Pester**, tap the **⋮** menu in the top-right corner, choose **Allow restricted settings**, then try again. Pester's setup screen also walks you through this.

Every push to `main` builds a new APK and publishes it as the latest release automatically.

## Features

### 🔥 The takeover
- **Four escalation levels.** Each time it comes back it gets louder: notification sound first, then the alarm sound with vibration, and the final levels build to full volume.
- **Hold to finish.** Hold the ring to mark something done, so you can't dismiss it by accident with a quick tap.
- **Not today.** Move it to tomorrow or later today, use your weekly skip, clear it, or mark a rest day. You can also say why ("No time", "No energy", ...), and the reasons show up in your stats.
- **Celebrations.** Finishing something triggers a small celebration. Bigger ones come for a perfect day, a new best streak, and the 7, 30, 100 and 365-day milestones.
- **Evening sweep.** Once a day, a single screen lists anything still unanswered so you can deal with all of it in one go.
- **Sensible about your day.** It doesn't take over while you're on a call. The first two levels follow silent mode and Do Not Disturb, and the final calls always ring.

### 📅 Scheduling
- **Repeats:** daily, specific weekdays, every N days, X times a week, or a day of the month. One-off reminders have quick presets.
- **Start and end dates**, plus **duplicate** for setting up similar habits quickly.
- **Three escalation profiles**, picked per habit:

| Profile | Starts at | If ignored | Snooze | Stops |
|---|---|---|---|---|
| **Gentle** | L1 | back in 10 min | 15 min | after L2, then waits for the evening sweep |
| **Standard** | L1 | back in 10 min, one level louder | 15 → 10 → 5 min | after 3 final calls 5 min apart |
| **Relentless** | L2 | back every 5 min | 10 → 5 min | when you answer, or at the evening sweep |

- **Quiet hours** pause reminders. Anything that comes due during them, or is still open when they start, comes back when they end.

### ✅ Today
- See what's due now, what's coming later today, and what you've already done.
- Tick things off early, answer **Not today** ahead of time, and **undo** any answer.
- A banner appears on Today if a permission Pester needs gets switched off.

### 📊 Streaks and stats
- Current and best streaks, perfect days, and a kept % for the week, the last 30 days and all time.
- A **15-week heatmap** for each habit. Tap a past day to correct it if you forgot to mark it.
- **Patterns** shows whether you usually do a habit early, on time or late. **Why you skip** shows your most common reasons.

### 🧱 Home-screen widgets

<p align="center"><img src="docs/screenshots/widgets.png" width="90%" alt="Today, Streak and Up next widgets" /></p>

- **Today** (4×3, resizable): today's progress and a scrolling list. Tap a row to tick it off, tap again to undo. Anything nagging right now is highlighted at the top.
- **Up next** (2×2): a bold ember card with the next thing Pester will nag you about and its streak.
- **Streak** (2×2): your perfect days, this week as dots, and how much you've kept.
- None of them refresh on a timer. They only update when the app changes something, so they add no battery use.

### 🛡️ Reliable by design
- **Battery use is close to zero.** There's no background service and no periodic job. Pester sets one exact alarm for the next thing that needs to happen, and that's it.
- **Survives restarts and changes.** It re-arms its alarm after a reboot, an app update, a time-zone change or a clock change.
- **Your data is safe.** Saves are atomic and a known-good copy is kept, so if the data file ever gets corrupted Pester restores the last good version and tells you.
- **Backup and restore.** Export your data to a file and import it on another phone.

### ♿ Accessibility
- Works with TalkBack throughout: it announces each takeover, and habit dots and heatmap days have spoken labels.
- Layouts adapt to large font sizes, landscape and small screens.
- Uses 12- or 24-hour time to match your phone's setting.

## Screens

<p align="center">
<img src="docs/screenshots/today.png" width="30%" alt="Today" />
<img src="docs/screenshots/takeover.png" width="30%" alt="Takeover" />
<img src="docs/screenshots/not-today.png" width="30%" alt="Not today sheet" />
</p>
<p align="center">
<img src="docs/screenshots/habits.png" width="30%" alt="Habits" />
<img src="docs/screenshots/detail.png" width="30%" alt="Habit detail with heatmap" />
<img src="docs/screenshots/stats.png" width="30%" alt="Stats" />
</p>
<p align="center">
<img src="docs/screenshots/edit.png" width="30%" alt="Edit a habit" />
<img src="docs/screenshots/settings.png" width="30%" alt="Settings" />
</p>

## Build it yourself

You need JDK 17 or newer and the Android SDK (Android Studio installs both).

```bash
git clone https://github.com/joeyyy09/pester.git
cd pester
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. It's signed with the debug key, so you can install it directly.

You can also open the folder in **Android Studio** and press **Run ▶** with your phone plugged in.

**Fork it and get your own builds:** the workflow in `.github/workflows/build.yml` builds the APK on every push to `main` and publishes it as a GitHub Release. After you fork, enable Actions on your fork and your own builds show up under *Releases*.

### Make it your own

| Want to change... | Look at |
|---|---|
| Colors and fonts | `ui/theme/Theme.kt` |
| Escalation profiles: levels, timings, snooze ladder | `Profile` in `data/Model.kt` |
| Sounds and vibration per level | `Sounder` in `ui/takeover/TakeoverActivity.kt` |
| The takeover screens | `ui/takeover/TakeoverUi.kt` |
| App name and ID | `res/values/strings.xml`, `applicationId` in `app/build.gradle.kts` |

If you publish your own version, change the `applicationId` so it can be installed alongside Pester.

## How it works

```
 alarm fires / you answer / you edit
              │
              ▼
        Engine.tick()
   ├─ close out past days (unanswered → missed)
   ├─ start nags that are due, escalate ignored ones
   ├─ show the takeover / evening sweep
   ├─ refresh the widget
   └─ arm ONE exact alarm for the next event
```

| Path | What's there |
|---|---|
| `data/Model.kt`, `data/Store.kt` | The app's whole state, saved as one JSON file with atomic writes and a last-good copy |
| `engine/Engine.kt` | The escalation state machine |
| `engine/Rules.kt` | Scheduling, streaks, perfect days, kept %, the sweep list |
| `engine/Alerts.kt` | Full-screen notifications, and the direct takeover when *Display over other apps* is on |
| `engine/Widget.kt` | The home-screen widget |
| `ui/takeover/` | Takeover levels, hold-to-finish, the Not today sheet, celebrations, the sweep |
| `ui/screens/` | Today, Habits, Stats, Habit detail, Add/Edit, Settings, Permissions |

Built with Kotlin, Jetpack Compose and Material 3. Apart from AndroidX and Compose it uses no libraries, and it has no network access.

## Feature requests and contributions

Pester is a personal project, and feature requests are welcome:

- **Have an idea or found a bug?** [Open an issue](https://github.com/joeyyy09/pester/issues/new) and describe what you'd like.
- **Want to build it yourself?** Fork the repo, make the change, and open a pull request. Small, focused PRs are easiest to review.
- **Want something completely different?** Clone it and turn it into your own app.

When contributing, please keep to the app's ground rules: no background services, no new third-party libraries, no network access, and older backups must keep loading.

## Credits

Fonts: [Inter](https://rsms.me/inter/) and [Space Grotesk](https://floriankarsten.github.io/space-grotesk/), both under the SIL Open Font License (see `licenses/`).
