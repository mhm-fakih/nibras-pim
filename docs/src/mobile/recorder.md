# Voice recorder

The microphone in the rail, under the player, opens a recorder made for many short notes: while driving, in a meeting, on a walk.

## Sessions

- **Start a session** at the start of the drive (an optional name, or **Driving**, **Meeting**, **Walk**). It creates one note in your notes folder.
- **Record** / **Stop**: the big button. Each recording is saved in the note's companion folder (`<note>.d/`) and listed in the note with its time, a link to the file and its length.
- **Pause** / **Resume** pause a recording without starting a new file.
- **End session** at the end of the drive adds a closing line (when it ended, how many recordings, their total length). A session in which nothing was recorded leaves no note, unless you wrote in it.
- **Record** with no session open makes one recording in a note of its own.

The notification has the same buttons (**Record**, **Stop**, **Pause**, **End session**), on the lock screen too, and a short vibration confirms each start and stop, so you don't need to look.

## Constant sessions

**Start a constant session** when something might be worth having on record, though probably not. It records the whole time, in files of 30 minutes by default (one damaged file never loses the rest). At the end:

- **Keep and end**: like any session.
- **Clear**: the recordings are moved out of the notes folder to `Recordings/Nibras cleared/` and put in Android's trash; the note goes too, unless you wrote in it.

## Settings

Below the buttons:

- **Format**: M4A (AAC; plays everywhere), Opus (Ogg; best quality for the size, Android 10+), AMR-WB (smallest).
- **Quality**: four voice-oriented levels, with the bit rate and about how many MB an hour.
- **Microphone**: Standard, **Voice, noise reduced** (the default: it evens out the level, and suits a car), Dictation, Unprocessed.
- **File name**: a pattern with `{stamp}` (2026_12_10-143105), `{date}`, `{time}`, `{n}` (number in the session), `{session}` (its name); a preview shows the result.
- **Session note type** (N by default), the length of a constant session's files, and the vibration.

### Which to choose

| Recording | Format | Quality | Microphone |
|---|---|---|---|
| Voice notes, in the car | Opus | Standard | Voice, noise reduced |
| Lecture | Opus | High | Standard (Dictation if the speaker is close) |
| Conversation, meeting | Opus | High | Standard |

Opus gives the smallest files for the same clarity (about 18 MB an hour at High). Pick M4A only when the files must play on an iPhone or an old player. Noise reduction is tuned for the voice nearest the phone, so it can soften people further away. High also helps a later transcription.
