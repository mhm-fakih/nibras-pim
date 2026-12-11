# Screenshots

The screenshot camera in the rail (next to the microphone) opens screenshot **sessions**, the same idea as the [voice recorder](recorder.md) with pictures: start a session when you begin browsing WhatsApp, the web or some reading, take screenshots as you go, and end it. Every screenshot is saved in the session note's companion folder (`<note>.d/`) and listed in the note with its time, as an image embed.

## Switching it on (once)

Screenshots need Android 11 or later and the app's screenshot service: tap **Open accessibility settings**, choose **Nibras screenshots** and switch it on. Android warns that an accessibility service can see the screen; this one only takes the screenshots you ask for and draws the floating button, it does not read the screen or send anything. The button disappears from the page once the service is on.

## Taking screenshots

- **Floating button**: a viewfinder — four corner brackets and a small dot, so you can read what is under it — square by default (or round), 36–72 dp. Tap it for a screenshot; it hides itself so it is not in the picture. Drag it to move it; a long press opens the page. It shows while a session is open, or always if you choose.
- **Accessibility button** (the person icon at the bottom right of the navigation bar): hides or shows the floating button, so it is out of the way while you read and back with one tap — with no session open too. It can take a screenshot instead (setting).
- **Quick Settings tile** "Screenshot": add it to the quick settings; tapping it closes the shade and takes the screenshot.
- **Session notification**: **Screenshot** and **End session**.

With no session open, the first screenshot opens one (unnamed); it stays open until you end it.

## The annotator

Each screenshot opens in the app's image annotator (pen, highlighter, crop), paging through the session's other screenshots. A **label** typed there is added to the file name as a suffix (`2026_12_11-074103_01 bill.png`); the note's link follows the new name. **Back** returns to the app you were in. Switch this off to keep shooting without interruption; open them later from the page or the note.

## Settings

- **Floating button**: shape, size, show with no session open.
- **Accessibility button**: hide/show the floating button, or take a screenshot.
- **Format**: PNG (lossless, sharp text, about 1 MB a shot), JPEG or WebP (80/90/100 %; a third of the size, WebP the smallest).
- **File name**: the recorder's pattern tokens: `{stamp}`, `{date}`, `{time}`, `{n}` (number in the session), `{session}` (its name); a preview shows the result.
- **Session note type**: J (journal) by default; the voice recorder's is N.
- **Vibrate** on each screenshot.
