# File manager v2

## UI (assets/overlay/files.html)
- Compact header: up, tappable breadcrumbs, + (new), search, menu, close. Drag handle: tap = bigger sheet, drag down = close.
- Storage strip (used / total / free, low-space warning). Tap it for the per-kind breakdown (images, videos, audio, docs, archives, APKs, other, trash); tap a kind to list those files.
- Rows show size, date, folder item count. Sort by name/date/size/type (remembered), show hidden files, progressive loading for huge folders.
- Live changes: your actions and changes made by ANY app (FileObserver on the shown folders) are diffed and flashed: green = new, amber = changed, red slide-out = removed. A green dot pulses on each change.
- New: file or folder, in any folder (created if missing), nested paths, starter text for json/html/md/py/sh/xml, auto-detects file vs folder.
- Edit: tap a text file to open the in-sheet editor (Save, undo, wrap, line/col, unsaved-changes prompt, warns if another app changed the file).
- Details: size (folders counted in background), date, type, item count.
- Selection: copy, move, paste, delete + undo, rename (batch pattern), share, share as ONE zip, save zip here, extract zip, copy path.
- Smart search: words are forgiving; filters `type:pdf`, `ext:kt`, `>5mb`, `<200kb`, `older:30d`, `new:7d`, `is:folder`. Chips: Recent, Large, Images, Videos, Audio, Docs, Archives, APKs, Duplicates (Select extras keeps the oldest), Empty folders.
- All slow work (copy, zip, search, scans) runs off the page thread and reports back asynchronously.

## Phone side
- FileOps: listDetailed, SmartQuery/find, space, breakdown, readEditable, deepSize, zipTo (private zip, keeps empty folders).
- FileManagerOverlay: async `req` bridge, `watch`, prefs, copyText, panel().
- FileTools: shareItems (folders/many files -> one zip in app cache, cleaned after a day), ops `sharezip`, `edit`, `empty_folders`.
- Voice (FileVoice + LocalLive): storage, biggest, recent, duplicates, empty folders, sort by X, show/hide hidden, edit X, details of X, share X as zip (on whatsapp), create notes.txt with text ...; folders can now be shared.

## Checked here
- Pure Kotlin (FileOps, FileVoice) compiled with Kotlin 2.0.21 and 36 JUnit tests pass (new: FileManagerV2Test, more FileVoiceTest).
- The page ran in a headless browser with a fake phone: create, edit+save, live external change highlight, duplicates, storage panel, no JS errors.
- NOT compiled here: FileManagerOverlay.kt, FileTools.kt, LocalLive.kt (need the Android SDK). Let the GitHub build confirm. FileObserver may not report changes from some apps on some phones; the manual Refresh in the menu covers that.
