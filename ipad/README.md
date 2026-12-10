# Game Browser for iPad

A small iPad browser (Swift Playgrounds app) that gives web games real mouse lock: it bridges
iPadOS cursor lock (`prefersPointerLocked` + GameController `GCMouse`/`GCKeyboard`) to the web
Pointer Lock API, so Panes games, three.js demos and cloud gaming get raw mouse look and
drop-free WASD on an iPad with a mouse or trackpad.

- `GameBrowser.swiftpm/` — the source (`MyApp.swift`, `GameBrowserViewController.swift`, `PointerLockScript.swift`)
- `GameBrowser.swiftpm.zip` — the same package zipped; the `/getpanes` page links to it at
  `/panesrepo/ipad/GameBrowser.swiftpm.zip`. Rebuild the zip after changing the source.

## Install
1. Install Swift Playgrounds from the App Store (iPadOS 17 or later).
2. Download `GameBrowser.swiftpm.zip`, open it in Files to unzip it, then tap `GameBrowser.swiftpm`.
3. Tap Run. Keep the app full screen (no Split View / Slide Over, window maximized), or iPadOS
   won't lock the system cursor; mouse look still works but the cursor stays visible.

Esc, ⌘⇧L or the on-screen unlock button releases the cursor. Sensitivity, Invert Y, raw
keyboard and desktop mode are in the toolbar's Gaming Controls popover.
