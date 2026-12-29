# Remember Help Guide

## Getting started

### Notes vs. lists
- Use a **note** for free-form content such as details, instructions, links, or longer context.
- Use a **list** when you have items or steps to check off, such as a grocery list or a set of chores.

### Creating notes and lists
You can create a note or checklist from inside Remember or while using another app:

- On the Notes tab, tap the `+` create button and choose **Note** or **Checklist**.
- Use a launcher shortcut, home-screen widget, or the **Quick capture notification** to start one without opening Remember. Enable the notification in Settings.
- Share text, a link, an image, or a file from another app to Remember. You can also open supported files with Remember. See **Add content from other apps and files**.
- To move data from another service or restore a Remember backup, see **Bring your existing data**.

### What you can set on a note or list
Each note and list can have an icon, tags, a reminder, a notification action, an importance level, a visibility setting, a picture, and attachments.

Pictures appear as cover images on cards and in reminder notifications. Attachments stay connected to the note they belong to.

### Note formatting
Notes support Markdown-style formatting, including:
- Headings, **bold**, *italic*, <u>underline</u>, and ~~strikethrough~~
- Bulleted, numbered, and checklist lists
- Quotes, `inline-code`, code blocks, links, and dividers

Notifications preserve your note's Markdown formatting — alongside its cover image if one is set.

Text copied from a web page, email, or document keeps its formatting when pasted into a note, except for tables. Text dragged in from another app, or pasted from your keyboard's clipboard suggestions, arrives as plain text.

**Date chips**
Date chips are tappable dates, such as `08/15/2027`, that you can add anywhere in a note. They help you keep track of dates without setting a full reminder.

- **Insert:** Tap the calendar icon in the formatting toolbar and choose a date, or select an existing date in your text to turn it into a chip.
- **Update:** Tap a chip to change its date in the picker. You can also edit its text directly; it turns back into a chip after you pause typing.
- **More actions:** Long-press a chip to **Change date**, **Open in Calendar**, or **Copy date**.

Date chips are stored as ordinary Markdown links, so they survive export and import.

### Checklists
Checklists contain checkable items that you can reorder. They support one level of nesting, so you can indent items under a parent to group related subtasks.

Checking a parent item checks its children. If every child under a parent is checked, the parent checks itself too.

You can separate completed items from active ones and add brief context text to each item.

### Long notes, navigation, and content limits
While scrolling a long note or checklist, **Jump to top** and **Jump to bottom** buttons appear in the bottom corner so you can jump to either end in one tap.

To keep notes fast and responsive on your phone and paired browsers, Remember enforces generous content limits and shows a subtle character counter as you get close:
- **Title:** up to 200 characters
- **Note body:** up to 30,000 characters
- **Checklists:** up to 500 items, with up to 500 characters per item title and 5,000 characters per item's details

### Converting between notes and checklists

Use the top-right `⋮` menu to convert an existing note into a checklist or a checklist into a note.

**Convert to checklist** appears on notes whose body contains only list items: Markdown checkboxes (`- [ ]` or `- [x]`) or plain bulleted or numbered items (`-`, `*`, `+`, or `1.`). Up to one level of nesting and optional indented detail lines are supported. If the note contains headings, code blocks, quotes, tables, dividers, or regular paragraphs, this option is hidden so formatting isn't lost.

**Convert to note** is available on any checklist. It converts the items into Markdown checkbox syntax (`- [ ]` or `- [x]`) inside a standard note, preserving checked state, one-level nesting, and item details.

Conversion preserves the title, star state, reminder, tags, importance, visibility, icon, picture, attachments, and notification action.

## Add content from other apps and files

Save text, links, images, and files to Remember directly from other apps, without interrupting what you're doing.

### Share or open a file with Remember

**Share** is the most flexible option. In another app, tap **Share** and choose **Remember**. You can share selected text, links, web content, one or more images, or any type of file.

**Open with** is available only when opening a single file with one of these extensions: `.md`, `.markdown`, `.txt`, `.zip`, or `.json`. You'll find it in file managers and other apps that offer an *Open with* action.

When in doubt, use **Share**. It accepts more content types and lets you review and edit content before saving.

What happens next depends on the content type. See **How incoming files are handled** below.

### How incoming files are handled

Remember recognizes certain file types and handles them automatically:
- **One Markdown or text file** (`.md`, `.markdown`, or `.txt`): Creates a note, or a checklist if the file contains only checklist items, and opens it in the editor.
- **Multiple Markdown or text files** (`.md` or `.txt`), or a Markdown `.zip`: Imports the files together and opens the Notes tab with the new notes selected and scrolled into view, ready for a bulk action.
- **Remember backup `.zip` or `.enc`:** Asks whether to **Import** (merge) or **Restore** (replace everything) — prompting for your backup password first if the file is encrypted — then opens the Notes tab. See **Importing or restoring a Remember backup**.
- **Google Takeout or Tasks.org `.json`:** Opens the Import screen with the file loaded. See **Importing from Google Tasks** or **Importing from Tasks.org**.
- **Other files** (PDFs, documents, audio, video, and so on): Opens the **Save to Remember** sheet with the files attached. For a single file, its name becomes the note title.

A `.zip` or `.json` file that isn't a recognized Remember backup, Markdown archive, or supported import file is treated as an attachment.

**File limits and batches**
- Each Markdown or text file must be non-empty, under 512 KB, and at most 30,000 characters.
- Each attachment can be up to 100 MB.
- If any file in a batch can't be imported as a note, the entire batch is offered as attachments instead of being split into separate imports.

### Save to Remember

When you share text, links, web content, images, or files that are treated as attachments, Remember opens the **Save to Remember** sheet over the app you're currently using.

Before saving, you can:
- Edit the **Title** and **Content**. Shared web content keeps its formatting, just like pasted content.
- Add a **Reminder**, **Tags**, and **Importance**.
- Attach a single image or use it as the note's **Banner**. If you share multiple images, they're attached automatically.

Choose what happens next:
- **Save** creates the note and replaces the sheet with a confirmation showing how it will look in your list. Choose **Close** to return to the previous app or **Open note** to jump into the editor.
- **Open in editor** saves the note and takes you directly to the full editor.
- **Cancel**, or swiping the sheet away, discards everything without saving.

### Drag and drop files

On tablets, foldables, ChromeOS, or Android split-screen/multi-window, you can drag files from a file manager or another app onto the unlocked Remember window.

Files are handled like shared files, with these differences:
- Files that can't be imported as notes get attached to a new note. 
- Dropping multiple Markdown or text files, or a Markdown `.zip`, shows how many notes were imported and selects them on the Notes tab.
- File drops are disabled while a note or checklist is in edit mode, so dragged text can go into your content instead. Switch to view mode or return to the notes list to drop files.

### Importing and exporting notes

Remember supports importing `.md`, `.markdown`, and `.txt` files (up to 512 KB and 30,000 characters each) and exporting notes or checklists as **Markdown (`.md`)**, **Plain text (`.txt`)**, or formatted **PDF (`.pdf`)**.

**Import multiple files**
1.  Tap `+` → **Import**.
2.  Switch to the **Tasks.org & more** tab.
3.  Tap **Choose files** and select `.md`, `.markdown`, or `.txt` files, or a `.zip` archive containing them.

Each file's name, without its extension, becomes the title of the new note or checklist.

**Import into a new note or checklist**
1.  Open a new, empty note or checklist.
2.  Tap the top-right `⋮` menu.
3.  Choose **Import MD** and select a file.

**Export a single note or checklist**
Open a note or checklist with content, tap `⋮` → **Export**, and choose a format:
- **Markdown (`.md`):** Preserves Markdown formatting and checklist syntax.
- **Plain text (`.txt`):** Clean, readable text without Markdown syntax.
- **PDF (`.pdf`):** Formatted document for sharing or printing, including your cover image, tags, and interactive checklist boxes.

**Export multiple notes or checklists**
1.  On the Notes tab, long-press an item to enter multi-select mode.
2.  Select the items you want to export.
3.  Tap the `⋮` FAB → **Export**, then choose **Markdown**, **Plain text**, or **PDF**.

Remember creates a `.zip` archive containing one exported file for each selected item.

### Troubleshooting sharing and file imports

**Remember isn't listed in Open with**
Open with is available only for a single file with a supported extension: `.md`, `.markdown`, `.txt`, `.zip`, or `.json`. Use **Share** for other file types or multiple files.

**A Markdown or text file won't import**
The file must be non-empty, under 512 KB, and at most 30,000 characters. Remember displays an error explaining why it couldn't import the file and returns you to the app you were using.

**An attachment isn't being added**
Files over 100 MB, or files that the sending app doesn't allow Remember to read, are skipped with a message. Try sharing the file again or attaching it from inside a note.

## Organization

### Tags, stars, pins, archive, and trash

These features help you keep your notes organized:
- **Tags** group related notes and lists so you can filter, sort, and group them quickly. You can rename, recolor, or permanently delete tags from the tag editor's **Edit mode** (or by long-pressing a tag in the Home **Tags** filter menu). Before deleting, Remember shows how many notes use the tag and lets you tap **Show notes** to review all affected items, including archived and trashed ones.
- **Star** marks important items so they're visually distinct.
- **Pin** keeps an item at the very top of the Notes tab.
- **Archive** removes an item from the active list without deleting it.
- **Trash** holds items you intend to remove.

### Pinning

Pinned notes and lists appear in a **Pinned** section at the very top of the Notes tab. This section stays at the top regardless of how you sort or group the list.

Pinning controls placement; starring marks a favorite. They're separate features, and you can use both on the same item.

- Pin or unpin an item from its bottom bar, by swiping a card right (Pin is the first reveal action by default), or by selecting multiple items and choosing **Pin** in the selection bar.
- Searching or filtering can hide a pinned item because those actions narrow the contents of the list. Changing the sort or grouping does not hide it.
- Marking a pinned item done moves it to the **Done** section at the bottom. It stays pinned, so it returns to the top if you mark it not done again.
- Duplicating a pinned item does not pin the copy.

### Sorting and grouping

Use the **Sort** and **Group** chips on the Notes tab to organize notes and checklists.

- **Sort** orders items by **Reminder**, **Created**, **Modified**, **Importance**, **Tags**, or **Title**, with a direction toggle (for example, Soonest / Farthest or A to Z / Z to A). Sorting by **Tags** compares each note's tags in the order they appear on the card (first tag, then second tag, and so on) and keeps untagged items at the bottom.
- **Group** organizes active items by **None**, **Date**, **Tags**, **Type**, or **Importance**.

### Search

Search checks titles, note bodies, tags, and checklist items, including matches in archived and trashed notes. Matching text is highlighted on result cards and automatically highlighted when you open a note or checklist from search.

To search inside a specific note or checklist at any time, open its top-right `⋮` menu and choose **Search**. You'll see a live match counter (such as `1/5`) with previous/next buttons to jump between matches.

### Finding archived or trashed notes

Archived and trashed notes are intentionally hidden from the main Notes tab.

Open the **History** tab to review them. Search is also useful when you're looking for a specific item you archived or trashed.

### Marking something done

Marking a note or list done moves it out of your active work and into the **Done** area.

- For a one-time reminder, marking the item done clears its reminder notification.
- For a recurring reminder, marking it done advances it to the next scheduled occurrence. If there is no future occurrence, the item moves to Done like a one-time reminder.

## Reminders

### How reminders work

Add a reminder date and time to any note or list. When the time arrives, Remember posts a notification. Tap the notification to open the item directly.

The reminder sheet's quick chips follow **Preset type** in Settings → Notifications:

- **Timing** offers named times, such as Soon, Later today, and This evening.
- **Duration** offers time spans, such as 30 minutes, 6 hours, 12 hours, and 7 days.

Reminder notifications can include the title, formatted multi-line note content or interactive checklist items, a picture, **Snooze**, **Mark as done**, and one custom action button.

For unlocked checklists with Normal visibility, expanding the notification shows up to 6 unchecked items (preserving one level of nesting) with a progress and overflow summary. Tap a checkbox to check an item off directly from the notification shade — parent/child cascading works just like in the app — or tap the item text to open the checklist in Remember.

### Importance: Low, Normal, High, and Critical

Importance controls how noticeable a reminder is when it fires. It does not control when it fires.

- **Low:** Silent, with no status bar icon or vibration.
- **Normal:** Uses the standard notification sound. Vibration is off by default; to turn it on, edit the **Reminders (Normal)** channel in Android System Settings.
- **High:** Appears as a heads-up banner with alarm-level timing priority. Use it when a reminder needs to be immediately noticeable.
- **Critical:** Re-alerts every 15 minutes until you snooze it, mark it done, or lower its importance. Overdue items ring together, and swiping the notification away does not stop repeats. Opening the notification shade quiets an active alert early.

**Critical** reminders have two alert modes:
- **Alarm Mode:** Acts as a full system alarm using your alarm volume and tone. Plays for the duration you set (30 seconds, 1, 2, or 5 minutes), then repeats every 15 minutes. Overrides silent and vibrate modes, and works during Do Not Disturb if DND allows alarms.
- **Chime Mode (Single chime):** Plays your High-importance notification sound once every 15 minutes. Respects silent mode.

To switch modes or change the alarm duration, go to Settings → Notifications → **Critical reminder type**. To customize the sound, edit the **Reminders (Critical)** channel in Android System Settings.

**Full-screen Critical alerts (optional):** Turn it on in Settings → Notifications to show a full-screen alert over the lock screen whenever a Critical reminder fires or repeats.
- **Actions:** Mark done, snooze, open the note, or silence the alarm (including with the volume buttons). Multiple overdue reminders appear in one scrollable list.
- **Appearance & privacy:** Follows your **Visibility / App lock** settings. Private and locked notes hide body text, cover images, and tags; Secret notes hide the title as well.
- **Android 14+:** On Play Store installs, enabling the toggle may prompt you to allow **Full screen notifications** in Android System Settings.

### Recurring reminders

Reminders can repeat daily, weekly, monthly, or yearly. You can end a recurrence on a specific date or after a set number of occurrences.

When you mark a recurring reminder done, Remember advances it to the next scheduled occurrence. If there is no future occurrence, the item moves to Done.

For checklists with a repeating reminder, you can also turn on **Uncheck all when done** in the reminder picker. Marking the checklist done (in the app or from a notification) resets every item to unchecked so it's ready for the next cycle.

### Restore notifications

**Restore notifications** is a Settings option for persistent reminders. When enabled, a dismissed reminder notification comes back immediately if its note or list has not been marked done.

### Pinning notifications

You can manually pin a note or list's reminder notification from its bottom bar.

A manually pinned notification stays active, is automatically restored if dismissed, and returns after your device restarts. It remains pinned until you unpin it or mark the item done.

### Reminder summary

The **reminder summary notification** is a quiet, persistent overview of overdue and upcoming reminders.

It makes no sound and works as a status panel you can glance at without opening Remember.

### Notification permission and reliability

Android requires notification permission before Remember can post reminder alerts, snooze actions, and quick capture notifications.

The Notifications section in Settings shows the permissions available on your device. Some devices also expose a background or battery reliability option. Granting it makes reminders less likely to be delayed by battery optimization. The exact options vary by Android version and manufacturer.

### Snooze

Snooze moves a reminder to a later time without opening the app.

The snooze sheet follows **Preset type** in Settings → Notifications:

- **Timing** offers named times, such as soon, later today, this evening, tomorrow, and next week.
- **Duration** offers 1--60 minutes, 1--24 hours, or 1--30 days. Choose a number and unit, then tap **Snooze**.
- **Pick a specific time** remains available in both modes, with a date and time picker.

### Troubleshooting reminders

**Not getting reminders**

- Check that Android notifications are allowed for Remember.
- Confirm that the note or list still has a reminder set.
- Check whether the item was marked done, archived, or moved to trash.

**A reminder appeared late**

- Android can delay apps because of battery saver or sleep restrictions.
- Go to Settings → Notifications and enable the reliability options shown on your device.
- If your device offers a background or battery exception for Remember, allow it.

## Notification actions

### How notification actions work

Notification actions are buttons you can attach to a reminder notification. They let you act on a reminder directly. For example, a reminder to call someone can show a call button in the notification.

You can add one custom action per note. Reminder notifications always include **Snooze** and **Mark as done**, regardless of whether you add a custom action.

Available actions include:
- Call, message, or email
- Directions
- Open a link, app, or shortcut
- Copy to clipboard
- Share content

Some actions hand off to another app. For example, calls may open the phone app, directions may open a maps app, and links may open a browser. This is expected.

If the target app is missing or the action data is invalid, the action won't run.

### Troubleshooting notification actions

- Check that the action data is valid: phone number, email address, URL, address, app, shortcut, or text.
- Make sure the required app is installed for call, directions, email, and link actions.
- Secret visibility can prevent note content from being used as action data. Check the note's visibility setting.

## Widgets and quick capture

### Available widgets

Remember offers these home-screen widgets:
- **Agenda widget:** Shows overdue and upcoming reminders.
- **Selected notes widget:** Shows notes and lists you choose: all, starred, pinned, or a selected tag.
- **Live note or checklist widget:** Shows a single note or checklist on your home screen. Check and uncheck checklist items (including nested parent/child items) or inline Markdown checkboxes directly in the widget without opening Remember, and mark active reminders done from the header. Tap the gear button on the widget anytime to switch notes.
- **Quick capture widget:** Provides buttons to create a new note or list directly from the home screen.

### Quick capture notification

The **Quick capture notification** is a persistent shortcut for creating a note without opening Remember.

Enable it in Settings. It's useful when you often need to capture something while doing something else.

### Troubleshooting widgets

- Secret notes do not appear in widgets.
- Private notes appear with their content hidden.
- Widgets show active items only; archived and trashed items do not appear.
- The Agenda widget shows reminder items due now or within the next 7 days, not every note.

## Customization

### Appearance

**Theme mode**
Choose **System**, **Light**, **Dark**, or **Black**.

Black uses a true black background rather than dark grey, which can look sharper on OLED screens. It also disables gradient and enhanced shading because those effects are designed for non-black backgrounds.

**Color source**

- **Material You** uses colors from your wallpaper on Android 12 and above. The colors update automatically when your wallpaper changes.
- **Presets** offers eight hand-tuned schemes: Forest, Ember, Grove, Honey, Ocean, Iris, Dusk, and Berry.
- **Custom color** lets you enter any hex value. You can save multiple custom colors and switch between them.

**Palette style**

Palette style controls how Material 3 expands your seed color into a full palette. The same seed color can look quite different depending on the style.

Available styles: Tonal Spot (default), Vibrant, Expressive, CMF, Rainbow, Fruit Salad, Neutral, Monochrome, Fidelity, and Content.

Palette style applies to presets and custom colors. Material You manages its own palette.

**Visual effects**

- **Gradient background** blends your primary color into the background for tinted depth rather than a flat surface. Disabled in Black mode.
- **UI scale** makes the whole interface smaller or larger (75% to 125%). Text, icons, and spacing change together.
- **Surface shading** adjusts how strongly theme colors tint surfaces. Disabled in Black mode.
- **Progressive blur** adds a gradual blur at the top and bottom edges as content scrolls underneath.
- **Liquid Glass** (Android 13+) applies curved, refractive glass styling to floating bars, adaptive landscape navigation rails, sheets, menus, dialogs, and full-screen Critical alerts, and automatically syncs to paired browsers.

### Notes UI

- **Adaptive note themes** tint the note page with color taken from its cover image.
- **Cover image on cards** displays a note's picture as a soft background on its card, not just inside the note.
- **Note content on cards** displays the note body or list items on the card.

### Defaults

**Defaults** in Settings controls how new notes and lists start, so you don't have to change the same options every time.

- **Default visibility** and **Default importance** apply to every new note and list.
- **Default reminder time** sets the time of day used for new reminders.
- **Default recurrence** sets the repeat rule preselected when you turn on repeat for a reminder.

Changing a default does not change notes and lists you've already created.

### Swipe actions

Remember has two swipe modes.

**Reveal mode** (default)

Swiping a note reveals action buttons instead of immediately performing an action.

Each direction (right and left) has three slots, giving you six configurable actions. Long-press and drag an action to swap its position with another slot.

The default layout is:
- **Right swipe:** Pin, Star, Duplicate
- **Left swipe:** Mark done, Archive, Trash

Reveal mode uses six of the seven available actions. Its editor rearranges the six actions already shown; it doesn't swap in a different action. **Edit** is left out of the default layout because it's already one tap away inside the note. To use Edit as a swipe action, switch to Direct mode.

**Direct mode**

Swiping immediately performs one action, with no intermediate step. You can choose one action for each direction.

This is useful when you want to perform a particular operation as quickly as possible. The defaults are:

- **Right swipe:** Pin
- **Left swipe:** Trash

These are the same as the first actions in the default Reveal mode layout.

**Available actions**

Both modes support Pin, Star, Duplicate, Mark done, Archive, Trash, and Edit.

Haptic feedback at swipe thresholds can be turned on or off independently of the swipe mode.

## Bring your existing data

Moving from another service, or restoring a Remember backup? Start here.

To create a note from a file, link, or share from another app, see **Add content from other apps and files** under Getting started.

### Importing from Google Tasks

Remember can import tasks from Google Tasks in two ways: by signing in directly or by loading a Google Takeout file.

Both methods are strictly read-only. Remember never edits, completes, or deletes anything in Google Tasks.

**Option 1: Connect Google (requires internet)**

1.  On the Notes tab, tap `+` → **Import**.
2.  Open the **Google Tasks** tab and tap **Choose Google account** (or **Continue as ...** if you've signed in before). Grant read-only access.
3.  Once your tasks load, search, filter by task list, and check or uncheck individual tasks.
4.  Choose how to create the tasks in Remember:
    - **One note per task:** Creates a separate note for each task, including its title, notes/details, and due date/reminder.
    - **One note per list:** Combines all selected tasks from each list into a single note.
    - **List as checklist:** Turns each task list into an interactive checklist in Remember.
5.  Tap **Import** to add the selected items.

**Option 2: Google Takeout (no sign-in required; works in the Offline flavor)**

1.  On the **Google Tasks** tab, tap **Open Google Takeout**, tap **Next step**, and then **Create export**.
2.  Check your email for Google's download link, download the archive, and extract it on your device.
3.  Return to Remember's Import screen, tap **Choose JSON file**, and select `Tasks.json` from the extracted Takeout folder.
4.  Review your tasks, choose an import mode (**One note per task**, **One note per list**, or **List as checklist**), and tap **Import**.

### Importing from Tasks.org

1.  In Tasks.org, open **Settings** → **Backup** and create a backup. This saves a `user….json` file to your device.
2.  In Remember, tap `+` → **Import** and switch to the **Tasks.org & more** tab.
3.  Tap **Choose files** and select the saved `user….json` backup file.
4.  Search and filter by list, then choose whether to **Skip imported** or **Overwrite imported**. Select an import mode (**One note per task**, **One note per list**, or **List as checklist**) and tap **Import**.

### Importing or restoring a Remember backup

You can create, import, and restore Remember backup `.zip` and encrypted `.enc` files from Settings → **Backup**.

You can also load a backup `.zip` or `.enc` directly from **Tasks.org & more** → **Choose files**, or by dragging and dropping it onto Remember.

**Encrypted backups (optional)**

Turn on **Encrypt backups** in Settings → **Backup** to protect backups with a zero-knowledge password. Encrypted backups are saved as `.enc` files instead of `.zip`.

- Choose whether **Cloud**, **Local**, or both configured backup folders receive encrypted backups.
- Automatic app-exit and daily scheduled backups continue running silently without asking for your password each time.
- You can change your backup password or turn off encryption at any time in Settings → **Backup**; changes apply to future backups only, and existing `.enc` files still require the password they were created with.
- **Store your password safely:** Remember does not store your plaintext password and cannot recover it. If you lose the password, encrypted backups cannot be decrypted.

**What a backup includes**

Backups include notes, lists, checklist items, tags, reminder details, visibility, importance, icons, actions, archive/trash/done state, attachment metadata, and app settings.

Enable **Include media in backup** to embed pictures and attachment files in the backup. The file will be larger, but images and attachments can then be restored on another device.

**Import vs. restore**

- **Import backup** adds the backup's notes to your existing collection. Importing the same backup again creates duplicates. Use Import when you want to merge data.
- **Restore backup** replaces all current app data with the backup. This is destructive: current notes and lists are wiped before the backup loads. Use Restore when you want to replace your data, not add to it.

**If media is missing after restore**

The backup may not have included media files. If media was stored only as file links, those links may not resolve on a different device. For future backups, enable **Include media in backup**.

### If an import fails

- **Connect Google:** Check your internet connection, or try **Switch account** if sign-in or consent fails.
- **Google Takeout JSON:** Select the `Tasks.json` file from an extracted Google Takeout archive.
- **Tasks.org JSON:** Select the `user….json` backup file created by Tasks.org.
- **Other JSON files:** Remember doesn't import arbitrary JSON files as tasks. When you share or drop an unsupported JSON file, Remember offers to attach it to a new note instead.
- **ZIP files:** A `.zip` that isn't a Remember backup and doesn't contain Markdown files can't be restored. When you share or drop it, Remember offers to attach it to a new note instead.

## Privacy and security

### Where notes are stored

Remember stores notes on your device in a local database. The database is not encrypted; data is stored in plaintext. Android's app sandboxing prevents other apps from accessing it, but the data itself is not encrypted at rest. For exported backups, you can enable optional zero-knowledge encryption in Settings → **Backup** so backup files are stored as password-protected `.enc` archives.

Remember supports Android Auto Backup. Your notes, lists, tags, and settings are automatically backed up to your Google account and restored when you reinstall the app on a new device.

Attachments and pictures are not included in Auto Backup. To transfer those too, use Remember's in-app backup with **Include media in backup** enabled.

### Visibility: Normal, Private, and Secret

Visibility controls what appears in notifications, full-screen critical alerts, and widgets. It is not a sharing or encryption setting.

- **Normal:** The title and note content can appear in notifications, full-screen critical alerts, and widgets.
- **Private:** Hides body content, cover images, and tags from notifications, full-screen critical alerts, and widget previews.
- **Secret:** Hides both the note title and body from notifications and full-screen critical alerts, and keeps the item out of widgets entirely.

### App lock

App lock requires your device lock, or biometrics if your device supports them, to open Remember.

It helps prevent casual access to the app but does not encrypt the underlying data.

## Device pairing

### What is device pairing?

Device pairing lets you access your Remember notes/checklists in a browser on another device, such as a computer, tablet, or another phone, as long as both devices are connected to the same local network.

To connect:
1. Open Remember → Settings → Device pairing.
2. Turn on **Access from other devices**.
3. Open the displayed **Browser address** on your other device.
4. Enter the **Pairing PIN** when prompted.

Remember supports both HTTP and HTTPS connections. HTTPS is default & recommended because it encrypts communication between devices.

Device pairing is off until you turn it on, and nothing goes through the internet: your phone serves the page, and your notes stay on your phone. Other ways to start and stop it:
- The **Device pairing** tile in Quick Settings.
- The notification Remember shows while it's running. It has **Stop**, **Share URL**, and **Share PIN** buttons.

If you leave it on, Remember turns it back on the next time the app starts or opens, for example after a restart. On newer Android versions, Remember may ask to allow local network access. Allow it, or other devices can't reach your phone.

**The Pairing PIN works once.** After a browser connects, Remember makes a new PIN. To get a new one at any time, use the refresh button next to the PIN. After five wrong PINs in a row, the PIN is locked for 30 seconds, and for longer with each further wrong try (up to five minutes).

The address uses port 8765 unless you change it: use the edit button next to the **Browser address**.

### Connect with a QR code

Instead of typing the Pairing PIN, you can scan a QR code. There are two ways, depending on which device shows the code.

**Scan your phone's code with the other device**

1. In Remember, open Settings → Device pairing and tap the QR code button next to the **Browser address** (or next to the **Pairing PIN**, when the address is too long to share its row).
2. Scan the code with the other device's camera and open the link it finds.
3. The Browser address opens and signs in with the Pairing PIN automatically.

**Scan the browser's code with your phone**

1. Open the Browser address on the other device. Below the PIN box, the page shows a QR code.
2. Scan it with your phone's camera and open the link it finds. The link starts with `remember://`.
3. Remember opens and asks **Connect this device?**, showing the device's name and network address.
4. Check that the **Verification code** Remember shows matches the one under the QR code, then tap **Connect**. The browser signs in on its own. Tap **Decline** if you don't recognize the device.

The browser's QR code expires after two minutes, and the page replaces it with a new one by itself. If your camera app only shows the link as text and won't open it, enter the Pairing PIN instead.

A QR code doesn't remove your browser's certificate warning. If the connection uses HTTPS, see **HTTP vs. HTTPS** below.

### Using Remember in the browser

The page is a window onto your phone's notes. Your phone keeps the notes and runs the reminders, so a change in the browser is saved on your phone right away, and a change on your phone shows up in the browser at once. Everything works as it does in the app, apart from these differences:

- **Keyboard:** press `n` for a new note, `l` for a new checklist, `e` to edit the note you're reading, `/` to search, `Ctrl`/`Cmd` + `S` to save, and `Esc` to close.
- **Selecting:** use the checkbox on each card, or `Ctrl`/`Cmd` + `A` to select all, instead of long-pressing.
- **Repeat:** a reminder can repeat hourly, daily, weekly, monthly, or yearly. A pattern you made on your phone, such as *the last Friday of every month*, shows as **Custom — edit on phone** and is kept as it is.
- **Notification actions:** Actions set on your phone appear in the browser. To edit or add a phone number, email, or address, type it manually since the browser can't access your phone's contacts. App and shortcut actions can be renamed in the browser, though selecting a different app or shortcut must be done on your phone.
- **Cover images:** Cover images added on your phone display as framed in the browser. New or replaced images uploaded from the browser are center-cropped automatically. Once synced, you can adjust the framing on your phone.
- **Note icons:** you can change a note's icon in the browser, brand icons included. There's no emoji grid, so you type or paste an emoji instead, and there are no favorites.
- **Theme & Liquid Glass:** The browser automatically follows your phone's accent color, pure black dark theme (while in dark mode), and **Liquid Glass** setting live, with refractive glass bars, menus, and tinted glass cards.
- **Secret notes** are hidden from the browser unless you allow them. See **Secret notes in the browser**.

### Paired browsers

Every browser you pair gets its own sign-in, so you can remove one without affecting the others.

To see them, open Settings → Device pairing → **Browser sessions**. Each shows its name, such as *Edge on Windows*, and when it was last used. Tap the sign-out button next to one, or **Sign out all**. A signed-out browser needs a new Pairing PIN (or QR code) to connect again.

In the browser, **Sign out** in the sidebar does the same for that browser.

A browser stays paired when you close its tab. One that hasn't been used for 30 days is signed out automatically, and Remember keeps at most 20 paired browsers (the one used least recently is removed first). Remember keeps only a scrambled copy of each browser's sign-in, so the list can't be used to get in.

### Secret notes in the browser

Notes with **Secret** visibility are hidden from the browser by default. To show them, turn on **Include secret notes** in Settings → Device pairing. If you use app lock, Remember asks you to unlock first.

While **Secure connection (HTTPS)** is off, the setting warns you that secret notes are visible over a connection that isn't encrypted. Turn HTTPS on to protect them.

### HTTP vs. HTTPS

Remember offers two connection modes that you control via the `Secure connection (HTTPS)` toggle:

**HTTP (unencrypted)**
When `Secure connection (HTTPS)` is disabled, Remember uses a regular HTTP connection. Data exchanged between your phone and browser is not encrypted.
Your browser will indicate that the connection is **Not secure** (usually with an information or warning icon in the address bar). This is expected behavior for non-secure HTTP connections, not an error.
Other devices or users with access to your network traffic may be able to read or intercept the information being transmitted, including your notes and pairing credentials.

**HTTPS (encrypted)**
When `Secure connection (HTTPS)` is enabled, communication between your phone and browser is encrypted, protecting your data while it travels across the local network.
Because Remember generates its own certificate rather than using one issued by a publicly trusted certificate authority, your browser may initially display a warning such as **Your connection isn't private**.
This warning does not mean that encryption is disabled. It means the browser cannot independently verify the certificate's identity.
You can verify the certificate yourself using the fingerprint displayed in Remember, or install Remember's root certificate to avoid the warning on subsequent visits.

**Recommendation:** Keep HTTPS enabled.

### Verify the HTTPS certificate

When connecting with HTTPS enabled, your browser may display a security warning. If it does, verify that the certificate belongs to your Remember app before proceeding. If it doesn't, verifying is optional.

To verify:

1. In your browser, click the icon on the left side of the address bar (a padlock, a settings icon, or **Not secure** chip), then open the connection details and the certificate. Look for **Certificate details**, **View Certificate**, or **Show Certificate**. The names vary by browser and version.
2. Find the certificate's **SHA-256 fingerprint** (also called the thumbprint). Chrome and Edge show it on the **General** tab, at the bottom.
3. In Remember, open Settings → Device pairing → Certificates and locate **Server fingerprint**.
4. Compare the two fingerprints. The characters must match in the same order (ignore spaces and uppercase/lowercase differences).
5. If they don't, do not proceed. But if they match, click "Continue anyway" or similar button in your browser warning.

The fingerprint is a unique identifier for the active server certificate. Comparing it against the value displayed directly in Remember lets you verify that the browser is connecting to the certificate generated by your phone.

You may need to repeat this verification on subsequent visits because browsers generally don't remember exceptions permanently. A change to the server certificate will also require verification again.

### Install the certificate to avoid warnings

Instead of manually verifying the fingerprint each time, you can install Remember's **Root certificate** on the device running your browser.

Once installed and trusted, your browser can recognize certificates issued by Remember without displaying the security warning. If your browser doesn't show a warning, the certificate is already trusted and you can skip this.

1. On the device running your browser, open Remember's Browser address. At the bottom of the page, choose **About security & certificates**, then **Download root certificate**. The page shows the install steps for your browser and system. If your browser says the file "could harm your device", that's expected for certificate files: choose **Keep**.
2. Install it as a trusted root certificate (certificate authority).
3. Restart your browser and open Remember's Browser address again.

You can also start from the phone: in Remember, open Settings → Device pairing → Certificates, download or share the **Root certificate**, and transfer it to the device running your browser.

The exact installation steps depend on your operating system and browser:

- **Windows:** double-click the file, choose **Install Certificate** → Local Machine → **Place all certificates in the following store** and pick **Trusted Root Certification Authorities**. Chrome and Edge use this store.
- **macOS:** Import the certificate into Keychain Access and configure it to be trusted.
- **Android:** Install it through Settings → Security → Encryption & credentials → Install a certificate → CA certificate. Menu names may vary by device and Android version.
- **Firefox:** Firefox may use its own certificate store. Import the certificate under Settings → Privacy & Security → Certificates → View Certificates → Authorities.

Installing a root certificate establishes trust in certificates issued by it. Only install certificates downloaded directly from your own Remember installation, and only on devices you trust.

If you no longer want to use device pairing ever, you can remove the installed certificate from the device's trusted certificate store.

### Reminder alerts in the browser

While Remember is open in a browser tab (your phone will still alert you too):
- **Due reminders** show an in-page banner (with **Done**, **Snooze**, **Open** buttons), flash the tab title, and play a soft chime.
- **Snooze** (on a banner, on a note's card, or in the note's `⋮` menu) asks the way your phone does, following **Preset type**: named times with **Timing**, a number and unit with **Duration**, and **Pick a specific time** with either.
- **Overdue reminders** found when you open or reconnect the page show a single summary banner with a **View** button that jumps to the Overdue section.

**Desktop notifications (HTTPS only)**

Browsers block desktop notifications over unencrypted HTTP (so **Enable notifications** and **Notify** are hidden over HTTP or if notifications are blocked in your browser). On an HTTPS connection:
1. Click **Enable notifications** at the top of the page and allow permission.
2. When the tab is in the background or behind other windows, due and overdue reminders trigger persistent desktop notifications. Click a notification to open the note (or the Overdue section).
3. You can also click **Notify** on any active note to post a desktop-only notification right away without creating a notification on your phone. Notes with **Normal** visibility include formatted text and their framed cover image.

**Action buttons**

- **Trusted HTTPS (root certificate installed):** Notifications include up to two action buttons that work even after you close the tab.
  - **Notes with a notification action:** Desktop-supported actions (Open link, Call, Message, Email, Get directions, Copy to clipboard, or Share content) appear alongside **Done**.
  - **Other notes:** Notifications show **Done** and **Snooze**. **Snooze** uses your phone's first preset: the first named time with **Timing**, or 10 minutes with **Duration**.
- **Bypassed HTTPS (warning skipped):** Desktop notifications still appear with their text and cover image, but without action buttons. Clicking the notification opens the note.

**Good to know:** Keep the page open in a tab to receive new alerts. Closing the tab stops them, but the browser stays paired. Only a notification that's already on your screen keeps working after you close the tab.

### Troubleshooting

**My browser says "Not secure".**

If HTTPS is disabled, this is expected. HTTP connections are not encrypted. Enable HTTPS in Remember to use an encrypted connection.

If HTTPS is enabled, your browser may be showing a certificate warning because Remember uses its own certificate. Verify the SHA-256 fingerprint before proceeding.

**The certificate fingerprints don't match.**

Do not proceed with the connection. Make sure you're comparing SHA-256 fingerprints and that you're connecting to the correct Browser address. If they still don't match, investigate before trusting the connection.

**I installed the root certificate but still see a warning.**

Make sure the certificate was installed in the trusted root certificate store and that your browser recognizes certificates from that store. Some browsers and operating systems handle certificate trust differently.

Restarting the browser may also help.

**The certificate has changed.**

If Remember generates a new root certificate (e.g. if you clear Remember's data or reinstall it) or server certificate, you may need to download and install the updated root certificate and verify the new server fingerprint.

**I can't open the Browser address.**

Check that both devices are on the same Wi-Fi or network, that **Access from other devices** is on, and that you allowed local network access if Android asked. Some guest and public Wi-Fi networks don't let devices reach each other, so try your home network. If you changed the port—or if Remember automatically switched to a free port because the previous one was already in use—use the new address shown in Remember.

**The Pairing PIN doesn't work.**

The PIN works once, so one that a browser already used is no longer valid. Use the PIN currently shown in Settings → Device pairing, or scan a QR code instead. After several wrong tries the PIN is locked for a while: wait, then try again.

**The browser asks me to pair again.**

The browser was signed out from Remember's **Browser sessions**, or it hadn't been used for 30 days. Pair it again with the current PIN or a QR code.

**A picture or file won't upload.**

Each picture or file can be up to 25 MB. The page tells you when one is too large.

**The browser asks whether to overwrite the phone's version.**

The note changed on your phone while you were editing it in the browser. Choose OK to replace the phone's version with yours, or Cancel to leave the phone's version as it is.

### Good to know

- The root certificate is limited to private network addresses such as `192.168.x.x`. It can't vouch for public websites. Install it only on devices you own, and remove it if you don't want to use Device pairing.
- The key that signs the certificates stays on your phone, in the phone's secure storage where available.
- If you reinstall Remember or clear its data, it creates a new root certificate, and you need to install the new one.
- Paired browsers and the Pairing PIN belong to this phone. They aren't part of backups, so after restoring on a new phone you pair your browsers again.

## Offline flavor

### What's different in the Offline flavor

The Offline flavor is a separate build of Remember with no internet permission at all. It's available from GitHub Releases as `remember-v<version>-offline.apk`.

Compared with the other versions:

- **No internet permission:** Remember can't connect to the internet.
- **No update checks:** Remember can't check for new versions itself. Use **Track updates via ObtainX** on the Settings page (under Updates on tablets), or manually install a newer offline APK from GitHub Releases.
- **No changelog after an update:** Other versions show what's new the first time you open them after updating.
- **No Connect Google:** Import tasks from a Google Takeout or Tasks.org file instead.
- **No Device pairing:** Opening Remember from a browser on another device isn't available.
- **Installs alongside the other versions:** The Offline flavor is a separate app with its own notes and settings. To move notes between versions, make a backup in one and restore it in the other. Grant permissions such as notifications again after moving.
