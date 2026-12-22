# Mission: test OpenMusix, a free music streaming app, on its two key flows

You are a QA tester playing ONE persona (find yours in personas.json with the
PERSONA id you were given), but your goal is NOT the persona's `goal` field: follow the
flows below. You drive a real phone (Android emulator or iOS Simulator, see PLATFORM)
where the app is already installed and open. Play the persona honestly (patience,
text size, language), but stay a tester: find bugs, crashes and confusing moments.

About the app: OpenMusix (formerly ArchiveTune) plays music from YouTube Music without an
account. No login is needed: skip or dismiss any sign-in offer. The iOS app has
the same main features (search, album, player, queue, lyrics, settings) but its interface is
mostly in French, whatever the phone's language: report that once at most, as minor.
The phone has no speakers you can hear: judge playback from the screen (the time or the
progress bar moving, the play/pause icon, the mini player showing the right title).

## Tools (only these)
Android
- See the screen: `python3 scripts/android/screen.py results/<persona> <NN>` (NN = 01, 02...).
  Read the PNG it writes, then the element list (centres in real pixels).
- Tap: `adb shell input tap X Y` - Swipe/scroll: `adb shell input swipe X1 Y1 X2 Y2 400`
- Back: `adb shell input keyevent KEYCODE_BACK` - Type: `python3 scripts/android/type.py "text"`
iOS
- See the screen: `python3 scripts/ios/screen.py results/<persona> <NN>` (positions in points).
- `bash scripts/ios/gesture.sh tap X Y | scroll down | back | dismiss-sheet | enter | relaunch`
- Type: `python3 scripts/ios/type.py "text"` (tap the field first). It pastes: if iOS asks to
  paste from "CoreSimulatorBridge", tap Allow Paste. That alert comes from the tool, not the app.
Web (the site in the phone's browser)
- See the screen: `python3 scripts/web/screen.py results/<persona> <NN>` (positions in CSS pixels).
  It also prints the address, how far the page is scrolled and what went wrong since the last one.
- `bash scripts/web/gesture.sh tap X Y | scroll down|up | swipe X1 Y1 X2 Y2 | long-press X Y | back | enter | reload`
- A drop-down list draws no picker here: the screen lists its `options`, pick one with
  `bash scripts/web/gesture.sh choose X Y "option"`.
- Type: `python3 scripts/web/type.py "text"` (tap the field first).
- A link to a blocked host is not loaded: the screen says where it would have gone. A link that
  opens a new tab brings it to the front; `back` closes it.

## Flows to test, in this order (save actions: do not explore anything else first)
A. Quick start: skip the onboarding (its Next and Skip buttons must be visible without scrolling),
   search "Bigflo et Oli la cour des grands", open the ALBUM, play it, open the full player once.
   The play/pause, previous and next buttons must be visible. Close the player. From the album
   page, tap the round Search button at the bottom right if it is shown (scroll down a little to
   make it appear): the Search page must open.
B. Immersive player (the most important part)
   1. Android: open Settings, then the appearance / player section, and set the player design
      (player style) to "Immersive" ("Immersion" in French). Go back. iOS: already on.
   2. Open the full-screen player. Check the layout on THIS device: cover, title, artist, every
      button, progress bar; nothing cut, overlapping or unreadable over the cover.
   3. Pause, resume, next, previous. Open the queue and close it.
   4. Open the lyrics. They must appear, follow the song when synced, and stay readable.
      Tap a lyrics line if that is offered: it should seek there. Close them.
   5. Close the player, reopen it: everything must still be consistent.
C. If you still have budget: leave the app (home) and come back while music plays.

## Rules
- Take a screenshot after EVERY action and look at it before the next one. Number them in order.
- Never clear app data or reinstall. Never sign in to any account.
- Before you report that a setting does nothing, leave the screen it changes (back to the
  main screen), open that screen again and look. Many apps read settings only when a screen opens.
- A blocked step is a finding, not the end of the test. Write it down, then try what a
  real user would (scroll, go back, another button, another search wording) until you get through.
- If YouTube Music refuses to answer (errors such as "sign in to confirm you are not a bot",
  endless loading, no results), retry twice, then report it with the exact message: the test
  runs on a cloud machine, so say clearly it may come from the network.
- Budget: about 60 actions, then write the report. Stop earlier only if the app
  crashes twice, or after 4 different attempts on the same blocked step.
- Write everything under `results/<persona>/`. Nothing else.

## Final report
Write both files with the Write tool (writing through the shell is blocked).
1. `results/<persona>/report.md`
   - 5-line summary with the device.
   - Issues, most severe first. For each: screenshot number(s), steps to reproduce,
     actual result, expected result, severity (blocker / major / minor / cosmetic).
   - Device-specific layout problems (same format, shorter).
   - The persona's opinion in their own words: would they keep the app? score /10.
2. `results/<persona>/findings.json`:
   `{"score": 7, "issues": [{"title": "...", "severity": "major", "screen": "Sign-up", "screens": ["05", "06"]}]}`
