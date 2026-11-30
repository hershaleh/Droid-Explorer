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

## Not done
- 7Z / RAR / TAR (license check first), adding files to an existing archive.
- PDF search/text selection, picture editing, animated GIF, SVG.
- Split panes, per-folder view settings, Selawik font.
- Release signing with a private key; making the repository private (update hosting must move first).
- Root layer (optional, later).
