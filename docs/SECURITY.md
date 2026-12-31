# Security

Treineco is a single-user, offline Android app. It has no account, no server and no network code.
It declares `VIBRATE` (a normal permission granted at install) and exact-alarm permissions
(`USE_EXACT_ALARM`, plus `SCHEDULE_EXACT_ALARM` up to Android 12) so countdown timers can buzz
through Android's alarm clock even in the background. No notification is posted and no runtime
permission is requested. The only data it handles is what you type in — plans, exercise settings,
body weight, timer names and countdown state, and the exercise completion log with dates and
times only (no loads) — stored on the phone.

## How access works

- Data lives in `files/gym.json` inside the app's private storage. Android's app sandbox keeps
  other apps from reading it; anyone who can unlock the phone can open the app and see it.
- There is no in-app lock, login or network endpoint. Export and import use Android's Storage
  Access Framework: the app can write only the file you pick for export and read only the file you
  pick for import. No storage permission is requested.
- Countdowns schedule `AlarmManager.setAlarmClock` broadcasts to a non-exported `TimerReceiver`.
  The receiver only vibrates with alarm usage; it never reads or writes `files/gym.json`. Timer
  names and countdown state (phase, end time, remaining and total duration) live in `gym.json`
  and are included in exported backups.

## What is *not* protected

- **Data at rest** is not encrypted by the app — it relies on Android's device encryption
  (on by default since Android 10). Mitigation: keep a screen lock on the phone.
- **Exported files** are plain JSON with your plans, exercise history, completion log (dates and
  times only), body weight, and timer names and countdown state, without encryption. Protection
  depends on where you save the file (local folder, cloud drive, chat app). Mitigation: export to
  a trusted location and delete copies you no longer need.
- **Debug builds** allow `adb shell run-as gugabguerra.treineco` to read the file from a connected
  computer with USB debugging authorized. Mitigation: install a release build, or turn USB
  debugging off when not developing.
- **Backups**: Android's default auto-backup may copy app data to your Google account backup.
  Mitigation: disable backup for the app, or add `android:allowBackup="false"` if that matters.
- **Release signing key**: `docs/local/release.keystore` and its password file
  `docs/local/keystore.properties` stay out of git. Whoever holds them can sign updates that
  replace the installed app. Mitigation: keep them private and backed up offline.
- **No automatic backup of your own**: unless you export from Settings, uninstalling or clearing
  app data deletes everything permanently.

## Hardening checklist

1. Keep a screen lock and device encryption enabled.
2. Use a release build on your daily phone; disable USB debugging when not needed.
3. Export a backup from Settings now and then, to a location you trust, and delete old exports.
4. Decide whether you want Android auto-backup to include the app's data.

## Reporting a problem

Best-effort only: if the repository is public, use GitHub's *private vulnerability reporting*.
Answers have no service level — see README § Project status. Include the version from
`docs/CHANGELOG.md` and any `adb logcat -b crash` output (the app logs no personal data).
