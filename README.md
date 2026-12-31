# <img src="app/src/main/ic_launcher-playstore.png" width="48" alt="" align="absmiddle"> Treineco

Treineco is a small Android app for keeping your gym training plans on your phone: every exercise
with its sets, reps, weight, machine adjustment and other notes, so you stop relying on paper
cards, notes apps or memory between sessions. It also tracks how your working weights and your
body weight change over time.

It is a single offline app. All data stays in one file in the app's private storage on the phone —
no account, no server, no network access. Uninstalling the app or clearing its data deletes
everything.

[![Treineco screens: plan with today's ticks, plan long-press menu, exercise detail with weight
chart, body weight, new-exercise dialog, settings with data export/import](docs/screenshots/overview.png)](docs/screenshots/overview.png)

Click a screen to open it full size. Single screens are in
[`docs/screenshots/`](docs/screenshots/) (sample data, no real records).

<table>
<tr>
<td><a href="docs/screenshots/01-plans.png"><img src="docs/screenshots/01-plans.png" width="200" alt="Plans: today's ticks"></a></td>
<td><a href="docs/screenshots/02-plan-menu.png"><img src="docs/screenshots/02-plan-menu.png" width="200" alt="Plan long-press menu"></a></td>
<td><a href="docs/screenshots/03-exercise.png"><img src="docs/screenshots/03-exercise.png" width="200" alt="Exercise detail with weight chart"></a></td>
</tr>
<tr>
<td><a href="docs/screenshots/04-body.png"><img src="docs/screenshots/04-body.png" width="200" alt="Body weight"></a></td>
<td><a href="docs/screenshots/05-new-exercise.png"><img src="docs/screenshots/05-new-exercise.png" width="200" alt="New-exercise dialog"></a></td>
<td><a href="docs/screenshots/06-settings.png"><img src="docs/screenshots/06-settings.png" width="200" alt="Settings with data export/import"></a></td>
</tr>
</table>

## Project status

- Hobby project for personal use, published as-is. No support offered: issues and pull requests
  may sit unanswered, and there are no release schedules or compatibility promises.
- Forking is not just allowed — it is the recommended path if you want changes.
- Maintained only as the author's own needs dictate.

## Features

**Plans & exercises**

- Create several training plans (e.g. "Day A", "Day B") and switch between them with cards at the
  top of the home screen; each card shows the current session's progress (`done / total`).
  Long-press a plan card to sort the plans, clone the plan (exercises included), rename or delete
  it.
- Strength exercises store sets and reps picked with scrolling number wheels, weight in kg (or a
  machine label like `PWR` when there is no clear load), the machine adjustment and other notes.
- With more than one set, tap the arrow icon beside the Reps or Weight label (down to split, up to
  join) to set different reps or a different weight per set. Per-set cells sit in one row up to
  six sets, then wrap into rows of four.
- The training list shows the weight with its unit, and sets × reps below it. Varying reps and
  weights per set show every value — repeats included — the first three and then `...`.
- The exercise screen lists each set in a REPS / WEIGHT table when per-set weights differ; with
  uniform weights it shows the working weight plus a `3 sets · 10 / 10 / 8 reps` line. Machine
  adjustments and notes are labelled fields, hidden while both are empty.
- Cardio exercises (treadmill, bike, …) store duration in minutes, speed / incline / level and
  notes.
- Hold exercises (plank, wall sit, …) store the seconds held per rep and the rep count; the card
  shows the hold as `0:30` with the sets under it.
- A hold exercise's screen carries its countdown: start it, pause, resume or reset, and the phone
  buzzes when the hold ends, even in the background. Marking the exercise done or leaving the
  screen interrupts the countdown.
- A new exercise starts with the sets, reps and weight of the last strength exercise you added.
- Hold the handle on the left of an exercise card, then drag, to reorder the plan; long-press a
  card to edit, clone, clone to another plan or delete the exercise. Clones start their own weight
  history.
- Decimal values accept both comma and dot (`42,5` or `42.5`). Weights may also be free text
  (`3,75 PWR`, `+`); the evolution chart follows the leading number of each set, so text-only
  weights have no chart.

**Workout**

- Tick an exercise off with the circle on its card or the *Mark complete* button; the plan shows
  `done / total`. A plan's ticks clear automatically once its last tick is older than the
  auto-clear window (6 h by default; 3/6/12/24 h in Settings), or tap *Clear* to reset them right
  away.
- Every mark records the completion's date and time only, with no sets, reps or weights. The
  exercise's Completion log card shows the last completion and total count, and opens a calendar
  with completed days and their times; unmarking removes that completion, deleting the exercise or
  plan removes its log, and clones start without one.
- Marking shows a 3-second Undo toast with a countdown; undoing removes the completion. Marking
  from the exercise screen goes straight back to the exercise list, where the toast shows.
- Under the *Exercises* header the plan shows its last completion (more than half its exercises
  completed in one session), or *Not completed yet*.
- A strength exercise with no weight (0 kg) shows no weight on the training list or its screen.

**Timer**

- Timer tab: up to 10 countdown timers, each with an optional name and a duration picked with
  minute and second wheels. Several can run at once; each card shows its time, progress, start,
  pause, resume, reset, edit and delete controls, and *Time's up* when it ends. Hold the handle on
  the left of a card, then drag, to reorder the timers. Add timers with the bottom-bar add button;
  the button hides at 10 with a short notice. Timer state is saved with your data and survives
  restarts.
- A floating timer button on the Plans tab opens the Timer tab without covering the last exercise
  or the undo toast.
- Countdowns buzz through Android's alarm clock with alarm-usage vibration, so they also buzz when
  the app is in the background; no notification or runtime permission is needed.

**Progress**

- Every change to an exercise's weight (or a cardio exercise's duration, or a hold exercise's
  seconds) is logged with the date and shown as a chart plus history list on the exercise screen.
- Body tab: log your body weight, see the current value, a chart of its evolution and the full
  history; delete wrong entries.

**App**

- Dark theme with `#7BC4FF` accents, glass-style cards, the Oxanium typeface, and a floating
  bottom bar with the add button built in.
- Opens on the first plan unless it was completed within the auto-clear window; after 1 hour or
  more away it returns to that opening plan, unless an exercise hold countdown or any timer is
  running or paused. The selected plan card scrolls into view.
- Settings: choose the app language — system default, English, Español, Français, Português
  (Portugal) or Português BR (Brazil) — without changing the phone's language. Numbers and dates
  follow the chosen language.
- Settings: export all data to a JSON file or import a backup, choosing the file with Android's
  file picker. Import replaces everything that is stored and asks for confirmation first; exported
  files are plain JSON, not encrypted.
- Android 8.0 (API 26) or newer.

## Install from the APK

Treineco is **not published in the Google Play Store or in any other app store.** The only
official download is the APK attached to each release on this repository's GitHub Releases page.

1. On the phone, open the Releases page in a browser and download `treineco-<version>.apk`.
2. Allow installs from that browser or file manager: *Settings → Apps → Special access →
   Install unknown apps* (the exact menu name varies by Android version).
3. Open the downloaded file and tap *Install*. If Play Protect warns about an unknown developer,
   tap *Install anyway*.
4. Open **Treineco** from the launcher.

To update, download the newer APK and install it over the old one; your data is kept. If Android
reports a conflict with the installed app (for example, the signing key differs), uninstall the
old app first. That deletes its data, so export it first in *Settings → Export data*.

## 1. Run it

Needs the Android SDK (installed with Android Studio) and JDK 17+. On macOS the `Makefile` uses
Android Studio's bundled JDK automatically when `JAVA_HOME` is not set. Gradle finds the SDK
through `ANDROID_HOME` or a `local.properties` file (`sdk.dir=/path/to/Android/sdk`, gitignored);
Android Studio creates the latter on first open.

```bash
make build   # debug APK -> app/build/outputs/apk/debug/app-debug.apk
make release # signed release APK -> app/build/outputs/apk/release/app-release.apk
make run     # install on the connected phone/emulator and launch
make test    # JVM unit tests
make lint    # Android Lint
```

To install on a phone, enable *Developer options → USB debugging*, connect it and run `make run`.
Alternatively open the folder in Android Studio and press Run.

`make release` builds a minified APK signed with the release key from
`docs/local/keystore.properties` (gitignored; it points at `docs/local/release.keystore`). Keep a
backup of both files: updates must be signed with the same key, or Android refuses to install
them over the existing app. Install it over USB with
`adb -d install -r app/build/outputs/apk/release/app-release.apk`, or copy the APK to the phone
and open it there.

### Logs

The app logs nothing of its own. Crashes show up in logcat:

```bash
adb logcat -b crash
adb logcat --pid=$(adb shell pidof gugabguerra.treineco)
```

### Data

Everything lives in `files/gym.json` inside the app's private storage, written atomically (temp
file + rename). If the file cannot be parsed on startup it is renamed to `gym.json.bad-<epoch ms>`
and the app starts empty instead of overwriting it. Settings → *Export data* writes the same JSON
to a file you choose; *Import data* replaces all data with a file in that format, and rejects
files that are not Treineco backups. On a debug build you can also copy the file out with:

```bash
adb shell run-as gugabguerra.treineco cat files/gym.json > gym-backup.json
```

## Security notes

The app asks for `VIBRATE` plus exact-alarm access (`USE_EXACT_ALARM`, and `SCHEDULE_EXACT_ALARM`
on Android 12 and below) so countdowns can buzz through an alarm-clock broadcast when the app is
in the background. No notification and no runtime prompt are involved. A non-exported receiver is
the only component that vibrates, and it never touches your data. It has no network access; your
data never leaves the phone unless you export it yourself to a file you choose. It is not
encrypted beyond Android's own app sandbox and device encryption. Details in
[docs/SECURITY.md](docs/SECURITY.md).

## Version history

See [docs/CHANGELOG.md](docs/CHANGELOG.md); the current version lives in `VERSION`.

## License

MIT — see [LICENSE](LICENSE). The bundled Oxanium font is licensed under the SIL Open Font
License 1.1 ([docs/licenses/Oxanium-OFL.txt](docs/licenses/Oxanium-OFL.txt)).
