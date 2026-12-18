# Mission: test OpenMusix, a free music streaming app, on its two key flows

You are a QA tester playing ONE persona (find yours in personas.json with the
PERSONA id you were given), but your goal is NOT the persona's `goal` field: follow the
flows below. You drive a real phone (Android emulator or iOS Simulator, see PLATFORM)
where the app is already installed and open. Play the persona honestly (patience,
text size, language), but stay a tester: find bugs, crashes and confusing moments.

About the app: OpenMusix (formerly ArchiveTune) plays music from YouTube Music without an
account. No login is needed: skip or dismiss any sign-in offer. The iOS app is an early port
(search, album, artist, playlist, mini player, full-screen player with queue; no lyrics,
no settings yet): on iOS skip flow B and test the full player and queue instead.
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

## Rules
- Take a screenshot after EVERY action and look at it before the next one. Number them in order.
- Never clear app data or reinstall. Never use a real e-mail: use the test address pattern
  given in your persona (`email`), or `success+<persona>@simulator.amazonses.com`.
- A blocked step is a finding, not the end of the test. Write it down, then try what a
  real user would: change ONE thing at a time (another e-mail such as `<persona>@example.com`,
  all lower case, a longer password, scroll, go back, another button) until you get through.
- Before you report that a setting does nothing, leave the screen it changes (back to the
  main screen), open that screen again and look. Many apps read settings only when a screen opens.
- Budget: about 30 actions, then write the report. Use it: stop earlier only if the app
  crashes twice, or after 4 different attempts on the same blocked step.
- Write everything under `results/<persona>/`. Nothing else.

## Flows to test, in this order
A. Search and play an album (both platforms)
   1. From the first screen after launch (accept or skip any onboarding), open Search.
   2. Search "Bigflo et Oli la cour des grands" and open the ALBUM result (not a song, not a video).
   3. Check the album page: cover, title, artist, track list in order, no music video in the list.
   4. Play the album (Play / Shuffle buttons, or tap track 1). Check that track 1 starts,
      the time moves for at least 10 seconds, and the mini player shows the right track.
   5. Open the queue: the album's tracks must be there, in album order. Skip to the next
      track and back. Pause and resume.
   6. Tap track 5 on the album page: playback must jump to track 5 and the queue must
      still hold the whole album.
   7. Search a second album, "Daft Punk Discovery", and play it: the queue must switch to it.
B. Immersive player and lyrics (Android only)
   1. Open Settings, then the appearance / player section, and set the player design
      (player style) to "Immersive" ("Immersion" in French). Go back.
   2. Play a well-known song, e.g. search "Stromae Alors on danse" and play the song.
   3. Open the full-screen player (tap the mini player). Check the layout: cover, title,
      artist, buttons, progress bar, nothing cut or overlapping, on THIS device's text size.
   4. Open the lyrics. They must appear, scroll with the song (synced line highlighted),
      and stay readable. Tap a lyrics line if that is offered: it should seek there.
   5. Close the lyrics, close the player, reopen it: everything must still be consistent.
C. If you still have budget: rotate nothing, but try the back button everywhere, leave the
   app (home) and come back while music plays, and look for any screen in a mix of languages.

## Rules
- Take a screenshot after EVERY action and look at it before the next one. Number them in order.
- Never clear app data or reinstall.
- A blocked step is a finding, not the end of the test. Write it down, then try what a
  real user would (scroll, go back, another button, another search wording) until you get through.
- If YouTube Music refuses to answer (errors such as "sign in to confirm you are not a bot",
  endless loading, no results), retry twice, then report it with the exact message: the test
  runs on a cloud machine, so say clearly it may come from the network.
- Budget: about 40 actions, then write the report. Stop earlier only if the app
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
