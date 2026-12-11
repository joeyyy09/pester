# Pester

A personal Android tasks app where reminders take over the screen until you answer.

## Build and install

You need Android Studio (Ladybug or newer) and a phone running Android 10 or newer.

1. Open this folder in Android Studio and let Gradle sync. It downloads Gradle 8.11.1, AGP 8.7.3 and Compose.
2. On the phone, turn on Developer options → USB debugging, then plug it in.
3. Press **Run ▶**.

To build an APK instead:

- **Build → Build App Bundle(s) / APK(s) → Build APK(s)**
- Or from a terminal: `./gradlew assembleRelease`. The APK is written to `app/build/outputs/apk/release/app-release.apk`. It's signed with the debug key so it installs directly.

On first launch, the permissions screen walks you through six switches:

- Notifications
- Exact alarms
- Full-screen alerts
- Display over other apps
- Battery optimisation off
- Autostart (on Xiaomi/Oppo/Vivo/OnePlus)

Then tap **Send a test nag in 10 s** and lock the phone.

## How it works (no background service)

- `engine/Engine.kt` is the whole state machine. Each change (an alarm firing, an answer, an edit) calls `Engine.tick()`. `tick()` does three things:
  1. closes out past days (anything unanswered counts as missed)
  2. starts or escalates nags and shows the takeover
  3. arms **one** `AlarmManager.setAlarmClock` alarm for the next event
- Nothing runs between alarms.
- `engine/Rules.kt` handles scheduling (daily, specific days, every N days, X times a week, one-off), streaks, perfect days, kept %, and the sweep list.
- `engine/Alerts.kt` posts the full-screen-intent notification. When "Display over other apps" is granted it also starts the takeover directly, so it takes over even while the phone is in use.
- `ui/takeover/` holds the takeover and its parts:
  - levels L1–L4
  - the hold-to-finish ring
  - the Not today sheet
  - the done celebration
  - the evening sweep
  - the test nag
- Data lives in one JSON file (`files/nag.json`). Settings → **Export backup** shares it.

## Escalation (per-habit profile)

| Profile    | Levels                     | If ignored          | Snooze ladder | Stops                           |
|------------|----------------------------|---------------------|---------------|---------------------------------|
| Gentle     | L1 → L2                    | back in 10 min      | 15            | after L2 → evening sweep        |
| Standard   | L1 → L4                    | back in 10 min      | 15 → 10 → 5   | after 3 final calls (5 min apart) |
| Relentless | starts L2 → L4             | back in 5 min       | 10 → 5        | when answered or at the sweep   |

Every comeback is one level louder. The final level has no snooze. Back minimises it, and it returns on schedule. Quiet hours pause everything, and anything still open at midnight counts as missed.

Fonts: Inter and Space Grotesk, SIL Open Font License (see `licenses/`).
