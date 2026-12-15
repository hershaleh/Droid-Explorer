# Droid Explorer: progress

Last updated at release 0.1.112. Everything below is covered by automated tests (unit and Robolectric) in CI;
none of it has yet been verified on a physical device.

## Done
- Windows-style Explorer shell: navigation pane, address bar, tabs, command bar, details/list/icons views, status bar, Hebrew RTL and English LTR.
- File operations: copy/cut/paste with progress and conflicts, rename, new folder/file, undo, properties, folder options (General, View, Search).
- Recycle Bin: delete moves to a per-volume hidden bin, Restore, Undo, Empty, Shift+Delete for good.
- Archives: ZIP create, extract, browse as a folder (read-only inside).
- Search: Windows-like syntax, content search (text, docx, odt), saved and recent searches, suggestions, name index (SQLite, fills as folders are opened).
- Built-in viewers: pictures, text editor (UTF-8 and Windows-1255), video and music, PDF.
- In-app updates from GitHub Releases.
- Split view with two panes and a shared clipboard.
- Reliable copy: per-file states, fsync, size check before a move deletes the source, stale temp files cleaned.
- Per-folder view and sort, remembered like in Windows.
- Honest name index: each folder records when it was scanned; Folder Options > Search shows coverage and age.
- Interrupted copies continue after a crash only when a note proves the same source; otherwise they start over.
- Prototype: Droid Explorer as a system document provider (one app-owned shared box; smart folders and remote sources come after real-app testing).

## Added after the research round
- Preview pane and Details pane (View menu, wide layout): picture and text preview; type, size, image size, modified, location; audio/video length, artist, album, video size.
- Address bar menu (long press): edit address, copy as text. Tab menu (long press): duplicate, close, close others, close after.
- Storage analysis: treemap by item, breakdown by type, biggest files, and a notice when some folders could not be read.
- Compare: two files (identical or first differing byte) or two folders (same, different, only on one side).
- Clean up: finds empty folders, empty files and temporary leftovers, lets you tick and delete them (to the Recycle Bin when possible).
- Split and join: cut a big file into numbered parts (.001, .002) and join them back; the original is never changed.
- Media info tab in Properties: picture EXIF, song and video tags; JPEG description, author and copyright can be edited (an "(original)" copy is kept).
- App manager: installed apps with size and version, search, extract APK (bundles into a folder), App info and uninstall.
- Sync and backup between two folders: backup, mirror and two-way, with a reviewable plan and a versions folder for anything replaced or removed.
- Download manager: paste URLs, queue (2 at a time), pause, resume with Range, retries, file name from the server, never overwrites. Runs while the app is open (no background service yet).
- WebDAV network locations (OkHttp): list, read, write, rename, delete, basic sign-in; http and https.
- SFTP network locations (sshj): password sign-in, server key remembered on first use and refused if it changes.
- Device information center: device, processor, memory, storage, display, battery, network, sensors; choose sections and save a text report.
- Package info for APK files: name, package, version against the installed one, signer fingerprint, CPU types, permissions; install through Android's installer; bundles (.apks, .xapk) are listed only.
- Redo next to Undo (menu, Ctrl+Y, Ctrl+Shift+Z; Ctrl+Z now undoes); a new action clears the redo history.
- Diagnostics and support: self-tests, a local error history (also records crashes), and a support report in a ZIP that is previewed first, redacted, and never sent automatically.
- First-run guide (welcome, language, theme, access to files, start folder, tour) and saved language and theme choices; language applies on the whole app, Hebrew switches to right-to-left.
- Home screen: favorites, recent files, storage locations and tool shortcuts; each section can be hidden; can be chosen as the start page.
- Task manager: memory, CPU, battery and temperature as Android exposes them, recently used apps (usage access), stop request for ordinary apps, and a read-only process list on rooted phones.
- Updates center: update history (real version changes and checks), open-source components with licenses, settings backup and restore to a text file.
- Activity center: every copy, move, compress and extract is recorded with how it ended, details and unread count; survives restarts and marks cut-off operations.
- Background work: a foreground service with a notification keeps copies, compressions and downloads running with the app in the background, and a finished notice is posted; notification permission is asked once.
- Scheduled tasks: sync/backup and temp-file cleanup that run by themselves through WorkManager, with last and next run, last result, run now, on/off.
- Permissions editor in Properties: tick rights or type the octal number, apply recursively, change owner and group with Root; system areas refused.
- Font manager: opening ttf/otf/ttc shows family, style, weight, scripts (Hebrew etc.), glyph count, license, a live preview with editable text and size, and a personal font collection.
- System files: list of special locations (/system, /data, /storage, /proc ...) with what Android lets the app do in each, opened read-only; "Open with Root" when Root is connected.
- Config editor: syntax colors (JSON, XML, YAML, INI/conf/properties, shell), validity check with the line of the mistake, backup (.bak) before the first save, changes compared to the original, encoding switch, warning for config files.
- Tags: labels on files and folders (Tools menu), a list of every label with its items, show an item in its folder.
- Downloads: speed limit and number of simultaneous downloads can be set in the Downloads window and are remembered.
- Lock: the phone's own screen lock (fingerprint, face, PIN, pattern) can protect the app at start (and after a minute in the background) and the system-files window.
- Permissions editor: the last change made with Root can be undone (back to the previous rights and owner).
- Split-APK bundles (.apks, .xapk, .apkm): the parts that fit the phone (CPU, screen, language) are chosen and installed with Android's installer.
- Pictures: AVIF, HEIF, TIFF and camera raw files (DNG, NEF, CR2, ARW and others) open in the viewer; for raw and TIFF the picture stored inside the file is shown.
- Music and video player: a sound equalizer (bands and presets: flat, bass, treble, vocal, rock), remembered between plays; it depends on the phone offering one.
- Home screen: sections can be moved up and down (order remembered), besides hiding them.
- Search: `tag:name` finds labelled items (also Hebrew `תגית:`); a renamed item keeps its labels.
- Storage analysis: remembers earlier scans of a folder (up to 12, can be switched off) and shows what grew, shrank or appeared since the last scan.
- Automations (Tools menu): rules "files in a folder that match (type, name, size, age) are moved, copied or labelled", with a preview, a run button, ready-made templates, never overwriting, refusing rules without a condition or touching system folders, logged in the activity center. Run by hand for now.
- Scheduled tasks can run an automation rule (kind "Automation rule"), so rules also run by themselves in the background.
- Command line (Tools menu): file commands (ls, cd, find, cp, mv, mkdir, hash, size, tag, rule run...) with history and Tab completion. Not a shell: no programs, no deleting, nothing overwritten, protected folders refused.
- Device backup (Tools menu): saves the app list, install files of user apps and chosen folders (DCIM, Pictures, Documents...) incrementally, never deleting; restore brings back only missing/different files; saved APKs can be installed again. App data is not included (Android does not allow it).
- Share receiver: "Save to Droid Explorer" appears in the Android share sheet; files or text shared from other apps are saved into a chosen folder (remembered), never overwriting.
- Undo history (Tools menu): list of the last 20 undoable actions with what they touched; choosing one undoes it and everything newer.
- Markdown preview in the text editor (.md): headings, lists, quotes, code blocks, simple tables, bold/italic/code.
- Accent colour (Tools menu): nine colours for buttons, selections and links, applied at once and remembered.
- Video player: playback speed (0.5-2x), resume where it stopped, subtitles (SRT/VTT next to the video, on/off), audio track switch, jump back/forward 10 seconds.
- Archive test: right-click an archive > "Test archive" reads every file and verifies it (ZIP, TAR family, 7z, RAR); damaged files are listed; nothing is written.
- Picture viewer: swipe to the next/previous picture, tap to hide the bars, pan limited to the picture, slideshow (3 s), information panel (size, date, dimensions, camera, exposure, ISO).
- Search: wildcards (* and ?, e.g. IMG_*.jpg), matching that ignores accents, Hebrew vowel points and final letters, and ranges (size:10mb..50mb, modified:2026-01-01..2026-03-01).
- Password-protected ZIP (AES-256): "Compress with options" (name, level, password); extracting or testing an encrypted ZIP asks for the password (and asks again if it is wrong). Empty folders are not kept in password archives.
- Create 7z, tar.gz and tar.xz archives (Compress with options > Archive type), with a compression level; they open, test and extract like any archive. RAR cannot be created (licence).
- Search: path: (or folder:) filter, e.g. path:WhatsApp kind:image; the status bar says "2000+" when a search hit its limit.
- Similar pictures (See more): finds pictures that look alike (resized, recompressed, brightness changed) with a visual fingerprint; "keep the largest" helper; never picks automatically; removal goes to the Recycle Bin when possible.
- Media player: shuffle and repeat (off / all / one); without repeat the list now stops after the last track instead of wrapping.
- Cleanup: "Don't suggest again" keeps chosen folders and files out of future clean-up scans (saved list).
- Sleep timer in the media player (off / 15 / 30 / 60 minutes); playback pauses when it ends.
- Item check boxes in every view; Choose details (columns); per-folder view and sort.
- Network locations (FTP, FTPS, SMB): add/edit/remove from This device, passwords encrypted with the Android Keystore, open/copy/move/rename/delete on the server, text files edited on a server are uploaded back.
- Archives: zip (create and extract), 7z and tar/tgz/tbz2/txz (browse and extract, read-only). RAR left out for license reasons.
- Pictures: SVG, animated GIF/WebP (Android 9+).
- Copy journal: a copy or move cut short by the app stopping is offered again on the next start.
- Picture editing in the viewer: crop to a shape and save a copy. ZIP files can be changed from the inside: paste or move files in, new folder, delete, rename.
- Search inside PDF text: a find box in the PDF viewer (jumps between pages that contain the words) and PDF files in the content search. Scanned PDFs have no text layer, so nothing is found in them.
- RAR 2-4 files open and extract like 7z (read-only).
- Rename multiple items (item menu and See more, two or more selected): find and replace, remove characters, letter case, prefix and suffix, numbering, modified date; a preview of every new name, clashes block the button, one Undo reverses the whole batch.
- Checksums tab in Properties (MD5, SHA-1, SHA-256, CRC-32 for one file, calculated on request, with a compare box).
- Find duplicate files (See more): same size, then first block, then SHA-256; keep newest or oldest; one copy of every group always stays; removal goes to the Recycle Bin when possible, with a confirmation.
- Storage analysis: treemap by item, breakdown by type, biggest files, and a notice when some folders could not be read.

## Not done
- PDF text selection (search is done: find in the viewer and `content:` search).
- Selawik font (the Windows 11 font; needs the font files added to the project).
- Changing 7z/tar/RAR from the inside; creating RAR (licence); RAR 5 and password-protected archives.
- Release signing with a private key; making the repository private (update hosting must move first).
- Root: built (browse and change through su, permissions editor with undo) but tested only with a normal shell, never with a real su on a rooted phone.
- Testing on a real device: everything so far ran in simulated tests only. SMB and FTP were never run against a real server (FTP only against a fake one). The document provider was never used by another app.
- Measurements on weak devices (2GB RAM).
- Not built yet: cloud services (Google Drive, OneDrive, Dropbox; need provider credentials and a decision), device-to-device transfer, USB and Android Share options, device backup, Shizuku, OCR, internal terminal and automations, minimising progress windows.
- Not possible or not offered: rolling an app update back (Android does not allow it), a Beta update channel (none exists).
