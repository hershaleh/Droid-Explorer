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

## Not done
- Archives: 7z and tar (gz, bz2, xz) can be browsed and extracted (read-only; Apache Commons Compress). RAR is left out for license reasons. Adding files to an existing archive is not done.
- PDF search/text selection, picture editing. (SVG and animated GIF/WebP are done; animation needs Android 9+.)
- Selawik font.
- Copy journal: a copy or move cut short by the app stopping is offered again on the next start (files that already arrived whole are skipped). Still to measure: tests of the document provider against real apps, measurements on weak devices (2GB RAM).
- Release signing with a private key; making the repository private (update hosting must move first).
- Root layer (optional, later).

- Preview pane (View > Preview pane, wide layout): shows the selected picture or short text file, otherwise icon and details. Off by default. Not yet: previews for PDF/video.
- Address bar menu: long press shows Edit address / Copy address as text.
- Tab menu: long press a tab for Duplicate / Close / Close other tabs / Close tabs after.
- Item check boxes now work in all views (Details, List, Tiles, Large icons).
- Details pane (View > Details pane, wide layout): type, size, image dimensions, modified, location of the selected item.
- Media properties in the Details pane: title, artist, album, length, video size.

- Still missing against Windows: network drive mapping (FTP/SMB) only. Everything else in the parity table is done (simulated tests only, not yet checked on a real device).
- Network core (not in the UI yet): FTP/FTPS client, streaming copy engine between device and server, net:// paths. Tested against a fake FTP server.
- Network locations in the UI (FTP/FTPS): add/edit/remove from This device; saved with Keystore-encrypted passwords; open, copy, move, rename, delete on the server. Files opened from a server are downloaded to a temporary copy (a text file edited there is uploaded back when the editor closes).
- SMB (Windows shares) via smbj added to the network dialog. Not tested against a real server (no SMB test server available in CI): needs a check on a device.
