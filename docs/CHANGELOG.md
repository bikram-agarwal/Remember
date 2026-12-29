## v1.33.0 — Liquid Glass, Full-Screen Critical Alarms & PDF/Text Exports

### ✨ New Features
- **Liquid Glass:** Turn on **Liquid Glass** in Settings → Appearance for refractive glass styling throughout the phone and web apps.
- **Full-screen critical alarms:** Optional full-screen alert that stays front and center until you snooze, silence, or mark it done — instead of getting buried in your notification shade (Settings → Notifications).
- **PDF & plain-text export:** now you can export notes and checklists to `.txt`, or `.pdf` too, in addition to `.md`.
- **In-note search highlighting:** Open the `⋮` menu inside any note or checklist and choose **Search** to search within it with live match counts and next/previous navigation. Opening a note or checklist from Home or History search also highlights matching terms automatically.
- **Jump to top & bottom:** Long notes and checklists now display quick **Jump to top** and **Jump to bottom** controls while scrolling so you can reach either end in one tap.

### 🛠 Improvements
- **Cleaner multi-select actions:** Selecting notes now replaces the bottom nav bar with 4 labeled quick actions (Done, Pin, Archive, Trash), and places Tags, Star, and Export into the FAB menu.
- **Better tablet & landscape layout:** On tablets, unfolded foldables, and landscape screens, you can drag the vertical divider to resize split-view panes, expand or collapse the side navigation bar, and use an adaptive Liquid Glass navigation pill.
- **New scroll-wheel time picker:** Alongside the refreshed clock dial and keyboard input, you can now tap and drag a scroll wheel when setting reminder and snooze times. Your last-used style is saved automatically.
- **Smoother scrolling, swipes & large-note performance:** Reduced stutter when scrolling/swiping notes, and opening or editing long notes (with updated content length limits to keep performance snappy).
- **Material 3 Expressive polish:** Updated fonts, rounded shapes, button animations, cleaner grouped pop-up menus, soft background blur on confirmation and scheduling dialogs, and clearer focus highlights for keyboards and controllers.

---

## v1.32.0 — Encrypted backups, Auto-reset checklists, Delete & sort by tags

### ✨ New Features
- **Encrypted backups:** Protect your backups with optional zero-knowledge password encryption. Enable encryption independently for Cloud, Local, or both backups.
- **Live note or checklist widget:** Place a single note or checklist on your home screen and check or uncheck items — including nested parent/child items and inline Markdown checkboxes — right from the widget without opening Remember.
- **Uncheck all when done:** Checklists with a repeating reminder now have an **Uncheck all when done** option in the reminder picker. Marking the checklist done (in the app or from a notification) resets all items to unchecked for the next cycle.
- **Delete tags:** Permanently delete tags from the tag editor's **Edit mode** or by long-pressing a tag in the Home **Tags** filter menu. The confirmation dialog shows how many notes use the tag and offers a **Show notes** option to review affected notes (including archived and trashed ones) with a bottom bar to confirm or cancel deletion.
- **Sort by Tags:** Sort notes and checklists by their tags, with untagged items at the bottom. When combined with **Group by Tags** in descending order, tag sections also reverse from Z to A.

### 🛠 Improved Features
- **Interactive checklists & rich notes in notifications.** Check off checklist items (including nested subtasks), and read multi-line formatted Markdown notes — alongside cover images — right in your notification shade.
- **Persistent collapsed sections:** Collapsed sections on the Notes tab stay collapsed across app restarts and are preserved in Remember backups.
- **Paired device previews & date chips:** Note cards on paired devices now show formatted Markdown previews (including inline formatting, checklists, and date chips) instead of plain text, and date chips now display a calendar icon and 4-digit year to match the phone app.
- **New brand icons:** Added **Kroger** (also searchable as *QFC* and *Fred Meyer*) and **Google Fi** icons.

### 🐛 Bug Fixes
- **More reliable reminder notifications:** Reminder alarms that arrive slightly early are now delivered or rescheduled instead of being silently skipped, and missing overdue notifications are automatically restored when you open Remember if **Restore notifications** is enabled.
- **Reminder picker edge cases:** Fixed saving and restoring repeating reminders when a rule had missing or out-of-range repeat settings.
- **Missing cover images:** Prevented crashes when extracting adaptive note colors from a cover image whose file is missing or unreadable.

---

## v1.31.1 — Device pairing improvements

### 🛠 Improved Features
- **Overdue reminders:** Stand out more clearly with a red **Overdue** section header and a big reminder bell watermark.
- **Checklist reordering:** Dragging a checklist item on your phone now displays a dashed drop slot while surrounding items fluidly slide out of the way.

### 🔗 Device Pairing Improvements
- Overhauled the note viewer and editor in paired devices to visually match the phone app
- Set or edit a note's notification action directly from a paired device
- Display brand icons and change any note's icon
- Import and export Markdown from a note's menu
- Reorder checklist items via drag-and-drop
- Updated the reminder date and time picker—plus snooze options—to match the phone app, including presets
- Newly created notes automatically scroll into view
- Added a **Notify** button on notes to post a desktop-only notification with formatted Markdown previews, framed cover images, and desktop-supported notification actions.

### 🐛 Bug Fixes
- Fixed an issue on the phone where the fingerprint or face unlock prompt failed to appear when toggling **Include secret notes**.
- Fixed **Access from other devices** appearing unresponsive when the configured port (such as `8765`) is already in use — Remember now automatically falls back to a free port and preserves startup error messages if the server fails to start.

---

## v1.30.0 — Device pairing

### ✨ New Features

Access Remember from any device on your local network, including computers, tablets, and other phones. Work with your notes on a larger screen and type comfortably with a full physical keyboard. Everything syncs instantly between devices — no account or cloud or internet connection required.

- **Full-featured access:** Create, edit, search, sort, filter and view notes and checklists. Markdown live preview, reminders, tags, cover images, and attachments are all supported.
- **Quick device pairing:** Connect in seconds using a one-time PIN or QR code scan. Manage paired devices and remotely sign them out from Settings.
- **Secure by default:** Connections use encrypted HTTPS with a certificate generated by your phone. Secret notes remain hidden unless you explicitly allow access.
- **Desktop reminders:** Get in-page alerts and desktop notifications when reminders are due, with options to snooze or mark them done.
- **Under your control:** Device access is off by default. Enable or disable it from Settings, the Quick Settings tile, or the persistent notification while it's running.

### 🛠 Improved Features
- **Notification channels**: Grouped channels under **Reminders**, **Capture**, and **App** so they're easier to find in Android system settings.

---

## v1.22.0 — Share to Remember, Date chips, Contact actions

### ✨ New Features
- **Share to Remember**: Share text, links, images, or files from any app to Remember to create a new note without leaving what you're doing. 
- **Inline date chips**: Insert interactive date pills into your notes. Tap to change, long-press to jump to your calendar app.

### 🛠 Improved Features
- **Importing several files at once** now selects the new notes, so you can tag, archive, or export them together.
- **Contact notification actions**: Call and text actions show the contact's photo, and Get directions can use a contact's address.

### 🐛 Bug Fixes
- Fixed a crash caused by certain line breaks in pasted, shared, and imported text.
- Fixed a crash when choosing **Send email** as a notification action.

---

## v1.20.0 — Markdown import/export, Drag & drop, Note conversion, Importance sorting

### ✨ New Features
- **Note & checklist conversion**: Convert between list-formatted notes and checklists via the top-right `⋮` menu while preserving titles, reminders, tags, and attachments.
- **Markdown import & export**: From a note's `⋮` menu, use **Import MD** on an empty note or **Export MD** when content is present. You can also bulk-import `.md`, `.markdown`, `.txt`, or Markdown `.zip` archives from **Import → Tasks.org & more**.
- **Bulk Markdown ZIP export**: Multi-select notes and checklists on the Notes home screen and tap **Export** in the floating action bar to save them as a `.zip` archive of `.md` files.
- **Drag-and-drop import**: Drop `.md`, `.txt`, `.zip` (Markdown archives or Remember backups), or `.json` (Google Takeout / Tasks.org backup) files onto the unlocked app window to import them.
- **Manual notification pinning**: Long-press **Notify** in the bottom bar to pin a notification so it restores automatically if dismissed or after a device reboot.
- **Importance sorting & grouping**: Sort or group items by **Importance** on the Notes tab with independent direction controls.

### 🛠 Improved Features
- **Rich-text paste**: Pasting rich text from other apps preserves most of the formatting instead of stripping it to plain text.
- **Redesigned Import screen**: Split into **Google Tasks** and **Tasks.org & more** tabs, supporting `.md`, `.txt`, Markdown `.zip` archives, and Remember backup `.zip` files.
- **Widget & input polish**: Checklist widgets now preview the first unchecked item, and text fields show clearer feedback when title or tag character limits are reached.

### 🐛 Bug Fixes
- Prevented multiline input on checklist item titles on third-party keyboards so pressing Enter advances to the next item.
- Restored softer color saturation across apps.

---

## v1.10.0 Critical reminders, Hide content on cards

### ✨ New Features
- **Critical reminders**: a new level above High for things you must not miss. A Critical reminder rings like an alarm — your alarm tone, at alarm volume, even when your phone is on silent or vibrate — and gets through Do Not Disturb when it allows alarms. It rings for 1 minute (or your chosen duration), then rings again every 15 minutes until you mark it done. See more details in-app. 
- Added an option to hide note and checklist content from note cards while keeping titles and metadata visible (**Note content on cards** in Settings → Notes UI).

### 🛠 Improved Features
- Moved Defaults higher in Settings for better logical ordering.
- Long-pressing a Quick Settings tile now opens Remember instead of the system App Info page.
- In a note's **Behavior** options, Visibility and Importance now have a **?** button that opens the matching Help section. Choices you haven't confirmed yet are still there when you come back.

---

## v1.9.2 Offline version, Reminder duration presets

### ✨ New Features
- **Offline version**: a new build with no internet access at all. It has no update checks and no Google account connection for Tasks import; importing from a Google Takeout or Tasks.org file still works. It installs alongside the other versions and is available from GitHub Releases.
- **Track updates via ObtainX**: add Remember to ObtainX, which then checks for new versions and installs them for you. On the F-Droid version, ObtainX follows its F-Droid listing; on the GitHub and Offline versions, it follows GitHub Releases. If ObtainX isn't installed, it opens the ObtainX website.

### 🛠 Improved Features
- **Reminder/Snooze type** (formerly "Snooze type") now also sets the quick options when you add a reminder. Choose **Timing** for named times (Soon, Later today, This evening…) or **Duration** for lengths of time (30 mins, 1 hour, 6 hours, 12 hours, 24 hours, 7 days). An info button in Settings explains both.
- "Keep reminder notifications until done" is now called **Restore notifications**, with a clearer description of what it does.
- Checkboxes are a little bigger than their text again, and the same size in lists and notes.

### 🐛 Bug Fixes
- Updating from inside the GitHub version no longer downloads the F-Droid version by mistake.
- On the Play Store version, daily and weekly scheduled update checks now actually run.
- If an update check fails (for example, when you're offline), the update screen now says "*Could not check for updates*" instead of wrongly saying "*You're up to date*".
- Typing in notes with live preview no longer interrupts your keyboard's autocorrect and word suggestions.
- The two-panel layout no longer appears on phones in portrait mode.
- Fixed cases where Display size settings made the whole app look too small on some devices.
- Links opened from About (GitHub, Play Store, other apps) open in their own task, so the browser or store no longer shows up as Remember in the recent-apps list.
- Tags no longer split by letter case; each tag keeps one spelling.
- Restoring a backup to a phone with no screen lock no longer locks you out.

---

## v1.8.0 Note defaults, snooze type

### ✨ New Features
- **Defaults** in Settings: choose the default visibility, importance, reminder time, and the recurrence; so new notes and lists start the way you work.
- **Snooze type** in Notifications: use presets (soon, later today, and the rest), or switch to duration and snooze by minutes, hours, or days. Pick a specific time stays available in both modes.

---

## v1.7.0 Import Tasks.org

### ✨ New Features
- You can now import your tasks from Tasks.org app. Descriptions, tags, due times, recurrence, and nested subtasks come through with the tasks.

### 🛠 Improved Features
- High-importance reminders now fall back to an inexact alarm if access is missing or revoked.
- Items in home-screen widgets now fill to the bottom of the widget instead of leaving a padded gap.
- Markdown live-preview and rendering overhauled for better support and stability. 
- Added a Viber brand icon in the icon picker.

### 🐛 Bug Fixes
- In landscape, the import screen uses the same 40/60 two-pane layout as the rest of the app.
- Skip imported / Overwrite now treat trashed notes as gone, so deleting imported notes and importing again creates new notes instead of skipping or rewriting the trash.
- Pinning or adding an attachment no longer wipes an unsaved reminder change.
- Reminders are no longer scheduled for notes that are already done, archived, or in the trash.
- Invalid or broken recurrence rules no longer loop or jump to the wrong date.

---

## v1.6.0 Checklist collapse, Markdown fixes

### ✨ New Features
- Checklists: collapse or expand a parent item's sub-items with a new chevron button, so long nested checklists stay tidy.

### 🛠 Improved Features
- The formatting toolbar now highlights format buttons whenever your cursor or selection is inside that formatting.
- Added 8 new brand icons to choose from: Capital One, Citi, E-Trade, Fidelity, Amazon Luna, Xbox, T-Mobile, and Walmart.
- Refined the search bar's look for a cleaner, more consistent style across Home and the icon picker.

### 🐛 Bug Fixes
- Fixed formatting (bold, italic, underline, strikethrough, code) sometimes breaking or disappearing while typing a space right before its closing marker.
- Fixed an issue where, after editing a note, tapping a note on the home screen would flash the keyboard instead of opening the note.
- Fixed a glitch where a note's picture could flicker or its corners could snap from rounded to square while opening or closing the full-image view.

---

## v1.5.0 Title sort, selected notes widget

### ✨ New Features
- **Selected notes widget**: Display notes and lists on your home screen by category — choose from all notes, starred, pinned, or any specific tag. Multiple widgets can be added to your home screen with independent filters.
- **In-widget filter switcher**: Switch between all, starred, pinned, or tag collections at any time by tapping the new settings gear icon directly in the widget header.

## 🛠 Improved Features
- **Alphabetical sorting**: Sort notes and lists based on Title, A to Z or Z to A.

---

## v1.4.2 Bulk expand/collapse, UI Scale

### ✨ New Features
- Expand or collapse every note group at once from the home toolbar. 
- UI scale in Appearance settings (75% to 125%). Make the whole interface — Text, icons, and spacing — smaller or larger.

### 🛠 Improved Features
- Reminder notifications now display nested checklist items indented under their parent items, preserving the checklist structure.
- Reminder notifications for notes without body text now appear cleanly without generic placeholder text.

### 🐛 Bug Fixes
- Fixed an issue where tapping a note from a home screen widget or reminder notification could fail to open the note and leave the app on the notes list.
- Fixed a visual glitch in dual-pane landscape mode where switching tabs could cause note cards to slide across panes into the editor.
- Several UI fixes for landscape / tablet layout, gesture vs 3-button navigation mode etc. 

---

## v1.3.2 Horizontal line

### ✨ New Features
- Markdown in notes now support rendering `---` as a horizontal line / divider. 

### 🛠 Improved Features
- When there are no overdue reminders, the "Overdue" section is hidden in the homescreen widget, giving more space to the "Upcoming" reminders.
- Scaled down and optically centered the "New note" button icon.
- "Done" button icon and colors are tweaked slightly for better visual balance.

---

## v1.3.1 Pinned notes

### ✨ New Features
- Pin notes to keep them at the top of Home, no matter how you sort or group. 
    - Filter by pinned, pin from the editor or with a swipe, and pin several notes at once from multi-select.
- Star several notes at once from multi-select. Pin and Star stay disabled when everything you selected is already pinned or starred.
- Turn haptic feedback on or off in Settings.

### 🐛 Bug Fixes
- Swiping to unpin, unstar, or reopen works again (i.e. it no longer gets stuck after pin, star, done).
- Fixed a bug where taps were acting like long-press on high density screen phones. 

---

## v1.2.4: Faster same day reminders

### 🛠 Improved Features
- Setting same day reminder is now faster — choose a time and tap Save. Current date is automatically selected.

### 🐛 Bug Fixes
- Removed the edit button from the checklist action toolbar. Tapping anywhere on the body already puts it in edit mode. 

---

## v1.2.2: Reminder presets, check/uncheck all, fixes

### ✨ New Features
- Added one-tap presets for quickly choosing common reminder times.
- Long press any checkbox in notes or checklist to quickly "Check all" or "Uncheck all"

### 🛠 Improved Features
- Backups use less memory and reject unsafe or excessively large archives.
- Cloud backups now use persistent folders and show clearer provider and folder names.
- Restoring settings now warns when backup folders need to be selected again.
- App lock now allows a five-minute grace period when briefly leaving the app.
- Icon and app pickers load more smoothly in the background.
- Directional icons now display correctly in right-to-left languages.
- Material You controls retain better visual separation from card backgrounds.
- Update downloads use safer filenames and clearer in-app feedback.

### 🐛 Bug Fixes
- Fixed archived notes being missing from backups.
- Failed imports no longer leave partially restored notes behind.
- Recurring reminders retain their original schedule after snoozing and restoring a backup.
- Snooze no longer reports success before the change is saved.
- External star, archive, trash, and completion changes no longer overwrite unsaved edits.
- Duplicated and newly attached checklists retain their hierarchy, details, and completion state.
- Two-pane Select all no longer includes notes hidden inside collapsed sections.
- Update checks and background maintenance tasks no longer retry indefinitely.

---

## v1.2.0: Custom fonts, AMOLED toggle

### ✨ New Features
- Import your own font (`.ttf` or `.otf`) from Settings → Appearance and use it across the whole app.

### 🛠 Improved Features
- Pure black (OLED) is now a separate toggle under System or Dark, instead of a fourth theme mode in the picker.

---

## v1.1.9: Quick Tiles, Wearable notifications

### ✨ New Features
- **Quick Settings tiles** — add "New note" and "New list" tiles to your Quick Settings panel to jump straight into creating one.
- **Notifications to wearables** — Reminder notifications can now be mirrored to connected watches/wearables too.

### 🛠 Improved Features
- Long **checklist items** now wrap onto multiple lines instead of being cut off at one line.
- **Big text / large display sizes** are handled far better across the app: settings backup buttons, note timestamps, and the update/notification banners now reflow or resize instead of overlapping or being cut off.
- **Reminder date & time pickers** now fit properly in landscape and at large text sizes.
- **Bottom sheets** are more compact in landscape, and while you're typing the title and buttons step out of the way so the keyboard no longer covers the field.
- An **"unsaved changes" prompt** now guards your edits before discarding — across reminders, tags, bulk tagging, notification actions, and note behavior.

### 🐛 Bug Fixes
- Fixed a bug where editing any item in checklist would make the cursor jump to the end of line. 
- Fixed a bug where collapsing and expanding sections in Notes tab was crashing the app. 

---

## v1.1.7: Image compression, markdown improvements

### ✨ New Features
- Added a "Compress images" setting (on by default)
    - Downscales and compresses new photo attachments and cover photos. 
    - Metadata like GPS location, camera details, and photo date/ratings is also removed from compressed images. 
    - Existing photos and non-image files aren't affected,
    - This can't be undone for a photo once it's been compressed. 
    - Animated GIFs/WebPs are left untouched so they don't lose their animation, and a photo is only compressed if doing so actually makes it smaller.
- After the app updates, it now opens the changelog for you automatically.

### 🐛 Bug Fixes
- Fixed the app freezing or lagging when pasting or typing a large amount of text into a note.
- Improved markdown live preview and on-save render. 
- The onboarding permissions screen background now blends with the app's theme instead of always showing a solid color.

---

## v1.1.6: Snooze improvements

### 🐛 Bug Fixes
- **Preserve Recurring Schedules:** Snoozing a recurring reminder no longer overwrites its original baseline time with the snooze time.
- **Snooze Status Visibility:** Added a dedicated indicator to the reminder row and sheet to show exactly when a snoozed alert is pending.

### 📦 Others
- First F-Droid version in release.

---

## v1.1.4: Hourly reminders, widget improvements

### 🛠 Improved Features
- **Open Remember from links.** The app now responds to `remember://` links, so deep-links work properly.
- **Quick Capture widget reads better at small sizes.** On narrow widgets the header and buttons now use shorter labels so text no longer overflows or wraps.
- **Tidier reminder notifications.** A note with multiple due reminders now shows a single notification instead of one per reminder.
- **More detailed diagnostics report**, including display/font-scale info and a summary of your installed widgets — handy when reporting an issue.

### 📦 Others
- GitHub releases are now build-attested using GitHub Actions, for better supply chain security and your peace of mind.

---

## v1.1.2: Hourly reminders, widget improvements

### ✨ New Features
- **Hourly reminders.** New option to set hourly reminders for a note.

### 🛠 Improved Features
- **Widgets now cap font scaling.** If the device is using huge display / font size, the widget will now cap the font scaling to prevent text from overflowing the widget bounds.
- **Reduced app size** by removing unnecessary app bundles, making the app lighter and more efficient.

---

## v1.1.1: Landscape / tablet layout, grid view, multi-reminders

### ✨ New Features
- **Landscape and tablet support.** The app now adapts to landscape and larger screens — notes, history, and settings can show a side-by-side list-and-detail view.
- **List and Grid views.** The app now also offers a two-column mosaic layout for the notes.
- **Multiple reminders per note.** Add up to three reminders to a single note, each with its own time and repeat schedule.

### 🛠 Improved Features
- **More complete backups.** Backups now also save your reminder settings, quick-capture settings, update preferences, and all reminders on each note.
- **Clearer, consistent confirmation dialogs** across delete, clear, and unsaved-changes prompts, with destructive actions clearly marked.
- **More detailed diagnostics report**, including your settings, storage space, and permission/alarm status — useful when reporting a problem.
- **Smoother background shading** with a finer intensity range.
- **Remember collapsed state** of different section in settings page.

### 🐛 Bug Fixes
- Background update checks no longer crash and retry safely when the network is unavailable.
- Fixed a bug that was preventing list items from being drag-n-dropped for reordering. 

---

## v1.0.4: Checklist item notes, time format

### ✨ New features
- Add notes to individual checklist items.
- Imported Google Tasks lists now keep task notes with their matching checklist items.
- `Created` and `Updated` timestamps are now shown at the bottom of every note / checklist.

### 🧾 Misc
- Backups and restores now preserve checklist item notes.
- Existing checklist data upgrades cleanly with support for item notes.
- App now follows system time format (12 hours / 24 hours)

---

## v1.0.2: Launch of **Remember**

### ✨ Features
- **Notes and lists**: Rich Markdown notes and nested checklists, both with reminders, tags, attachments, pictures, and notification actions.
- **Reminders that stick**: Re-posts dismissed reminder notifications until the note is marked done — accidental swipes don't make you miss things.
- **Notification actions**: Add a custom action button (call, message, email, directions, open link, open app, copy, share) directly to any reminder notification.
- **Recurring reminders**: Daily, weekly, monthly, yearly — plus calendar-grade patterns like "the last Friday of every month," with an end date or occurrence count.
- **Snooze and high-importance**: Human-readable snooze presets; opt-in heads-up alerts, system alarm level reminders.
- **Organise**: Tags, star, archive, trash, full-text search (including archived and trashed), multi-select bulk actions, and a History tab.
- **Widgets and quick capture**: Agenda, Starred, and Quick capture home-screen widgets; persistent quick-capture notification shortcut.
- **Google Tasks import**: Import from a connected account or a Takeout JSON file — as individual notes, grouped notes, or native checklists.
- **Backup**: ZIP export with optional embedded media, cloud folder support (Google Drive, Dropbox, etc. via SAF), and auto-export on change or on a daily schedule.
- **Theme engine**: Material You, eight color presets, custom hex, nine palette styles, gradient, forsted blur, enhanced shading, black OLED mode, and hero images on cards.
