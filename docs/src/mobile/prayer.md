# Prayer times and athan

**Prayer times** (the mosque icon, first in **On this phone**) shows today's prayer times and the Islamic date, and can call the athan, remind you beforehand, and silence your phone (or set it to vibrate) while you pray. Everything is calculated on the phone, so it works offline and nothing about your location leaves the device.

## The page

- **The Islamic (Hijri) date**, then today's date and your place name.
- **What's next**: the next prayer, its time, and a live countdown (**in 1h 12m**, then **in 4m 30s** as it gets close). For a while after a time arrives, this box shows that prayer instead, counting up from it (**منذ 4:12**, "since 4:12"), with the next one underneath. How long is the **Elapsed timer** setting under **Athan**.
- **The times**: Fajr, Shurooq (sunrise), Dhuhr, Asr, Maghrib and Isha, each with its Arabic name. The next one is highlighted, and a speaker icon (**Athan on**) marks the times that will call the athan. If you've nudged a time, the adjustment is shown beside it.

Under the times is a row of five chips. Each opens a settings panel underneath; tap it again to close. **Every change takes effect immediately; there is no Save button.**

| Chip | Panel |
|---|---|
| **Times** | Which times to show, and per-time adjustments |
| **Method** | When Asr begins, the calculation method, your location, far-north rules |
| **Athan** | Master switch, athan sound and volumes, widget countdown and elapsed timer, reminders, beeps before Shurooq |
| **Silence** | **After the athan**: silencing the phone, or setting it to vibrate, at prayer times |
| **Hijri** | Adjusting the Islamic date |

## First: set your location

The times depend on where you are. Open **Method → Where you are**:

- Tap **Use my location** to fill in **Latitude** and **Longitude** from the phone's last known position. Android asks for location permission the first time. Only the coordinates are read, and only when you press the button. Nothing is looked up online.
- Or type the coordinates yourself.
- **Place name (shown at the top)** is just a label for the page header.

## Times

- **Which times to show**: untick any you don't want. Hidden times are also left out of reminders and the widget.
- **Adjust each time**: add or take off minutes (−60 to +60) with the − and + buttons, and **reset** to go back. This is how you match the mosque you actually pray at. No calculation method agrees with every mosque.

## Method

- **School — when Asr begins**: **Standard (Shafiʿi / Jaʿfari)** or **Hanafi**. The two differ by about an hour in summer.
- **Calculation method**: how far below the horizon the sun must be for Fajr and Isha. Each option shows its angles:
    - **Muslim World League** (default)
    - **Islamic Society of North America**
    - **Egyptian General Authority of Survey**
    - **Umm al-Qura, Makkah**
    - **University of Islamic Sciences, Karachi**
    - **Institute of Geophysics, Tehran**
    - **Shia Ithna-ʿAshari (Leva Institute, Qum)**

    Shia Ithna-ʿAshari and Tehran also hold Maghrib back until the sun is 4° below the horizon, rather than at sunset.
- **Far-north nights**: above about 48° latitude there are summer nights when Fajr or Isha never occur. Leave this at **None (leave undefined)** unless you see a blank time. Otherwise choose **Middle of the night**, **One-seventh of the night** or **Angle-based**.

## Athan

### Switches

- **Alarms on**: the master switch. Off, the page still shows the times, but nothing sounds and no alarm is set. The page then warns: **Alarms are switched off — the times are still shown, but nothing will sound.**
- **Prayer times in the app**: off removes the whole page from the rail and schedules nothing. The same switch is at the top of the **Prayer times** tab in [Settings](settings.md#prayer-times), which is how you bring the page back.

### The athan

- **Call the athan at**: choose the prayers that get the athan (Dhuhr and Maghrib by default). Shurooq is sunrise, not a prayer, so it's never on this list.
- **The sound**: with no file chosen, the athan plays the **phone's default alarm sound**. To hear an actual athan, tap **Choose athan file** and pick any audio file of the recording you want. **Clear** goes back to the default alarm sound. **Hear it** plays it now at the phone's current alarm volume; **Stop** stops it.
- The athan plays on the **alarm** sound channel, so it is still heard while the phone is silenced for the prayer.
- **Volume for each**: a separate volume per prayer (80% by default). While the athan plays, the phone's alarm volume is set to this level, then put back as it was, so 25% is the same loudness whatever the alarm volume was left at. 0 mutes that one. The **Hear:** buttons play each prayer's athan at exactly the volume it will use.
- **Rises over N s**: the athan starts quieter and rises to its volume over this many seconds (20 by default; 0 starts at full). **From N dB** sets how much quieter it starts: −10 dB by default (about half as loud), down to −40 dB. It keeps rising with the screen off. Android 8 and later; older phones start at the volume. The **Hear:** buttons rise too.
- **Athan N dB quieter**: the whole athan this much quieter (0 to −40 dB), on top of each prayer's volume, in the player itself. For a phone whose lowest alarm step is still loud, or one (Samsung) where the per-prayer volume can only choose an alarm step. To try a level quickly, set the same dB on the [quick timer](settings.md#quick-timer).

When the athan plays, a notification appears with a **Stop** button. The phone's volume keys turn the athan (and the Shurooq beeps) up or down while it plays, even with the screen off, and a pause or stop press on a headset stops it.

### Quran before the athan

A recital from a folder on the phone, some minutes before the athan of the prayers you choose
(**Dhuhr and Maghrib** unless changed).

- **Choose the folder** holding the recitals — files of about 10 minutes each suit the default
  start of **10 min before**. Nothing is recited until a folder is chosen; the switch turns it off
  without forgetting the folder.
- One file each time, in name order, carrying on from the last one played and starting over after
  the last. The line under the button shows the folder, how many files it has, and which plays next;
  **Hear it** plays that one now.
- It plays like that prayer's athan — the same volume, "quieter by" and rise, on the alarm stream —
  with a notification that has **Stop recital** (the athan still comes) and **Stop recital + athan**
  (that prayer's athan stays quiet too; the silence and the rest still happen, and the log says
  so). The athan cuts the recital off when it begins; a reminder due during
  it stays quiet rather than interrupt it.
- A file that won't play (a blank or broken copy) is skipped for the next one, so a bad file never
  means a silent recital; the log under the page names the files skipped.

### Reminders and countdown

- **Remind me before each time**: a quiet notification shortly before every time you've chosen to show (**10 min before** by default, adjustable from 1 to 60 minutes). On by default.

### Before Shurooq { #beeps-before-shurooq }

Sunrise ends the time for Fajr, so it can have a countdown of its own. Switch on **Beeps before Shurooq** and choose how long before sunrise (10 min by default) and how many beeps (3 by default). **Volume** (80% by default) is their own: the phone's alarm volume is set to it while they sound, then put back.

**Beep sound**: the **Built-in tone** (needs no file), one of the phone's **Ringtones**, or **A file**. **Hear N** plays them now.

**Last reminder before Shurooq** (on by default, 2 min before): one more quiet notification when the time for Fajr is about to end.

### On the widget

- **Widget countdown**: the [prayer widget](widgets.md#prayer-times) shows its countdown only once the next time is this close (1 hour by default, from 15 minutes up to **always showing**).
- **Elapsed timer: N min**: once a time arrives, the page and the widget count up from it (**منذ 4:12**) for this long, instead of jumping straight to the next time hours away (30 minutes by default, up to 120; **Elapsed timer: off** at 0).

## Silence

The **Silence** chip opens **After the athan**, with three choices:

| Choice | What happens at the prayer time |
|---|---|
| **None** (default) | Nothing; the ringer is left alone. |
| **Silence** | The ringer switches to silent. |
| **Vibration** | The ringer switches to vibrate. |

Either way it is put back exactly as it was afterwards. With **Silence** or **Vibration** picked, two more settings appear:

- **For N min**: how long to stay that way (15 by default, 5–60).
- **At these times**: which prayers (Dhuhr and Maghrib by default). This is chosen separately from the athan: wanting quiet while you pray and wanting to hear the call are different choices.

!!! note "Do Not Disturb access"
    Android only lets an app change the ringer if you grant it Do Not Disturb access. If it's missing, the panel says so. Tap **Grant access** and switch Nibras Mobile on in the list.

## Athan log

At the bottom of the page, every athan and recital as it actually happened: the day and prayer, when
it was **due**, when it **fired**, and the **delay** between them (in red from a minute). The delay
is the phone's own — power saving holding the alarm back — so this is where to see whether the
athan is on time. "no sound" means the alarm came but nothing could be played (a file moved, say).
The last 100 are kept; **Clear the log** empties it.

## Hijri

The Islamic date is calculated arithmetically, so it needs no network. The real month begins with the sighting of the new moon, which can fall a day either side.

- **Shift by**: move the date a day earlier or later to match what was announced where you live.
- **Day starts at Maghrib**: the Islamic day begins at sunset, so after Maghrib the date shown is already tomorrow's. On by default.

## Shamsi

The **Shamsi** chip shows a month of the Shamsi (Iranian solar) calendar, Saturday first and right to
left as Iran's calendar is printed. Each day shows its Shamsi number, with the Gregorian and Hijri
days beneath; holidays (official ones and Fridays) are in red, and a dot marks a day with occasions.
Tap a day for its three dates and the occasions of Iran's official calendar, in Persian with the
Arabic. The arrows change the month; **امروز** comes back to today. The Hijri days follow the
adjustment set under **Hijri** above.

## Related

- [Prayer-relative alarms](alarms.md#prayer): an alarm a set number of minutes before or after any prayer.
- The [Prayer times widget](widgets.md#prayer-times) on your home screen.

!!! tip "Default location"
    Until you set your own, the page uses a default location. Set yours under **Method → Where you are** before relying on the times.
