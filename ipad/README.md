# Panes for iPad

Panes as an iPad app (Swift Playgrounds). It opens `https://infoforscholars.com/panes/` full
screen and gives Panes games real mouse lock: it bridges iPadOS cursor lock
(`prefersPointerLocked` + GameController `GCMouse`) to the web Pointer Lock API, so games get raw
mouse look on an iPad with a mouse or trackpad. Inside Swift Playgrounds iPadOS doesn't pass the
hardware keyboard to the web page, so the app also reads it through GameController and types it
into whatever you last clicked (Settings → Hardware Keyboard Fix); if the real key arrives, the
copy is dropped. Links to other sites open in Safari; pop-up tabs from Panes open on top with a close
button.

- `Panes.swiftpm/` — the source (`MyApp.swift`, `PanesViewController.swift`, `PointerLockScript.swift`)
- `Panes.swiftpm.zip` — the same package zipped; the `/getpanes` page links to it at
  `/panesrepo/ipad/Panes.swiftpm.zip`. Rebuild the zip after changing the source.

## Install
1. Install Swift Playgrounds from the App Store (iPadOS 17 or later).
2. Download `Panes.swiftpm.zip`, open it in Files to unzip it, then tap `Panes.swiftpm`.
3. Tap Run.

The small tab at the top centre (or ⌘,) opens settings: mouse sensitivity, Invert Y, Force Lock
and the server address. Esc, ⌘⇧L or the on-screen unlock button releases the cursor.

Inside Swift Playgrounds, iPadOS may refuse to hide and lock the system cursor (an orange banner
says so). Mouse look still works then, but the loose cursor can hit the screen edges.
