(() => {
  "use strict";

  const MD = window.RememberMarkdown;
  const picker = window.RememberPicker;

  const TOKEN_KEY = "remember_companion_token";
  const THEME_KEY = "remember_companion_theme";
  const VIEW_PREFS_KEY = "remember_companion_view_prefs";
  const COLLAPSED_SECTIONS_KEY = "remember_companion_collapsed_sections";
  const FIRED_ALERTS_KEY = "remember_companion_fired_alerts";
  const ACCENT_KEY = "remember_companion_accent";
  const BLACK_KEY = "remember_companion_black";
  const GLASS_KEY = "remember_companion_glass";
  const SUPPORTS_REFRACTIVE_GLASS = Boolean(window.chrome) && Boolean(window.CSS && CSS.supports("backdrop-filter", "blur(1px)"));
  const liquidGlassMapCache = new Map();

  const BASE_TITLE = document.title;
  const MAX_REMINDERS = 3; // same cap as the phone (MAX_REMINDERS_PER_NOTE)
  const MAX_TITLE_CHARS = 200; // same cap as the phone (ContentLimits.MAX_TITLE_CHARS)
  const MAX_NOTE_BODY_CHARS = 30000; // same cap as the phone (ContentLimits.MAX_NOTE_BODY_CHARS)
  const MAX_CHECKLIST_ITEM_TEXT_CHARS = 500; // same cap as the phone (ContentLimits.MAX_CHECKLIST_ITEM_TEXT_CHARS)
  const MAX_CHECKLIST_ITEM_DETAILS_CHARS = 5000; // same cap as the phone (ContentLimits.MAX_CHECKLIST_ITEM_DETAILS_CHARS)
  const MAX_CHECKLIST_ITEMS = 500; // same cap as the phone (ContentLimits.MAX_CHECKLIST_ITEMS)
  const DEFAULT_SNOOZE_MINUTES = 10; // where the phone's Duration snooze starts; also what a notification's Snooze button does in that mode
  const ALERT_CHECK_MS = 15000;
  const ALERT_WINDOW_MS = 10 * 60 * 1000; // a reminder older than this isn't announced after a reload

  const REPEAT_PRESETS = [
    ["", "Does not repeat"],
    ["HOUR", "Hourly"],
    ["DAY", "Daily"],
    ["WEEK", "Weekly"],
    ["MONTH", "Monthly"],
    ["YEAR", "Yearly"],
  ];
  const UNIT_NAMES = { HOUR: "hour", DAY: "day", WEEK: "week", MONTH: "month", YEAR: "year" };
  // The sidebar's Filters (same five as the phone's "Others" menu): data-filter name -> [state flag, what a
  // note must have to pass]. Any number can be on at once and a note has to pass every one that is.
  const NOTE_FILTERS = {
    starred: ["onlyStarred", (note) => Boolean(note.starred)],
    reminder: ["onlyReminders", (note) => Boolean(note.reminderAt)],
    pinned: ["onlyPinned", (note) => Boolean(note.pinned)],
    picture: ["onlyPicture", (note) => Boolean(note.hasPicture)],
    attachment: ["onlyAttachment", (note) => Boolean(note.attachments && note.attachments.length > 0)],
  };

  // The phone's names; Normal needs no badge.

  // A note's notification action: the button its reminder notification carries. Names are the phone's. "Open app" and
  // "Open shortcut" aim at something only the phone's own pickers can choose, so the page shows and relabels the one a
  // note has but can't create one. `field` names the target a type needs (the rest act on the note itself).
  const NOTIF_ACTION_TYPES = {
    CALL_NUMBER: { label: "Call number", icon: "call", field: "Phone number", input: "tel" },
    SEND_MESSAGE: { label: "Send message", icon: "send", field: "Phone number", input: "tel" },
    SEND_EMAIL: { label: "Send email", icon: "mail", field: "Email address", input: "email" },
    GET_DIRECTIONS: { label: "Get directions", icon: "directions", field: "Address or place", input: "text" },
    OPEN_LINK: { label: "Open link", icon: "link", field: "URL", input: "url" },
    OPEN_APP: { label: "Open app", icon: "apps", phoneOnly: true },
    OPEN_SHORTCUT: { label: "Open shortcut", icon: "app_shortcut", phoneOnly: true },
    COPY_TO_CLIPBOARD: { label: "Copy to clipboard", icon: "content_copy" },
    SHARE_CONTENT: { label: "Share content", icon: "share" },
    // The notification already carries Done and Snooze buttons, so the phone does not offer them here; a note that has one is shown as is.
    MARK_AS_DONE: { label: "Mark as done", icon: "check", builtIn: true },
    SNOOZE: { label: "Snooze", icon: "snooze", builtIn: true },
  };
  // The phone's own checks (ActionPicker): digits with the usual separators, and android.util.Patterns.EMAIL_ADDRESS.
  const PHONE_TARGET = /^\+?[0-9\s().-]+(?:\s*(?:x|ext\.?)\s*[0-9]+)?$/i;
  const EMAIL_TARGET = /^[a-zA-Z0-9+._%-]{1,256}@[a-zA-Z0-9][a-zA-Z0-9-]{0,64}(\.[a-zA-Z0-9][a-zA-Z0-9-]{0,25})+$/;

  const ACTION_TOASTS = {
    pin: "Pinned",
    unpin: "Unpinned",
    star: "Starred",
    unstar: "Unstarred",
    done: "Marked done",
    undone: "Moved back to active",
    archive: "Archived",
    unarchive: "Unarchived",
    trash: "Moved to trash",
    restore: "Restored",
    delete: "Deleted forever",
  };

  function loadJson(key, fallback) {
    try {
      const raw = localStorage.getItem(key);
      if (raw) return JSON.parse(raw);
    } catch (_) {}
    return fallback;
  }

  const savedViewPrefs = loadJson(VIEW_PREFS_KEY, {}) || {};
  const savedCollapsed = loadJson(COLLAPSED_SECTIONS_KEY, []);
  const savedFiredAlerts = loadJson(FIRED_ALERTS_KEY, []);

  const appState = {
    token: localStorage.getItem(TOKEN_KEY) || "",
    shelf: "active", // the place being viewed: active | archived | trashed
    // Ticked tags in the sidebar: a note has to carry every one (the phone's rule), compared ignoring case.
    selectedTags: Array.isArray(savedViewPrefs.selectedTags) ? savedViewPrefs.selectedTags.filter((tag) => typeof tag === "string") : [],
    typeFilter: savedViewPrefs.typeFilter || "ALL", // ALL | NOTE | LIST
    groupBy: savedViewPrefs.groupBy || "", // empty = inherit phone default on first load
    sortKey: savedViewPrefs.sortKey || "",
    sortDir: savedViewPrefs.sortDir || "",
    // The sidebar's Filters: each one narrows the list, and a note has to match every one that is on.
    onlyStarred: Boolean(savedViewPrefs.onlyStarred),
    onlyReminders: Boolean(savedViewPrefs.onlyReminders),
    onlyPinned: Boolean(savedViewPrefs.onlyPinned),
    onlyPicture: Boolean(savedViewPrefs.onlyPicture),
    onlyAttachment: Boolean(savedViewPrefs.onlyAttachment),
    searchQuery: "",
    notes: [],
    sections: [],
    tags: [],
    tagColors: {}, // tag name -> "#RRGGBB", resolved by the phone (stored colour or its hash default)
    collapsedSections: new Set(Array.isArray(savedCollapsed) ? savedCollapsed : []),
    selected: new Set(),
    viewingNoteId: null,
    loadSeq: 0,
    pendingRevealId: null, // a note just created here: the next list that shows it scrolls to it
    ws: null,
    wsReconnectDelay: 1000,
    wsReconnectTimer: null,
    wsEverOpened: false,
    wsFailures: 0,
    wsAttempt: 0, // bumped by every connect / close, so a ticket request that finishes late can tell it is stale
    searchTimer: null,
    toastTimer: null,
    editingNote: null,
    editorKind: "NOTE",
    editorPinned: false,
    editorStarred: false,
    editorItems: [],
    editorReminders: [],
    editorNotifAction: null, // the notification action being edited: { type, title, details, extra } or null for none
    editorNotifActionBefore: null, // what the note had when the editor opened, to tell "unchanged" (kept as is) from edited
    editorIconKey: undefined, // the icon picked here, as the phone stores it ("" = the default); undefined = left as the note has it
    iconCatalog: null, // the phone's icon grid (a promise), asked for the first time the picker opens
    editorSheet: null, // the open bottom sheet: { name, snapshot, opener }, or null
    actionStep: "choose", // the Notification action sheet's step: the list of types, or the editor
    editorBaseline: "",
    editorMedia: newEditorMedia(),
    saving: false, // a Save in progress (its uploads can take a while), so it can't be started twice or closed on
    maxUploadBytes: Infinity, // the phone's limit for one picture or file, from the notes list
    // In-tab reminder alerts
    reminderNotes: [], // last full active-shelf list, whatever shelf is on screen
    lastDueCheck: Date.now(),
    firedAlerts: new Set(Array.isArray(savedFiredAlerts) ? savedFiredAlerts : []),
    alertTimer: null,
    flashTimer: null,
    audioCtx: null,
    desktopNotices: new Map(), // alert key -> the plain desktop Notification shown for it (no service worker)
    swReg: null, // the service worker's registration, once notifications are allowed and the browser runs one
    swPending: null, // the registration in progress; notifications wait for it
    presets: null, // the phone's quick times, as last asked (loadPresets)
    digestPending: false, // say what's overdue as soon as the reminder list is next loaded
    lastDigestSignature: "", // which notes the last "N overdue" alert covered
  };

  const $ = (id) => document.getElementById(id);
  const elements = {
    authScreen: $("auth-screen"),
    authForm: $("auth-form"),
    pinInput: $("pin-input"),
    authError: $("auth-error"),
    authQr: $("auth-qr"),
    authQrImage: $("auth-qr-image"),
    authQrCode: $("auth-qr-code"),
    authQrStatus: $("auth-qr-status"),
    authQrRefresh: $("auth-qr-refresh"),
    appShell: $("app-shell"),
    connectionStatus: $("connection-status"),
    navItems: Array.from(document.querySelectorAll(".nav-item")),
    tagList: $("tag-list"),
    searchWrap: document.querySelector(".search-wrap"),
    searchInput: $("search-input"),
    topbar: document.getElementById("topbar"),
    topbarActions: document.querySelector(".topbar-actions"),
    notifyBtn: $("notify-btn"),
    newNoteBtn: $("new-note-btn"),
    newListBtn: $("new-list-btn"),
    emptyTrashBtn: $("empty-trash-btn"),
    bulkBar: $("bulk-bar"),
    bulkCount: $("bulk-count"),
    bulkActions: $("bulk-actions"),
    bulkSelectAllBtn: $("bulk-select-all-btn"),
    bulkClearBtn: $("bulk-clear-btn"),
    typeFilterBtns: Array.from(document.querySelectorAll(".seg-btn[data-type]")),
    groupByDropdown: $("group-by-dropdown"),
    groupByBtn: $("group-by-btn"),
    groupByValue: $("group-by-value"),
    groupByMenu: $("group-by-menu"),
    sortByDropdown: $("sort-by-dropdown"),
    sortByBtn: $("sort-by-btn"),
    sortByValue: $("sort-by-value"),
    sortByMenu: $("sort-by-menu"),
    sortDirBtn: $("sort-dir-btn"),
    filterItems: Array.from(document.querySelectorAll(".filter-item[data-filter]")), // the Tags rows share the class but are built later
    clearFiltersBtn: $("clear-filters-btn"),
    notesContainer: $("notes-container"),
    themeSwitch: $("theme-switch"),
    signOutBtn: $("sign-out-btn"),
    viewerBackdrop: $("viewer-backdrop"),
    viewerModal: $("viewer-modal"),
    viewerMenuBtn: $("viewer-menu-btn"),
    viewerMenu: $("viewer-menu"),
    viewerOptions: $("viewer-options"),
    viewerTimestamps: $("viewer-timestamps"),
    viewerSheetScrim: $("viewer-sheet-scrim"),
    viewerSheetAttachments: $("viewer-sheet-attachments"),
    viewerAttachmentsDone: $("viewer-attachments-done"),
    voptTags: $("vopt-tags"),
    voptReminders: $("vopt-reminders"),
    voptAction: $("vopt-action"),
    voptBehavior: $("vopt-behavior"),
    voptPicture: $("vopt-picture"),
    voptAttachments: $("vopt-attachments"),
    viewerCompleteBtn: $("viewer-complete-btn"),
    viewerNotifyBtn: $("viewer-notify-btn"),
    viewerPinBtn: $("viewer-pin-btn"),
    viewerStarBtn: $("viewer-star-btn"),
    viewerShelfNotice: $("viewer-shelf-notice"),
    viewerShelfNoticeIcon: $("viewer-shelf-notice-icon"),
    viewerShelfNoticeTitle: $("viewer-shelf-notice-title"),
    viewerShelfNoticeBody: $("viewer-shelf-notice-body"),
    viewerCloseBtn: $("viewer-close-btn"),
    viewerHeroBtn: $("viewer-hero-btn"),
    viewerHero: $("viewer-hero"),
    viewerTitle: $("viewer-title"),
    viewerMarkdown: $("viewer-markdown"),
    viewerChecklist: $("viewer-checklist"),
    viewerAttachments: $("viewer-attachments"),
    viewerMenuWrap: $("viewer-menu-wrap"),
    viewerArchiveBtn: $("viewer-archive-btn"),
    viewerTrashBtn: $("viewer-trash-btn"),
    viewerRestoreBtn: $("viewer-restore-btn"),
    viewerDeleteBtn: $("viewer-delete-btn"),
    editorBackdrop: $("editor-backdrop"),
    editorModal: $("editor-modal"),
    editorMenuBtn: $("editor-menu-btn"),
    editorMenu: $("editor-menu"),
    markdownFileInput: $("markdown-file-input"),
    editorSaveStatus: $("editor-save-status"),
    editorPinBtn: $("editor-pin-btn"),
    editorStarBtn: $("editor-star-btn"),
    editorCloseBtn: $("editor-close-btn"),
    editorTitle: $("editor-title"),
    editorTitleIcon: $("editor-title-icon"),
    iconSearch: $("icon-search"),
    iconGrid: $("icon-grid"),
    iconStyleBtn: $("icon-style-btn"),
    iconTabIcons: $("icon-tab-icons"),
    iconTabEmoji: $("icon-tab-emoji"),
    iconPaneIcons: $("icon-pane-icons"),
    iconPaneEmoji: $("icon-pane-emoji"),
    iconEmojiInput: $("icon-emoji-input"),
    iconEmojiUse: $("icon-emoji-use"),
    iconEmojiHint: $("icon-emoji-hint"),
    iconResetBtn: $("icon-reset-btn"),
    noteBodyWrap: $("note-body-wrap"),
    mdLiveTab: $("md-live-tab"),
    formatBar: $("format-bar"),
    mdSourceTab: $("md-source-tab"),
    liveEditor: $("live-editor"),
    editorBody: $("editor-body"),
    listItemsWrap: $("list-items-wrap"),
    editorChecklist: $("editor-checklist"),
    addChecklistItemBtn: $("add-checklist-item-btn"),
    checkAllBtn: $("check-all-btn"),
    uncheckAllBtn: $("uncheck-all-btn"),
    editorReminders: $("editor-reminders"),
    addReminderBtn: $("add-reminder-btn"),
    clearRemindersBtn: $("clear-reminders-btn"),
    editorNotifAction: $("editor-notif-action"),
    actionSheetSubtitle: $("sheet-action-subtitle"),
    actionSheetActions: $("sheet-action-actions"),
    actionResetBtn: $("action-reset-btn"),
    editorImportance: $("editor-importance"),
    editorVisibility: $("editor-visibility"),
    editorVisibilityHint: $("editor-visibility-hint"),
    behaviorVisibility: $("behavior-visibility"),
    behaviorImportance: $("behavior-importance"),
    editorTags: $("editor-tags"),
    editorTagSuggestions: $("editor-tag-suggestions"),
    editorContent: $("editor-content"),
    editorHeroBtn: $("editor-hero-btn"),
    editorHero: $("editor-hero"),
    editorOptions: $("editor-options"),
    editorSheetScrim: $("editor-sheet-scrim"),
    editorTimestamps: $("editor-timestamps"),
    optTags: $("opt-tags"),
    optReminders: $("opt-reminders"),
    optAction: $("opt-action"),
    optBehavior: $("opt-behavior"),
    optPicture: $("opt-picture"),
    optAttachments: $("opt-attachments"),
    editorAttachments: $("editor-attachments"),
    attachFileBtn: $("attach-file-btn"),
    heroFileInput: $("hero-file-input"),
    attachFileInput: $("attach-file-input"),
    editorArchiveBtn: $("editor-archive-btn"),
    editorTrashBtn: $("editor-trash-btn"),
    editorNotifyBtn: $("editor-notify-btn"),
    editorDoneBtn: $("editor-done-btn"),
    editorSaveBtn: $("editor-save-btn"),
    alertStack: $("alert-stack"),
    toast: $("toast"),
  };

  // The options card is in both the editor (opt-*) and the viewer (vopt-*); these are the spots its summaries are written to.
  const optionSummaryElements = (prefix) => ({
    tags: $(`${prefix}-tags-summary`),
    reminders: $(`${prefix}-reminders-summary`),
    remindersMore: $(`${prefix}-reminders-more`),
    snoozed: $(`${prefix}-reminders-snoozed`),
    actionIcon: $(`${prefix}-action-icon`),
    action: $(`${prefix}-action-summary`),
    behavior: $(`${prefix}-behavior-summary`),
    picture: $(`${prefix}-picture-summary`),
    attachments: $(`${prefix}-attachments-summary`),
  });
  const editorOptionEls = optionSummaryElements("opt");
  const viewerOptionEls = optionSummaryElements("vopt");

  // ---------------------------------------------------------------------------------------------
  // Small helpers
  // ---------------------------------------------------------------------------------------------

  function node(tag, className, text) {
    const created = document.createElement(tag);
    if (className) created.className = className;
    if (text !== undefined) created.textContent = text;
    return created;
  }

  function formatDateTime(epochMs) {
    const date = new Date(epochMs);
    return date.toLocaleString(undefined, {
      month: "short",
      day: "numeric",
      year: date.getFullYear() === new Date().getFullYear() ? undefined : "numeric",
      hour: "numeric",
      minute: "2-digit",
    });
  }

  // With the weekday, and the year when it isn't this one: for a time somebody chose, where "Dec 3" alone is easy to misread.
  function formatDateTimeLong(epochMs) {
    const date = new Date(epochMs);
    return date.toLocaleString(undefined, {
      weekday: "short",
      month: "short",
      day: "numeric",
      year: date.getFullYear() === new Date().getFullYear() ? undefined : "numeric",
      hour: "numeric",
      minute: "2-digit",
    });
  }

  function findNote(id) {
    return appState.notes.find((candidate) => candidate.id === id) || null;
  }

  // ---------------------------------------------------------------------------------------------
  // Cover pictures, drawn the way the phone draws them
  //
  // The phone shows a cover through a 16:9 window and lets you frame it: the point of the picture that sits at the
  // window's centre, and a zoom (HeroFraming, drawn by HeroFramedImage). The API passes that on as { x, y, zoom }.
  // With none, the picture just fills its frame, centred (the stylesheet does that). With one, placeHero does what
  // HeroFramedImage does: it needs the frame's size and the picture's, so it runs again whenever either changes.
  // ---------------------------------------------------------------------------------------------

  const HERO_ASPECT = 16 / 9; // HERO_MASK_ASPECT_RATIO on the phone
  const heroFramings = new WeakMap(); // hero frame element -> its { x, y, zoom }, or null
  const cardHeroObserver = newHeroObserver(); // the cards, which are all rebuilt together
  const heroObserver = newHeroObserver(); // the viewer's and the editor's, which stay

  function newHeroObserver() {
    if (typeof ResizeObserver !== "function") return null;
    return new ResizeObserver((entries) => entries.forEach((entry) => placeHero(entry.target)));
  }

  const clampNumber = (value, low, high) => Math.min(high, Math.max(low, value));

  function placeHero(frame) {
    const img = frame.firstElementChild;
    const framing = heroFramings.get(frame);
    const boxW = frame.clientWidth;
    const boxH = frame.clientHeight;
    const imgW = img.naturalWidth;
    const imgH = img.naturalHeight;
    if (!framing || !boxW || !boxH || !imgW || !imgH) {
      img.removeAttribute("style"); // not framed, or not measurable yet: the plain centred fill
      return;
    }
    // The window the framing was made in: 16:9, as wide as the frame (or as tall, if the frame is narrower than 16:9).
    const windowW = boxW / boxH > HERO_ASPECT ? boxW : boxH * HERO_ASPECT;
    const windowH = windowW / HERO_ASPECT;
    const scale = Math.max(windowW / imgW, windowH / imgH) * clampNumber(framing.zoom, 1, 8);
    const width = imgW * scale;
    const height = imgH * scale;
    // The framed point goes to the frame's centre, as far as the picture still covers the window.
    const offset = (box, win, size, focal) => {
      const low = (box + win) / 2 - size;
      const high = (box - win) / 2;
      return low <= high ? clampNumber(box / 2 - focal * size, low, high) : (low + high) / 2;
    };
    const left = offset(boxW, windowW, width, framing.x);
    const top = offset(boxH, windowH, height, framing.y);
    img.style.cssText = `inset:auto;max-width:none;object-fit:fill;left:${left}px;top:${top}px;width:${width}px;height:${height}px`;
  }

  // Redraws a frame when its picture finishes loading or the frame changes size.
  function watchHero(frame, observer) {
    frame.firstElementChild.addEventListener("load", () => placeHero(frame));
    if (observer) observer.observe(frame);
  }

  function showHero(img, src, framing) {
    heroFramings.set(img.parentElement, framing || null);
    if (img.getAttribute("src") !== src) img.src = src; // only when it changed, so a refresh doesn't flicker
    placeHero(img.parentElement);
  }

  function clearHero(img) {
    heroFramings.delete(img.parentElement);
    img.removeAttribute("src");
    img.removeAttribute("style");
  }

  // data-theme is always "light" or "dark": your saved choice, else whatever the OS prefers.
  function applySavedTheme() {
    const saved = localStorage.getItem(THEME_KEY);
    const osDark = Boolean(window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches);
    const theme = saved === "dark" || saved === "light" ? saved : osDark ? "dark" : "light";
    document.documentElement.setAttribute("data-theme", theme);
    syncThemeSwitch();
    syncTitleBarColor();
  }

  // An installed app's title bar takes its colour from <meta name="theme-color">. Keep it the page's own background,
  // which already follows the theme and the phone's accent, so the bar and the page read as one surface.
  function syncTitleBarColor() {
    const probe = document.createElement("canvas").getContext("2d");
    const sentinel = "#010203";
    probe.fillStyle = sentinel;
    probe.fillStyle = getComputedStyle(document.body).backgroundColor; // modern colour syntax; canvas turns it into plain sRGB
    if (probe.fillStyle === sentinel) return; // the browser couldn't read the colour: leave the last one alone
    probe.fillRect(0, 0, 1, 1);
    const [red, green, blue] = probe.getImageData(0, 0, 1, 1).data;
    const hex = `#${[red, green, blue].map((channel) => channel.toString(16).padStart(2, "0")).join("")}`;
    let meta = document.querySelector('meta[name="theme-color"]');
    if (!meta) {
      meta = document.createElement("meta");
      meta.name = "theme-color";
      document.head.appendChild(meta);
    }
    meta.content = hex;
  }

  function isDarkMode() {
    return document.documentElement.getAttribute("data-theme") === "dark";
  }

  // The whole palette is derived in CSS from --accent, so following the phone is one property.
  function applyAccent(hex) {
    if (!/^#[0-9a-f]{6}$/i.test(hex || "")) return;
    document.documentElement.style.setProperty("--accent", hex);
    localStorage.setItem(ACCENT_KEY, hex);
    syncTitleBarColor();
  }

  // The phone's "Use pure black dark theme". The page only turns the attribute on; the CSS applies it while the page is
  // in dark mode, so the light/dark switch in the sidebar still works the way it did.
  function applyPureBlack(on) {
    document.documentElement.toggleAttribute("data-black", Boolean(on));
    localStorage.setItem(BLACK_KEY, on ? "1" : "0");
    syncTitleBarColor();
  }

  // Convex-lens SDF normal map PNG (mirrors sdRoundedBox + sdfNormal in Android LiquidGlass.kt) for SVG <feDisplacementMap>.
  function buildSdfDisplacementDataUrl(width, height, cornerRadius, rimBand) {
    const canvas = document.createElement("canvas");
    canvas.width = width;
    canvas.height = height;
    const context = canvas.getContext("2d");
    const image = context.createImageData(width, height);
    const pixels = image.data;
    const halfWidth = width * 0.5;
    const halfHeight = height * 0.5;
    const radius = Math.min(cornerRadius, halfWidth, halfHeight);

    function signedBoxDistance(pointX, pointY) {
      const edgeX = Math.abs(pointX) - halfWidth + radius;
      const edgeY = Math.abs(pointY) - halfHeight + radius;
      const outsideLength = Math.hypot(Math.max(edgeX, 0), Math.max(edgeY, 0));
      return outsideLength + Math.min(Math.max(edgeX, edgeY), 0) - radius;
    }

    for (let row = 0; row < height; row++) {
      const pointY = row + 0.5 - halfHeight;
      for (let col = 0; col < width; col++) {
        const pointX = col + 0.5 - halfWidth;
        const signedDist = signedBoxDistance(pointX, pointY);
        const edgeDepth = Math.max(-signedDist, 0);
        const rimFactor = 1.0 - Math.min(edgeDepth / rimBand, 1.0);
        const bend = rimFactor * rimFactor * (3.0 - 2.0 * rimFactor);

        let dispX = 0;
        let dispY = 0;
        if (bend > 0.001 && signedDist <= 1) {
          const gradX = signedBoxDistance(pointX + 1, pointY) - signedBoxDistance(pointX - 1, pointY);
          const gradY = signedBoxDistance(pointX, pointY + 1) - signedBoxDistance(pointX, pointY - 1);
          const gradLen = Math.hypot(gradX, gradY) || 1;
          dispX = -(gradX / gradLen) * bend;
          dispY = -(gradY / gradLen) * bend;
        }

        const pixelOffset = (row * width + col) * 4;
        pixels[pixelOffset] = Math.round(128 + dispX * 127);
        pixels[pixelOffset + 1] = Math.round(128 + dispY * 127);
        pixels[pixelOffset + 2] = 128;
        pixels[pixelOffset + 3] = 255;
      }
    }
    context.putImageData(image, 0, 0);
    return canvas.toDataURL("image/png");
  }

  function updateLiquidGlassMap(targetId, rectWidth, rectHeight, cornerRadius, rimBand) {
    const feImage = document.getElementById(targetId);
    if (!feImage || rectWidth <= 0 || rectHeight <= 0) return false;
    const mapWidth = Math.max(48, Math.min(360, Math.round(rectWidth * 0.5)));
    const mapHeight = Math.max(28, Math.min(120, Math.round(rectHeight * 0.5)));
    const scaledRadius = Math.round(cornerRadius * 0.5);
    const scaledRim = Math.max(4, Math.round(rimBand * 0.5));
    const cacheKey = `${mapWidth}x${mapHeight}x${scaledRadius}x${scaledRim}`;
    if (liquidGlassMapCache.get(targetId) === cacheKey) return true;
    feImage.setAttribute("href", buildSdfDisplacementDataUrl(mapWidth, mapHeight, scaledRadius, scaledRim));
    liquidGlassMapCache.set(targetId, cacheKey);
    return true;
  }

  function refreshMenuGlassMap(menuElement) {
    if (!SUPPORTS_REFRACTIVE_GLASS || !document.documentElement.hasAttribute("data-glass") || !menuElement) return;
    const menuRect = menuElement.getBoundingClientRect();
    if (menuRect.width > 0 && menuRect.height > 0) {
      updateLiquidGlassMap("lg-menu-map", menuRect.width, menuRect.height, 16, 16);
    }
  }

  function updateLiquidGlassMaps() {
    if (!SUPPORTS_REFRACTIVE_GLASS || !document.documentElement.hasAttribute("data-glass")) return;
    const topbarRect = elements.topbar.getBoundingClientRect();
    const topbarReady =
      topbarRect.width > 0 && topbarRect.height > 0
        ? updateLiquidGlassMap("lg-topbar-map", topbarRect.width, topbarRect.height, Math.min(topbarRect.height * 0.5, 30), 18)
        : updateLiquidGlassMap("lg-topbar-map", 720, 60, 30, 18);
    const toastRect = elements.toast.classList.contains("hidden") ? null : elements.toast.getBoundingClientRect();
    const toastReady =
      toastRect && toastRect.width > 0 && toastRect.height > 0
        ? updateLiquidGlassMap("lg-toast-map", toastRect.width, toastRect.height, Math.min(toastRect.height * 0.5, 28), 18)
        : updateLiquidGlassMap("lg-toast-map", 360, 52, 26, 18);
    const openMenu = document.querySelector(".dropdown-menu:not(.hidden), .editor-menu:not(.hidden)");
    const menuRect = openMenu ? openMenu.getBoundingClientRect() : null;
    const menuReady =
      menuRect && menuRect.width > 0 && menuRect.height > 0
        ? updateLiquidGlassMap("lg-menu-map", menuRect.width, menuRect.height, 16, 16)
        : updateLiquidGlassMap("lg-menu-map", 200, 210, 16, 16);
    if (topbarReady && toastReady && menuReady) {
      document.documentElement.setAttribute("data-glass-refract", "");
    }
  }

  // The phone's "Liquid glass" setting: enables full refractive liquid glass chrome + tinted glass cards.
  function applyLiquidGlass(enabled) {
    const active = Boolean(enabled);
    document.documentElement.toggleAttribute("data-glass", active);
    localStorage.setItem(GLASS_KEY, active ? "1" : "0");
    if (active) {
      updateLiquidGlassMaps();
    } else {
      document.documentElement.removeAttribute("data-glass-refract");
    }
  }

  function initLiquidGlass() {
    if (!SUPPORTS_REFRACTIVE_GLASS) return;
    let resizeTimer = null;
    const scheduleRefresh = () => {
      if (!document.documentElement.hasAttribute("data-glass")) return;
      clearTimeout(resizeTimer);
      resizeTimer = setTimeout(updateLiquidGlassMaps, 100);
    };
    if (typeof ResizeObserver === "function") {
      new ResizeObserver(scheduleRefresh).observe(elements.topbar);
    }
    window.addEventListener("resize", scheduleRefresh);
    if (document.documentElement.hasAttribute("data-glass")) {
      updateLiquidGlassMaps();
    }
  }

  // The sun | moon switch always shows the theme actually in effect (the OS choice until you pick one).
  function syncThemeSwitch() {
    const current = isDarkMode() ? "dark" : "light";
    elements.themeSwitch.querySelectorAll("[data-theme-choice]").forEach((btn) => {
      const selected = btn.dataset.themeChoice === current;
      btn.classList.toggle("active", selected);
      btn.setAttribute("aria-checked", String(selected));
    });
  }

  // A tag's colour dot, the way the phone's chips show it. Unknown tags (typed in the editor but
  // not saved yet) get a neutral grey until the phone assigns one.
  function tagColor(tag) {
    return appState.tagColors[tag] || "#9E9E9E";
  }

  function makeTagDot(tag) {
    const dot = node("span", "tag-dot");
    dot.style.background = tagColor(tag);
    return dot;
  }

  function makeTagBadge(tag) {
    const badge = node("span", "badge tag-badge");
    badge.append(makeTagDot(tag), node("span", "", tag));
    return badge;
  }

  // A bundled brand image (Netflix, Google, ...) as the phone serves it: a shape, whose transparency masks the text colour,
  // so it takes the page's colours the way the phone tints it with its theme colour.
  // The images are cached for a day, so `v` changes whenever the phone starts drawing one differently (2: the ones that came
  // out blank are drawn properly), and a browser holding an old copy fetches it again.
  const BRAND_ICON_REVISION = 2;

  function brandGlyph(name) {
    return `url("/brand-icons/${encodeURIComponent(name)}.png?v=${BRAND_ICON_REVISION}")`;
  }

  // The note's icon before its title, drawn from the phone's own symbol fonts (served at /fonts/), as an emoji, or as one of the
  // phone's brand images (`image`). `placeholder` is the dimmer default shown for notes with no icon of their own.
  function makeNoteIcon(icon) {
    if (!icon) return null;
    const outlined = icon.type === "symbol" && icon.filled === false;
    const el = node("span", `note-icon ${icon.type}${outlined ? " outlined" : ""}${icon.placeholder ? " placeholder" : ""}`, icon.type === "image" ? "" : icon.value);
    if (icon.type === "image") el.style.setProperty("--glyph", brandGlyph(icon.value));
    el.setAttribute("aria-hidden", "true");
    return el;
  }

  // Left strip on cards without a picture: one tag = solid, several = gradient (max 4), like the phone.
  function tagStripBackground(tags) {
    const colors = tags.slice(0, 4).map(tagColor);
    return colors.length === 1 ? colors[0] : `linear-gradient(to bottom, ${colors.join(", ")})`;
  }

  function hideToast() {
    elements.toast.classList.add("hidden");
  }

  // `onUndo` adds an Undo button and keeps the toast up longer.
  function showToast(message, onUndo) {
    elements.toast.textContent = "";
    elements.toast.appendChild(node("span", "", message));
    if (onUndo) {
      const undoBtn = node("button", "toast-undo", "Undo");
      undoBtn.type = "button";
      undoBtn.addEventListener("click", () => {
        hideToast();
        onUndo();
      });
      elements.toast.appendChild(undoBtn);
    }
    elements.toast.classList.remove("hidden");
    if (SUPPORTS_REFRACTIVE_GLASS && document.documentElement.hasAttribute("data-glass")) {
      const toastRect = elements.toast.getBoundingClientRect();
      if (toastRect.width > 0 && toastRect.height > 0) {
        updateLiquidGlassMap("lg-toast-map", toastRect.width, toastRect.height, Math.min(toastRect.height * 0.5, 28), 18);
      }
    }
    clearTimeout(appState.toastTimer);
    // A long message (what failed to upload, say) needs time to be read.
    appState.toastTimer = setTimeout(hideToast, onUndo ? 7000 : Math.min(8000, Math.max(2600, message.length * 70)));
  }

  function setConnectionStatus(state, label) {
    elements.connectionStatus.className = `status-pill status-${state}`;
    elements.connectionStatus.querySelector(".status-text").textContent = label;
  }

  // ---------------------------------------------------------------------------------------------
  // API
  // ---------------------------------------------------------------------------------------------

  async function apiFetch(path, options = {}) {
    const headers = Object.assign({ "Content-Type": "application/json" }, options.headers || {});
    if (appState.token) {
      headers.Authorization = `Bearer ${appState.token}`;
    }
    const response = await fetch(path, Object.assign({}, options, { headers }));
    if (response.status === 401) {
      handleUnauthorized();
      throw new Error("Unauthorized");
    }
    if (!response.ok) {
      let message = `Request failed (${response.status})`;
      try {
        const errBody = await response.json();
        if (errBody && errBody.error) message = errBody.error;
      } catch (_) {}
      const error = new Error(message);
      error.status = response.status;
      throw error;
    }
    return response.json();
  }

  // Runs an API call; on failure shows the server's message and resolves null instead of throwing.
  async function guarded(fn) {
    try {
      return await fn();
    } catch (err) {
      if (err.message !== "Unauthorized") showToast(err.message);
      return null;
    }
  }

  function postJson(path, body) {
    return apiFetch(path, { method: "POST", body: JSON.stringify(body) });
  }

  // pin / star / done / archive / trash / delete for one or many notes. The phone hands back the
  // inverse request in `undo`, so Undo is just that request sent again.
  async function runNoteAction(ids, action, snapshots) {
    const result = await guarded(() => postJson("/api/notes/batch", { ids, action, snapshots }));
    if (!result) return null;
    const count = result.ids.length;
    if (count === 0) {
      showToast("Nothing to change");
    } else {
      const message = count > 1 ? `${ACTION_TOASTS[action]} (${count} notes)` : ACTION_TOASTS[action];
      showToast(message, result.undo ? () => undoAction(result.undo) : null);
    }
    if (count > 0 && (action === "done" || action === "archive" || action === "trash" || action === "delete")) {
      result.ids.forEach((id) => closeManualNotice(id));
    }
    loadNotes();
    return result;
  }

  async function undoAction(undo) {
    const result = await guarded(() => postJson("/api/notes/batch", undo));
    if (result) {
      showToast("Undone");
      loadNotes();
    }
  }

  // Archived and trashed notes can't be changed here, exactly as on the phone (its editor opens them read-only
  // with a notice to unarchive / restore first). The server refuses their edits too; this keeps the page from offering them.
  const isReadOnly = (note) => Boolean(note && (note.archived || note.trashed));
  const READ_ONLY_NOTICE = {
    archived: { icon: "📦", title: "Archived", body: "Unarchive to make changes" }, // the phone's wording
    trashed: { icon: "🗑", title: "In trash", body: "Restore to make changes" },
  };

  async function toggleChecklistItem(noteId, itemId) {
    if (isReadOnly(findNote(noteId))) return;
    await guarded(() => apiFetch(`/api/notes/${noteId}/checklist/${itemId}/toggle`, { method: "POST" }));
    loadNotes(); // also resets the checkbox if the request failed
  }

  // The phone's quick times and which kind it uses (its "Preset type" setting: Timing, named times, or Duration, lengths
  // of time). The phone works them out, so they are asked for each time a picker opens ("Soon" is soon from now). If the
  // phone can't be asked, the last answer is used, and failing that lengths of time, which need nothing from it.
  async function loadPresets() {
    try {
      const found = await apiFetch("/api/presets");
      if (found && Array.isArray(found.presets)) appState.presets = found;
    } catch (_) {}
    return appState.presets || { type: "DURATION", presets: [] };
  }

  // `choice` is what snoozeMenu answered: { at } for a moment, { minutes, label } for a length of time.
  async function snoozeNote(noteId, choice) {
    const body = choice.at ? { snoozedUntil: choice.at } : { minutes: choice.minutes };
    const result = await guarded(() => postJson(`/api/notes/${noteId}/snooze`, body));
    if (result) {
      showToast(choice.label ? `Snoozed for ${choice.label}` : `Snoozed until ${formatDateTimeLong(choice.at)}`);
      loadNotes();
    }
    return result;
  }

  // Asks how long, the way the phone's snooze dialog does, then snoozes. Resolves true if the note was snoozed.
  async function chooseSnooze(note, anchor) {
    const presets = await loadPresets();
    return new Promise((resolve) => {
      picker.snoozeMenu({
        anchor,
        presets,
        onPick: async (choice) => resolve(Boolean(await snoozeNote(note.id, choice))),
        onCancel: () => resolve(false),
      });
    });
  }

  // ---------------------------------------------------------------------------------------------
  // Auth + live connection
  // ---------------------------------------------------------------------------------------------

  function handleUnauthorized() {
    appState.token = "";
    localStorage.removeItem(TOKEN_KEY);
    closeWebSocket();
    stopDueAlerts();
    appState.selected.clear();
    elements.appShell.classList.add("hidden");
    elements.authScreen.classList.remove("hidden");
    elements.pinInput.focus();
    startQrPairing();
  }

  // Signs in with a token the phone just issued (PIN or QR code) and opens the app.
  function signInWithToken(token) {
    appState.token = token;
    localStorage.setItem(TOKEN_KEY, token);
    elements.pinInput.value = "";
    // Nobody clicked on this page, so the reminder chime can only be allowed by the first click after this.
    document.addEventListener("pointerdown", unlockAudio, { once: true });
    enterApp();
  }

  // Trades a pairing PIN for a session. Returns whether it worked; the reason is shown on the login screen if not.
  async function submitPin(pin) {
    elements.authError.classList.add("hidden");
    try {
      const res = await fetch("/api/auth", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ pin }),
      });
      const data = await res.json();
      if (!res.ok || !data.token) {
        throw new Error(data.error || "Invalid PIN");
      }
      signInWithToken(data.token);
      return true;
    } catch (err) {
      elements.authError.textContent = err.message;
      elements.authError.classList.remove("hidden");
      return false;
    }
  }

  // The phone's "Show QR code" opens this page with the pairing PIN in the address's fragment (`#pin=123456`), which
  // is never sent to the server or written to a log. It is used once and removed from the address bar.
  function takePinFromAddress() {
    const match = /^#pin=(\d{4,12})$/.exec(location.hash);
    if (!match) return "";
    history.replaceState(null, "", location.pathname + location.search);
    return match[1];
  }

  // ---------------------------------------------------------------------------------------------
  // Security help: the login screen's footer line and the modal it opens. The connection and the browser decide what
  // is said: HTTP gets "how to secure it"; HTTPS gets how to verify the certificate and how to install the root one.
  // Nothing here can tell whether the browser already trusts that certificate, so the wording covers both cases.
  // ---------------------------------------------------------------------------------------------

  const SECURITY_HELP_HASH = "#security-help";

  // Which install steps to show. Firefox is checked first: it keeps its own certificate store on every OS, so the
  // OS steps don't apply to it. ("FxiOS", Firefox on iPhone, doesn't match: it uses the system's store.)
  function detectPlatform(userAgent, maxTouchPoints) {
    if (/\bFirefox\//.test(userAgent)) return "firefox";
    if (/\bAndroid\b/.test(userAgent)) return "android";
    if (/\b(iPhone|iPad|iPod)\b/.test(userAgent)) return "other";
    if (/\bWindows\b/.test(userAgent)) return "windows";
    // iPadOS asks for the desktop site by default and says "Macintosh"; a real Mac has no touch screen.
    if (/\bMacintosh\b/.test(userAgent)) return maxTouchPoints > 1 ? "other" : "macos";
    return "other"; // Linux, ChromeOS, anything else
  }

  // readEnvironment() -> {
  //   secure: boolean,
  //   platform: "firefox" | "windows" | "macos" | "android" | "other",   (which install steps to show)
  // }
  // The verify steps are the same for every browser: click paths differ between browsers and versions, so they say what to find, not where.
  function initSecurityHelp(readEnvironment) {
    const footer = $("auth-footer");
    const footerText = $("auth-footer-text");
    const link = $("security-help-link");
    const backdrop = $("security-help");
    const dialog = backdrop.querySelector(".help-modal");
    const badge = $("security-help-badge");
    const title = $("security-help-title");
    const closeButton = $("security-help-close");

    // Footer + modal content for the connection and browser at hand.
    function refresh() {
      const env = readEnvironment();
      const label = env.secure ? "About security & certificates" : "How to secure connection";
      footerText.textContent = env.secure ? "Encrypted local connection" : "Unencrypted connection — use only on a trusted network";
      link.textContent = label;
      title.textContent = label;
      footer.classList.toggle("is-insecure", !env.secure);
      badge.classList.toggle("is-insecure", !env.secure);
      backdrop.querySelector('[data-help="http"]').classList.toggle("hidden", env.secure);
      backdrop.querySelector('[data-help="https"]').classList.toggle("hidden", !env.secure);
      for (const steps of backdrop.querySelectorAll("[data-platform]")) {
        steps.classList.toggle("hidden", steps.dataset.platform !== env.platform);
      }
    }

    const modal = createDialog(backdrop, closeButton, {
      onOpen: refresh,
      onClose: () => {
        if (location.hash === SECURITY_HELP_HASH) history.replaceState(null, "", location.pathname + location.search);
      },
    });

    // The page fetches the download and saves it from memory. A plain download link is a new request, and Chrome and
    // Edge refuse those while the certificate warning has only been clicked through (they allow the page's own
    // requests); the button is for exactly that case. If the fetch fails, the link's own download gets its turn.
    dialog.addEventListener("click", async (event) => {
      const download = event.target.closest("a[download]");
      if (!download || download.dataset.plain) return;
      event.preventDefault();
      try {
        const response = await fetch(download.href);
        if (!response.ok) throw new Error("HTTP " + response.status);
        const url = URL.createObjectURL(await response.blob());
        const saver = document.createElement("a");
        saver.href = url;
        saver.download = download.getAttribute("download");
        document.body.append(saver);
        saver.click();
        saver.remove();
        setTimeout(() => URL.revokeObjectURL(url), 10000);
      } catch (error) {
        download.dataset.plain = "1";
        download.click();
        delete download.dataset.plain;
      }
    });

    link.addEventListener("click", (event) => {
      event.preventDefault();
      modal.open();
    });

    refresh();
    return { refresh, open: modal.open, close: modal.close, isOpen: modal.isOpen };
  }

  // A centred dialog over a dimmed backdrop. The close button, Escape and a click on the backdrop dismiss it, Tab stays
  // inside it, and focus goes back to where it was. `onOpen` runs first (to fill it in); `onClose` after it is hidden.
  function createDialog(backdrop, closeButton, { onOpen = () => {}, onClose = () => {} } = {}) {
    const dialog = backdrop.querySelector(".editor-modal");
    let returnFocusTo = null;
    let pressedOnBackdrop = false;

    function isOpen() {
      return !backdrop.classList.contains("hidden");
    }

    function open() {
      if (isOpen()) return;
      onOpen();
      returnFocusTo = document.activeElement;
      backdrop.classList.remove("hidden");
      document.body.style.overflow = "hidden";
      closeButton.focus();
    }

    function close() {
      if (!isOpen()) return;
      backdrop.classList.add("hidden");
      document.body.style.overflow = "";
      onClose();
      if (returnFocusTo && returnFocusTo.focus) returnFocusTo.focus();
    }

    // Keeps Tab inside the dialog while it is open.
    function trapFocus(event) {
      const items = Array.from(dialog.querySelectorAll("a[href], button")).filter((el) => el.offsetParent !== null);
      if (!items.length) return;
      const first = items[0];
      const last = items[items.length - 1];
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    }

    closeButton.addEventListener("click", close);
    // Close on a click that both started and ended on the backdrop, so dragging a text selection out of the dialog doesn't.
    backdrop.addEventListener("pointerdown", (event) => {
      pressedOnBackdrop = event.target === backdrop;
    });
    backdrop.addEventListener("click", (event) => {
      if (pressedOnBackdrop && event.target === backdrop) close();
    });
    // In the capture phase, and stopping the key there: a dialog can open over the viewer or the editor, and its
    // Escape must close only itself, not also the window underneath (whose own handler comes later).
    document.addEventListener(
      "keydown",
      (event) => {
        if (!isOpen()) return;
        if (event.key === "Escape") {
          event.preventDefault();
          event.stopPropagation();
          close();
        } else if (event.key === "Tab") {
          trapFocus(event);
        }
      },
      true,
    );

    return { open, close, isOpen };
  }

  // ---------------------------------------------------------------------------------------------
  // About: the phone's Settings -> About in a window, opened from the "by ..." pill (in the sidebar, and under the
  // sign-in card: any [data-about-open]). Its words and pictures are in index.html; where the links go (and, once
  // signed in, the version) come from the phone (/api/about), so they match the build you are connected to (the Play
  // Store build, for one, rates on Play first and leaves ObtainX out).
  // ---------------------------------------------------------------------------------------------

  function initAbout() {
    let info = null;
    let infoFor = null; // "" for the sign-in page, else the token it was asked with
    let loading = null;
    let loadingFor = null;

    const dialog = createDialog($("about-modal"), $("about-close"));

    function show(element, url) {
      element.classList.toggle("hidden", !url);
      if (url) element.href = url;
    }

    function fill() {
      // Signed out, the phone tells the links but not the version.
      $("about-heading").textContent = info.version ? `Remember v${info.version}` : "Remember";

      // Both pills are always there; the build decides which one is the filled one.
      show($("about-play"), info.playStoreUrl);
      show($("about-github"), info.githubUrl);
      $("about-play").classList.toggle("about-pill-filled", !info.githubPrimary);
      $("about-github").classList.toggle("about-pill-filled", info.githubPrimary);
      $("about-pills").classList.remove("hidden");

      // The two pictures are links (the icon to the website, the photo to the author's page); with no address they are just pictures.
      if (info.websiteUrl) $("about-website").href = info.websiteUrl;
      if (info.authorUrl) $("about-author").href = info.authorUrl;
      show($("about-filepipe"), info.filePipeUrl);
      show($("about-obtainx"), info.obtainXUrl);
      $("about-more").classList.remove("hidden");

      show($("about-privacy"), info.privacyUrl);
      show($("about-terms"), info.termsUrl);
      $("about-links").classList.remove("hidden");
    }

    // On opening, and once after signing in so the window opens complete. The sign-in page gets the links only; a
    // signed-in browser also gets the version, so what was fetched for one isn't reused for the other.
    function load() {
      const who = appState.token || "";
      if (info && infoFor === who) return Promise.resolve();
      if (loading && loadingFor === who) return loading;
      loadingFor = who;
      const request = apiFetch("/api/about")
        .then((data) => {
          if (who !== (appState.token || "")) return; // signed in or out meanwhile: that asks again
          info = data;
          infoFor = who;
          fill();
        })
        .catch(() => {})
        .finally(() => {
          if (loading === request) loading = null;
        });
      loading = request;
      return request;
    }

    for (const trigger of document.querySelectorAll("[data-about-open]")) {
      trigger.addEventListener("click", () => {
        dialog.open();
        load();
      });
    }

    return { load, isOpen: dialog.isOpen, close: dialog.close };
  }

  // ---------------------------------------------------------------------------------------------
  // Pairing by QR code: this page shows a code holding a remember:// link, the phone's camera reads it, Remember asks
  // its owner "Connect this browser?", and the answer comes back here while the page polls. Nothing in the code is
  // secret: the secret that collects the session never leaves this page.
  // ---------------------------------------------------------------------------------------------

  const QR_POLL_MS = 1500;
  const QR_BORDER_MODULES = 3;
  const qrPairing = { run: 0, id: "", secret: "", expiresAt: 0, pollTimer: null, retryTimer: null, refreshWhenVisible: false };

  function resetQrPairing() {
    qrPairing.run++; // anything still in flight belongs to an attempt that is over
    clearTimeout(qrPairing.pollTimer);
    clearTimeout(qrPairing.retryTimer);
    qrPairing.id = "";
    qrPairing.secret = "";
    qrPairing.refreshWhenVisible = false;
  }

  function stopQrPairing() {
    resetQrPairing();
    elements.authQr.classList.add("hidden");
  }

  function setQrStatus(text, offerRefresh) {
    elements.authQrStatus.textContent = text;
    elements.authQrStatus.classList.toggle("hidden", !text);
    elements.authQrRefresh.classList.toggle("hidden", !offerRefresh);
  }

  // The QR code as an SVG: black modules on white, with a quiet border, drawn as one path so it stays sharp at any size.
  function buildQrSvg(text) {
    const qr = qrcodegen.QrCode.encodeText(text, qrcodegen.QrCode.Ecc.MEDIUM);
    const size = qr.size + QR_BORDER_MODULES * 2;
    let modules = "";
    for (let y = 0; y < qr.size; y++) {
      for (let x = 0; x < qr.size; x++) {
        if (qr.getModule(x, y)) modules += `M${x + QR_BORDER_MODULES},${y + QR_BORDER_MODULES}h1v1h-1z`;
      }
    }
    const ns = "http://www.w3.org/2000/svg";
    const svg = document.createElementNS(ns, "svg");
    svg.setAttribute("viewBox", `0 0 ${size} ${size}`);
    svg.setAttribute("shape-rendering", "crispEdges");
    svg.setAttribute("aria-hidden", "true");
    const background = document.createElementNS(ns, "rect");
    background.setAttribute("width", String(size));
    background.setAttribute("height", String(size));
    background.setAttribute("fill", "#ffffff");
    const path = document.createElementNS(ns, "path");
    path.setAttribute("d", modules);
    path.setAttribute("fill", "#000000");
    svg.append(background, path);
    return svg;
  }

  async function startQrPairing() {
    resetQrPairing();
    if (appState.token || !window.qrcodegen) return;
    const run = qrPairing.run;
    let created;
    try {
      const res = await fetch("/api/pair/request", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: "{}",
      });
      if (res.status === 429) {
        // Asked again within a moment of the last time (a quick reload): try again shortly.
        const wait = Number(res.headers.get("Retry-After")) || 2;
        qrPairing.retryTimer = setTimeout(() => {
          if (run === qrPairing.run) startQrPairing();
        }, wait * 1000 + 100);
        return;
      }
      if (!res.ok) throw new Error(`Request failed (${res.status})`);
      created = await res.json();
    } catch (_) {
      if (run === qrPairing.run) elements.authQr.classList.add("hidden"); // the PIN above still works
      return;
    }
    if (run !== qrPairing.run) return;
    qrPairing.id = created.id;
    qrPairing.secret = created.secret;
    qrPairing.expiresAt = Date.now() + created.expiresIn * 1000;
    elements.authQrImage.replaceChildren(buildQrSvg(created.link));
    elements.authQrCode.textContent = created.code;
    setQrStatus("", false);
    elements.authQr.classList.remove("hidden");
    qrPairing.pollTimer = setTimeout(() => pollQrPairing(run), QR_POLL_MS);
  }

  async function pollQrPairing(run) {
    if (run !== qrPairing.run) return;
    let answer = null;
    try {
      const res = await fetch("/api/pair/status", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ id: qrPairing.id, secret: qrPairing.secret }),
      });
      answer = await res.json();
    } catch (_) {
      // The phone is out of reach for a moment. Keep asking until the request would have run out anyway.
      if (Date.now() > qrPairing.expiresAt + QR_POLL_MS * 4) answer = { status: "expired" };
    }
    if (run !== qrPairing.run) return;
    const status = answer && answer.status;
    if (status === "approved" && answer.token) {
      stopQrPairing();
      signInWithToken(answer.token);
    } else if (status === "declined") {
      resetQrPairing();
      setQrStatus("Declined on your phone.", true);
    } else if (status === "expired") {
      resetQrPairing();
      if (document.hidden) {
        // Don't keep asking the phone for new codes from a tab nobody is looking at.
        qrPairing.refreshWhenVisible = true;
        setQrStatus("This QR code has expired.", true);
      } else {
        startQrPairing();
      }
    } else {
      qrPairing.pollTimer = setTimeout(() => pollQrPairing(run), QR_POLL_MS);
    }
  }

  // Ends this browser's session on the phone, so its token stops working everywhere, then returns to the PIN screen.
  async function signOut() {
    try {
      await apiFetch("/api/logout", { method: "POST", body: "{}" });
    } catch (_) {}
    handleUnauthorized();
  }

  function closeWebSocket() {
    clearTimeout(appState.wsReconnectTimer);
    appState.wsAttempt++;
    if (appState.ws) {
      try {
        appState.ws.onclose = null;
        appState.ws.close();
      } catch (_) {}
      appState.ws = null;
    }
  }

  function connectWebSocket() {
    if (!appState.token) return;
    closeWebSocket();
    setConnectionStatus("connecting", "Connecting…");
    openSocket(++appState.wsAttempt);
  }

  // A browser can't put an Authorization header on a WebSocket, and the token must not sit in a URL. So the page
  // first asks for a one-time ticket (token in a header, as for every other call) and the socket's URL carries
  // that ticket, which works once and only for a few seconds.
  async function openSocket(attempt) {
    let opened = false;
    const onDown = () => {
      if (attempt !== appState.wsAttempt) return; // closed on purpose, or a newer connect took over
      setConnectionStatus("offline", "Reconnecting…");
      // A socket that never opens usually means this browser was signed out; one REST call finds out (401).
      if (!opened && ++appState.wsFailures >= 3) {
        appState.wsFailures = 0;
        loadNotes();
      }
      appState.wsReconnectTimer = setTimeout(() => {
        appState.wsReconnectDelay = Math.min(appState.wsReconnectDelay * 1.6, 10000);
        connectWebSocket();
      }, appState.wsReconnectDelay);
    };

    let socket;
    try {
      const { ticket } = await apiFetch("/api/ws-ticket", { method: "POST", body: "{}" });
      if (attempt !== appState.wsAttempt) return;
      const proto = location.protocol === "https:" ? "wss:" : "ws:";
      socket = new WebSocket(`${proto}//${location.host}/ws?ticket=${encodeURIComponent(ticket)}`);
    } catch (err) {
      // "Unauthorized": apiFetch has already sent the page back to the PIN screen.
      if (err.message !== "Unauthorized") onDown();
      return;
    }
    appState.ws = socket;

    socket.onopen = () => {
      opened = true;
      appState.wsFailures = 0;
      appState.wsReconnectDelay = 1000;
      setConnectionStatus("online", "Live on Wi-Fi");
      // Anything that changed while we were disconnected was never pushed, so catch up (and say what became overdue
      // meanwhile, e.g. while the computer slept).
      if (appState.wsEverOpened) {
        appState.digestPending = true;
        onNotesChanged();
      }
      appState.wsEverOpened = true;
    };

    socket.onmessage = (event) => {
      try {
        const payload = JSON.parse(event.data);
        if (payload.type === "notes_changed") onNotesChanged();
      } catch (_) {}
    };

    socket.onclose = onDown;
  }

  function onNotesChanged() {
    loadNotes();
    if (!isFullActiveView()) refreshReminderIndex();
  }

  // ---------------------------------------------------------------------------------------------
  // Loading + list state
  // ---------------------------------------------------------------------------------------------

  function backendShelfForUiShelf(uiShelf) {
    if (uiShelf === "archived") return "archived";
    if (uiShelf === "trashed") return "trashed";
    return "active";
  }

  function isFullActiveView() {
    return backendShelfForUiShelf(appState.shelf) === "active" && !appState.searchQuery.trim();
  }

  function saveViewPrefs() {
    localStorage.setItem(
      VIEW_PREFS_KEY,
      JSON.stringify({
        typeFilter: appState.typeFilter,
        groupBy: appState.groupBy,
        sortKey: appState.sortKey,
        sortDir: appState.sortDir,
        selectedTags: appState.selectedTags,
        ...Object.fromEntries(Object.values(NOTE_FILTERS).map(([key]) => [key, appState[key]])),
      }),
    );
  }

  const sameTag = (a, b) => a.toLowerCase() === b.toLowerCase();
  const tagIsOn = (tag) => appState.selectedTags.some((on) => sameTag(on, tag));

  // Anything narrowing the list right now: a filter, the type, or a tag.
  function anyFilterActive() {
    return appState.typeFilter !== "ALL" || appState.selectedTags.length > 0 || Object.values(NOTE_FILTERS).some(([key]) => appState[key]);
  }

  function setDropdownValue(valueElement, menuElement, selectedValue) {
    let matchedLabel = null;
    menuElement.querySelectorAll(".dropdown-option").forEach((optionBtn) => {
      const isMatch = optionBtn.dataset.value === selectedValue;
      optionBtn.setAttribute("aria-selected", String(isMatch));
      if (isMatch) {
        const labelNode = optionBtn.querySelector(".dropdown-option-label");
        matchedLabel = labelNode ? labelNode.textContent : optionBtn.textContent;
      }
    });
    if (matchedLabel !== null) valueElement.textContent = matchedLabel;
  }

  function closeToolbarDropdowns(restoreFocus) {
    let closedAny = false;
    [
      [elements.groupByBtn, elements.groupByMenu],
      [elements.sortByBtn, elements.sortByMenu],
    ].forEach(([triggerBtn, menuElement]) => {
      if (!menuElement.classList.contains("hidden")) {
        menuElement.classList.add("hidden");
        triggerBtn.setAttribute("aria-expanded", "false");
        closedAny = true;
        if (restoreFocus) triggerBtn.focus();
      }
    });
    return closedAny;
  }

  function syncToolbarUi() {
    elements.typeFilterBtns.forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.type === appState.typeFilter);
    });
    if (appState.groupBy) setDropdownValue(elements.groupByValue, elements.groupByMenu, appState.groupBy);
    if (appState.sortKey) setDropdownValue(elements.sortByValue, elements.sortByMenu, appState.sortKey);
    const isDesc = appState.sortDir === "DESC";
    elements.sortDirBtn.textContent = isDesc ? "↓" : "↑";
    elements.sortDirBtn.title = isDesc ? "Descending (click for ascending)" : "Ascending (click for descending)";
    // The sidebar's Filters show their on / off state here too.
    elements.filterItems.forEach((item) => {
      const on = Boolean(appState[NOTE_FILTERS[item.dataset.filter][0]]);
      item.classList.toggle("on", on);
      item.setAttribute("aria-checked", String(on));
    });
    elements.clearFiltersBtn.classList.toggle("hidden", !anyFilterActive());
  }

  function refreshViewer() {
    if (appState.viewingNoteId === null) return;
    const fresh = findNote(appState.viewingNoteId);
    if (fresh) {
      renderViewer(fresh);
    } else {
      closeViewer();
    }
  }

  async function loadNotes() {
    if (!appState.token) return;
    const seq = ++appState.loadSeq;
    const shelf = backendShelfForUiShelf(appState.shelf);
    const params = new URLSearchParams({ shelf });
    if (appState.searchQuery.trim()) {
      params.set("q", appState.searchQuery.trim());
    }
    if (appState.groupBy) params.set("groupBy", appState.groupBy);
    if (appState.sortKey) params.set("sortKey", appState.sortKey);
    if (appState.sortDir) params.set("sortDir", appState.sortDir);
    try {
      const data = await apiFetch(`/api/notes?${params.toString()}`);
      if (seq !== appState.loadSeq) return; // a newer request superseded this one
      appState.notes = data.notes || [];
      appState.sections = data.sections || [];
      appState.tags = data.tags || [];
      appState.tagColors = data.tagColors || {};
      // A ticked tag that no longer exists anywhere (its last note changed on the phone) would leave an
      // invisible filter on, so drop it.
      const stillThere = appState.selectedTags.filter((on) => appState.tags.some((tag) => sameTag(tag, on)));
      if (stillThere.length !== appState.selectedTags.length) {
        appState.selectedTags = stillThere;
        saveViewPrefs();
      }
      applyAccent(data.accent);
      applyPureBlack(data.pureBlack);
      applyLiquidGlass(data.liquidGlass);
      if (data.maxUploadBytes) appState.maxUploadBytes = data.maxUploadBytes;
      if (data.viewOptions) {
        if (!appState.groupBy) appState.groupBy = data.viewOptions.groupBy;
        if (!appState.sortKey) appState.sortKey = data.viewOptions.sortKey;
        if (!appState.sortDir) appState.sortDir = data.viewOptions.sortDir;
      }
      syncToolbarUi();
      renderTags();
      renderNotes();
      revealPendingNote();
      refreshViewer();
      if (isFullActiveView()) updateReminderIndex(appState.notes);
    } catch (err) {
      appState.pendingRevealId = null;
      if (err.message !== "Unauthorized") {
        showToast(err.message);
      }
    }
  }

  // The first list drawn after a note is created here scrolls to its card (if the filters show it), as the phone does for
  // imported notes. Whatever the outcome, that is the only time: later reloads leave the scroll position alone.
  function revealPendingNote() {
    const id = appState.pendingRevealId;
    if (id === null) return;
    appState.pendingRevealId = null;
    const card = elements.notesContainer.querySelector(`.note-card[data-note-id="${id}"]`);
    if (!card) return;
    const group = card.closest(".section-group");
    if (group && group.classList.contains("collapsed")) {
      // Opened for now only (the saved choice stays), like the Overdue shortcut.
      group.classList.remove("collapsed");
      group.querySelector(".section-header-btn")?.setAttribute("aria-expanded", "true");
    }
    const rect = card.getBoundingClientRect();
    const topEdge = elements.topbar.offsetHeight + 8; // the top bar is sticky, so stop below it rather than under it
    if (rect.top >= topEdge && rect.bottom <= window.innerHeight) return; // already on screen
    const gap = Math.max(topEdge, (window.innerHeight - rect.height) / 2); // centred, unless the card is taller than the window
    const calm = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    window.scrollTo({ top: Math.max(0, rect.top + window.scrollY - gap), behavior: calm ? "auto" : "smooth" });
  }

  function filteredNotes() {
    return appState.notes.filter((note) => {
      if (appState.typeFilter !== "ALL" && note.kind !== appState.typeFilter) return false;
      if (!appState.selectedTags.every((on) => (note.tags || []).some((tag) => sameTag(tag, on)))) return false;
      return Object.values(NOTE_FILTERS).every(([key, passes]) => !appState[key] || passes(note));
    });
  }

  function clearAllFilters() {
    appState.typeFilter = "ALL";
    appState.selectedTags = [];
    Object.values(NOTE_FILTERS).forEach(([key]) => {
      appState[key] = false;
    });
    saveViewPrefs();
    syncToolbarUi();
    renderTags();
    renderNotes();
    refreshViewer();
  }

  function setShelf(shelf) {
    appState.shelf = shelf;
    appState.selected.clear();
    elements.navItems.forEach((item) => item.classList.toggle("active", item.dataset.shelf === shelf));
  }

  function renderTags() {
    elements.tagList.innerHTML = "";
    if (!appState.tags.length) {
      elements.tagList.appendChild(node("span", "badge", "No tags yet"));
      return;
    }
    // One tick-box row per tag, built exactly like the Filters rows above it (the tag's colour dot sits
    // where a filter's icon does).
    appState.tags.forEach((tag) => {
      const on = tagIsOn(tag);
      const row = node("button", `filter-item tag-item${on ? " on" : ""}`);
      row.type = "button";
      row.setAttribute("role", "checkbox");
      row.setAttribute("aria-checked", String(on));
      row.title = tag;
      const dot = node("span", "nav-icon");
      dot.appendChild(makeTagDot(tag));
      const box = node("span", "check");
      box.setAttribute("aria-hidden", "true");
      row.append(dot, node("span", "tag-name", tag), box);
      row.addEventListener("click", () => {
        appState.selectedTags = tagIsOn(tag) ? appState.selectedTags.filter((ticked) => !sameTag(ticked, tag)) : [...appState.selectedTags, tag];
        saveViewPrefs();
        // Flip this row in place (a rebuild would drop keyboard focus); "Clear" rebuilds them all via renderTags().
        row.classList.toggle("on", tagIsOn(tag));
        row.setAttribute("aria-checked", String(tagIsOn(tag)));
        syncToolbarUi();
        renderNotes();
      });
      elements.tagList.appendChild(row);
    });
  }

  function renderNotes() {
    const notes = filteredNotes();
    elements.emptyTrashBtn.classList.toggle("hidden", appState.shelf !== "trashed" || notes.length === 0);
    if (cardHeroObserver) cardHeroObserver.disconnect(); // the cards it watched are about to go
    elements.notesContainer.innerHTML = "";

    if (!notes.length) {
      const empty = node("div", "empty-state");
      if (anyFilterActive() && appState.notes.length > 0) {
        // Notes exist, the filters just exclude them all: say so, and offer the way out.
        empty.appendChild(node("h2", "", "No notes match"));
        empty.appendChild(node("p", "", "Every filter that is on has to match, so combining several can leave nothing."));
        const clear = node("button", "btn btn-tonal", "Clear filters");
        clear.type = "button";
        clear.addEventListener("click", clearAllFilters);
        empty.appendChild(clear);
      } else {
        empty.appendChild(node("h2", "", "Nothing here"));
        const hint = node("p");
        hint.append("Press ", node("strong", "", "N"), " for a new note or ", node("strong", "", "L"), " for a checklist.");
        empty.appendChild(hint);
      }
      elements.notesContainer.appendChild(empty);
    } else {
      renderNoteGroups(notes);
    }

    // Drop selections that scrolled out of view (deleted, filtered away, moved shelf).
    const visibleIds = new Set(notes.map((note) => note.id));
    appState.selected.forEach((id) => {
      if (!visibleIds.has(id)) appState.selected.delete(id);
    });
    syncSelectionUi();
  }

  function renderNoteGroups(notes) {
    if (appState.shelf === "archived" || appState.shelf === "trashed") {
      appendNoteGroup(appState.shelf.toUpperCase(), appState.shelf === "archived" ? "Archived" : "Trash", notes);
      return;
    }

    if (appState.sections && appState.sections.length > 0) {
      const visibleById = new Map(notes.map((note) => [note.id, note]));
      let renderedAny = false;
      appState.sections.forEach((section) => {
        const sectionNotes = (section.noteIds || []).map((id) => visibleById.get(id)).filter(Boolean);
        if (sectionNotes.length > 0) {
          appendNoteGroup(section.key || section.label || "NOTES", section.label || "Notes", sectionNotes);
          renderedAny = true;
        }
      });
      if (renderedAny) return;
    }

    const pinned = notes.filter((note) => note.pinned && !note.completedAt);
    const active = notes.filter((note) => !note.pinned && !note.completedAt);
    const done = notes.filter((note) => Boolean(note.completedAt));

    if (pinned.length) appendNoteGroup("PINNED", "Pinned", pinned);
    if (active.length) appendNoteGroup("NOTES", "Notes", active);
    if (done.length) appendNoteGroup("DONE", "Done", done);
  }

  function saveCollapsedSections() {
    localStorage.setItem(COLLAPSED_SECTIONS_KEY, JSON.stringify(Array.from(appState.collapsedSections)));
  }

  // The glyph the phone puts ahead of each section that holds its place whatever the sort (see bookendBadgeSymbol).
  const SECTION_BADGE_SYMBOLS = { PINNED: "push_pin", OVERDUE: "alarm", DONE: "check_circle" };

  function appendNoteGroup(sectionKey, heading, notes) {
    const group = node("section");
    const isCollapsed = Boolean(heading) && appState.collapsedSections.has(sectionKey);
    // The Overdue section's count reads in the error color, like the phone's Overdue header.
    group.className = `section-group${isCollapsed ? " collapsed" : ""}${sectionKey === "OVERDUE" ? " section-overdue" : ""}`;
    group.dataset.section = sectionKey;
    if (heading) {
      const headerBtn = node("button", "section-header-btn");
      headerBtn.type = "button";
      headerBtn.setAttribute("aria-expanded", String(!isCollapsed));
      const badgeSymbol = SECTION_BADGE_SYMBOLS[sectionKey];
      headerBtn.append(node("span", "section-chevron", "▾"));
      if (badgeSymbol) headerBtn.append(makeSym(badgeSymbol, `section-badge${sectionKey === "PINNED" ? " section-badge-pin" : ""}`));
      headerBtn.append(node("span", "", heading), node("span", "section-count", String(notes.length)));
      headerBtn.addEventListener("click", () => {
        const nextCollapsed = !appState.collapsedSections.has(sectionKey);
        if (nextCollapsed) {
          appState.collapsedSections.add(sectionKey);
        } else {
          appState.collapsedSections.delete(sectionKey);
        }
        saveCollapsedSections();
        group.classList.toggle("collapsed", nextCollapsed);
        headerBtn.setAttribute("aria-expanded", String(!nextCollapsed));
      });
      group.appendChild(headerBtn);
    }
    const grid = node("div", "notes-grid");
    notes.forEach((note) => grid.appendChild(createNoteCard(note)));
    group.appendChild(grid);
    elements.notesContainer.appendChild(group);
  }

  // ---------------------------------------------------------------------------------------------
  // Shared rendering bits (cards, viewer and alerts all use these)
  // ---------------------------------------------------------------------------------------------

  // The phone always writes a weekly rule's weekdays and a monthly rule's day explicitly, even when that is
  // just what the reminder's own date already says ("weekly" on a Monday carries {Mon}; "monthly" on the 1st
  // carries day_of_month 1). `anchor` is the date the schedule is built on (a snoozed reminder keeps its
  // original time there). Weekdays use Calendar numbering (Sunday = 1), like the phone's JSON.
  const WEEKDAY_SHORT = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
  const NTH_WORDS = ["1st", "2nd", "3rd", "4th", "last"];

  function anchorOf(reminder) {
    return reminder.originalReminderAt || reminder.reminderAt;
  }

  // What the rule says beyond its reminder's date: "" for plain weekly/monthly, else " on Mon, Wed" etc.
  function recurrenceDetail(rule, anchor) {
    const date = new Date(anchor);
    if (rule.unit === "WEEK" && rule.daysOfWeek && rule.daysOfWeek.length) {
      const days = rule.daysOfWeek.slice().sort((a, b) => a - b);
      if (days.length === 1 && days[0] === date.getDay() + 1) return "";
      return ` on ${days.map((day) => WEEKDAY_SHORT[day - 1]).join(", ")}`;
    }
    const mode = rule.unit === "MONTH" ? rule.monthlyMode : null;
    if (mode && mode.type === "day_of_month") {
      return mode.day === date.getDate() ? "" : ` on day ${mode.day}`;
    }
    if (mode && mode.type === "nth_weekday") {
      return ` on the ${NTH_WORDS[mode.ordinal - 1] || mode.ordinal} ${WEEKDAY_SHORT[mode.weekday - 1]}`;
    }
    return "";
  }

  // A rule the repeat dropdown can say as it is: every hour/day/week/month/year, nothing more.
  function isSimpleRule(rule, anchor) {
    return (
      Boolean(rule) &&
      Boolean(UNIT_NAMES[rule.unit]) &&
      (rule.interval || 1) === 1 &&
      (rule.endKind || "NEVER") === "NEVER" &&
      recurrenceDetail(rule, anchor) === ""
    );
  }

  function describeRecurrence(rule, anchor) {
    const unit = UNIT_NAMES[rule.unit];
    if (!unit) return "repeats";
    const interval = rule.interval || 1;
    const base = interval > 1 ? `every ${interval} ${unit}s` : REPEAT_PRESETS.find(([value]) => value === rule.unit)[1].toLowerCase();
    let end = "";
    if (rule.endKind === "ON_DATE" && rule.endDate) {
      const endDate = new Date(rule.endDate);
      end = ` until ${endDate.toLocaleDateString(undefined, {
        month: "short",
        day: "numeric",
        year: endDate.getFullYear() === new Date().getFullYear() ? undefined : "numeric",
      })}`;
    }
    else if (rule.endKind === "AFTER_COUNT" && rule.endCount) end = `, ${rule.endCount} left`;
    return base + recurrenceDetail(rule, anchor) + end;
  }

  function remindersOf(note) {
    if (note.reminders && note.reminders.length) return note.reminders;
    return note.reminderAt ? [{ reminderAt: note.reminderAt }] : [];
  }

  // Snooze only makes sense once a reminder has come due (that's when the phone offers it too);
  // before that there is nothing to postpone.
  function isDue(note) {
    if (note.completedAt) return false;
    const now = Date.now();
    return remindersOf(note).some((reminder) => reminder.reminderAt <= now);
  }

  // A reminder has come due and the note is not done: the phone's test for its Overdue section and the card's overdue look.
  function hasOverdueReminder(note) {
    if (note.completedAt) return false;
    const now = Date.now();
    return remindersOf(note).some((reminder) => reminder.reminderAt < now);
  }

  function renderReminderBadges(note, container, limit = Infinity) {
    const reminders = remindersOf(note).slice().sort((a, b) => a.reminderAt - b.reminderAt);
    reminders.slice(0, limit).forEach((reminder) => {
      const overdue = reminder.reminderAt < Date.now() && !note.completedAt;
      const repeat = reminder.recurrence ? ` ↻ ${describeRecurrence(reminder.recurrence, anchorOf(reminder))}` : "";
      const urgent = note.importance === "CRITICAL" ? "!! " : "";
      const badge = node("span", `badge ${overdue ? "badge-overdue" : "badge-reminder"}`);
      // The phone's bell ahead of the date: the "active" one, with the date, in the error color once the reminder has come due.
      badge.appendChild(makeSym(overdue ? "notifications_active" : "notifications"));
      badge.append(`${urgent}${formatDateTime(reminder.reminderAt)}${repeat}`);
      container.appendChild(badge);
    });
    if (reminders.length > limit) {
      container.appendChild(node("span", "badge", `+${reminders.length - limit} more`));
    }
  }

  function renderAttachmentLinks(note, container) {
    container.innerHTML = "";
    (note.attachments || []).forEach((attachment) => {
      const link = node("a", "attachment-link", `📎 ${attachment.displayName}`);
      link.href = attachment.url;
      link.target = "_blank";
      link.rel = "noopener";
      container.appendChild(link);
    });
  }

  // What a notification action points at, in words: the contact / app / shortcut name the phone stored, else the raw target.
  function notifActionTarget(action) {
    switch (action.type) {
      case "OPEN_APP":
        return action.extra || action.details || "";
      case "OPEN_SHORTCUT":
        return action.extra || "";
      default:
        if (!(NOTIF_ACTION_TYPES[action.type] || {}).field) return ""; // acts on the note itself
        return action.extra && action.extra !== action.details ? `${action.details} (${action.extra})` : action.details || "";
    }
  }

  // `act` names an entry in NOTE_ACTIONS; leave it null for buttons that attach their own handler.
  function makeIconAction(symbol, title, act = null, active = false) {
    const btn = node("button", `icon-btn${active ? " active" : ""}`, symbol);
    btn.type = "button";
    btn.title = title;
    if (act) btn.dataset.act = act;
    return btn;
  }

  // ---------------------------------------------------------------------------------------------
  // Note actions (one table, driven by data-act on card / viewer / editor buttons)
  // ---------------------------------------------------------------------------------------------

  async function leaveAfter(pending) {
    const result = await pending;
    if (result) {
      closeViewer();
      closeEditor();
    }
    return result;
  }

  const NOTE_ACTIONS = {
    "toggle-done": (note) => runNoteAction([note.id], note.completedAt ? "undone" : "done"),
    "toggle-pin": (note) => runNoteAction([note.id], note.pinned ? "unpin" : "pin"),
    "toggle-star": (note) => runNoteAction([note.id], note.starred ? "unstar" : "star"),
    "toggle-notify": (note) => toggleNoteNotification(note),
    "done-leave": (note) => leaveAfter(runNoteAction([note.id], note.completedAt ? "undone" : "done")),
    "toggle-archive": (note) => leaveAfter(runNoteAction([note.id], note.archived ? "unarchive" : "archive")),
    trash: (note) => leaveAfter(runNoteAction([note.id], "trash")),
    restore: (note) => leaveAfter(runNoteAction([note.id], "restore")),
    delete: async (note) => {
      if (!confirm("Permanently delete this note?")) return;
      await leaveAfter(runNoteAction([note.id], "delete"));
    },
    snooze: (note, trigger) => chooseSnooze(note, trigger),
  };

  document.addEventListener("click", (event) => {
    const trigger = event.target.closest("[data-act]");
    if (!trigger) return;
    const context = trigger.closest("[data-note-id]");
    const action = NOTE_ACTIONS[trigger.dataset.act];
    const note = context ? findNote(Number(context.dataset.noteId)) : null;
    if (!action || !note) return;
    Promise.resolve(action(note, trigger)).catch((err) => showToast(err.message));
  });

  // ---------------------------------------------------------------------------------------------
  // Cards + selection
  // ---------------------------------------------------------------------------------------------

  function createNoteCard(note) {
    const card = node("article", `note-card${note.completedAt ? " completed" : ""}`);
    card.dataset.noteId = note.id;
    if ((note.tags || []).length > 0 && !note.hasPicture) {
      card.classList.add("has-strip");
      card.style.setProperty("--tag-strip", tagStripBackground(note.tags));
    }
    card.addEventListener("click", (event) => {
      if (event.target.closest("[data-act], .card-check-row, .card-check")) return;
      if (appState.selected.size > 0) {
        toggleSelected(note.id);
      } else {
        openViewer(note);
      }
    });

    if (note.hasPicture) {
      const frame = node("div", "note-hero hero-frame");
      const img = node("img");
      img.alt = "";
      img.loading = "lazy";
      frame.appendChild(img);
      card.appendChild(frame);
      watchHero(frame, cardHeroObserver);
      showHero(img, note.heroUrl, note.heroFraming);
    }

    // A starred note carries the phone's big tilted star behind its content, in the top-right corner, and (unless a picture
    // covers the card) the soft amber glow spreading out from it. Both are ornament only.
    if (note.starred) {
      if (!note.hasPicture) {
        const glow = node("span", "card-glow");
        glow.setAttribute("aria-hidden", "true");
        card.appendChild(glow);
      }
      const star = node("span", "sym card-star", "star");
      star.setAttribute("aria-hidden", "true");
      card.appendChild(star);
    }
    // A reminder that has come due gets the same treatment in scarlet: the "active" bell watermark and (unless a picture covers
    // the card) a glow behind it. On a starred note it sits beside the star rather than on top of it.
    if (hasOverdueReminder(note)) {
      const besideStar = note.starred ? " beside-star" : "";
      if (!note.hasPicture) {
        const glow = node("span", `card-glow card-glow-overdue${besideStar}`);
        glow.setAttribute("aria-hidden", "true");
        card.appendChild(glow);
      }
      const mark = node("span", `sym card-overdue-mark${besideStar}`, "notifications_active");
      mark.setAttribute("aria-hidden", "true");
      card.appendChild(mark);
    }

    const content = node("div", "note-card-content");
    const header = node("div", "note-header");
    const icon = makeNoteIcon(note.icon);
    if (icon) header.appendChild(icon);
    if (note.title) header.appendChild(node("div", "note-title", note.title));
    if (header.childElementCount > 0) content.appendChild(header);

    if (note.kind === "LIST") {
      const listEl = node("div", "card-checklist");
      const checklist = orderChecklist(note.items || []);
      const items = checklist.active.concat(checklist.done);
      if (items.length === 0) content.appendChild(node("div", "note-body-snippet card-empty", "Empty list"));
      items.slice(0, 8).forEach((item) => {
        const row = node("label", `card-check-row${item.checked ? " checked" : ""}${item.depth > 0 ? " nested" : ""}`);
        const checkbox = node("input");
        checkbox.type = "checkbox";
        checkbox.checked = Boolean(item.checked);
        checkbox.disabled = isReadOnly(note);
        checkbox.addEventListener("change", () => toggleChecklistItem(note.id, item.id));
        row.append(checkbox, node("span", "", item.text));
        listEl.appendChild(row);
      });
      if (items.length > 8) listEl.appendChild(node("div", "badge", `+${items.length - 8} more items`));
      if (items.length > 0) content.appendChild(listEl);
    } else if ((note.body || "").trim()) {
      const snippet = node("div", "note-body-snippet");
      snippet.innerHTML = MD.cardSnippet(note.body, 320);
      content.appendChild(snippet);
    } else {
      // Like the phone: a dim "Empty note" in the body's place, so the chips never sit right under the title.
      content.appendChild(node("div", "note-body-snippet card-empty", "Empty note"));
    }

    const badges = node("div", "note-badges");
    renderReminderBadges(note, badges, 1);
    (note.tags || []).forEach((tag) => badges.appendChild(makeTagBadge(tag)));
    if (badges.childElementCount > 0) content.appendChild(badges);
    card.appendChild(content);

    const actions = node("div", "note-card-actions");
    // Selection checkbox sits at the left of the action row so it never covers the title or picture.
    // Drawn like the sidebar's tick boxes: a real (visually hidden) checkbox for keyboard + screen readers,
    // and the same .check box the Filters use.
    const select = node("label", "card-check");
    select.title = "Select";
    const input = node("input", "card-select");
    input.type = "checkbox";
    input.addEventListener("change", () => toggleSelected(note.id));
    const box = node("span", "check");
    box.setAttribute("aria-hidden", "true");
    select.append(input, box);
    actions.appendChild(select);
    if (note.trashed) {
      actions.append(makeIconAction("↩", "Restore", "restore"), makeIconAction("🗑", "Delete forever", "delete"));
    } else if (note.archived) {
      actions.append(makeIconAction("↩", "Unarchive", "toggle-archive"), makeIconAction("🗑", "Move to trash", "trash"));
    } else {
      actions.appendChild(makeIconAction(note.completedAt ? "↩" : "✓", note.completedAt ? "Mark active" : "Mark done", "toggle-done"));
      if (isDue(note)) {
        actions.appendChild(makeIconAction("⏰", "Snooze", "snooze"));
      }
      actions.append(
        makeIconAction("📌", note.pinned ? "Unpin" : "Pin", "toggle-pin", note.pinned),
        makeIconAction(note.starred ? "★" : "☆", note.starred ? "Unstar" : "Star", "toggle-star", note.starred),
      );
      if (canUseManualNotify()) {
        actions.appendChild(makeIconAction("🔔", "Notify", "toggle-notify"));
      }
      actions.append(
        makeIconAction("📦", "Archive", "toggle-archive"),
        makeIconAction("🗑", "Move to trash", "trash"),
      );
    }
    card.appendChild(actions);
    return card;
  }

  function toggleSelected(id) {
    if (appState.selected.has(id)) {
      appState.selected.delete(id);
    } else {
      appState.selected.add(id);
    }
    syncSelectionUi();
  }

  function clearSelection() {
    appState.selected.clear();
    syncSelectionUi();
  }

  function selectAllVisible() {
    filteredNotes().forEach((note) => appState.selected.add(note.id));
    syncSelectionUi();
  }

  function syncSelectionUi() {
    elements.notesContainer.querySelectorAll(".note-card").forEach((card) => {
      const isSelected = appState.selected.has(Number(card.dataset.noteId));
      card.classList.toggle("selected", isSelected);
      card.querySelector(".card-select").checked = isSelected;
    });
    elements.notesContainer.classList.toggle("selecting", appState.selected.size > 0);
    renderBulkBar();
  }

  // Phone behaviour for mixed selections: converge on the "on" state, flip only when all already match.
  function bulkButtonsFor(selectedNotes) {
    if (appState.shelf === "trashed") return [["restore", "Restore"], ["delete", "Delete forever", "danger"]];
    if (appState.shelf === "archived") return [["unarchive", "Unarchive"], ["trash", "Trash"]];
    const all = (predicate) => selectedNotes.every(predicate);
    return [
      all((note) => note.completedAt) ? ["undone", "Not done"] : ["done", "Done"],
      all((note) => note.pinned) ? ["unpin", "Unpin"] : ["pin", "Pin"],
      all((note) => note.starred) ? ["unstar", "Unstar"] : ["star", "Star"],
      ["archive", "Archive"],
      ["trash", "Trash"],
    ];
  }

  function renderBulkBar() {
    const selectedNotes = appState.notes.filter((note) => appState.selected.has(note.id));
    const selecting = selectedNotes.length > 0;
    elements.bulkBar.classList.toggle("hidden", !selecting);
    elements.searchWrap.classList.toggle("hidden", selecting);
    elements.topbarActions.classList.toggle("hidden", selecting);
    if (!selecting) return;
    elements.bulkCount.textContent = `${selectedNotes.length} selected`;
    elements.bulkActions.innerHTML = "";
    bulkButtonsFor(selectedNotes).forEach(([action, label, tone]) => {
      const btn = node("button", `btn btn-sm ${tone === "danger" ? "btn-danger" : "btn-tonal"}`, label);
      btn.type = "button";
      btn.addEventListener("click", async () => {
        const ids = selectedNotes.map((note) => note.id);
        if (action === "delete" && !confirm(`Permanently delete ${ids.length} note(s)?`)) return;
        clearSelection();
        await runNoteAction(ids, action);
      });
      elements.bulkActions.appendChild(btn);
    });
  }

  // ---------------------------------------------------------------------------------------------
  // Viewer
  // ---------------------------------------------------------------------------------------------

  function openViewer(note, { animate = true } = {}) {
    appState.viewingNoteId = note.id;
    renderViewer(note);
    elements.viewerBackdrop.classList.toggle("no-animate", !animate);
    elements.viewerBackdrop.classList.remove("hidden");
  }

  function closeViewer() {
    photo.close(); // the note can vanish (changed on the phone) while its picture is open full size
    closeViewerSheet();
    closeViewerMenu();
    elements.viewerBackdrop.classList.add("hidden");
    appState.viewingNoteId = null;
  }

  function openViewerSheet() {
    setViewerBehindSheet(true);
    elements.viewerSheetScrim.classList.remove("hidden");
    elements.viewerSheetAttachments.classList.remove("hidden");
    elements.viewerSheetAttachments.focus({ preventScroll: true });
  }

  function viewerSheetOpen() {
    return !elements.viewerSheetAttachments.classList.contains("hidden");
  }

  function closeViewerSheet() {
    const wasOpen = viewerSheetOpen();
    elements.viewerSheetAttachments.classList.add("hidden");
    elements.viewerSheetScrim.classList.add("hidden");
    setViewerBehindSheet(false);
    if (wasOpen) elements.voptAttachments.focus({ preventScroll: true });
  }

  function setViewerBehindSheet(inert) {
    elements.viewerModal.querySelectorAll(".editor-topbar, .editor-body, .editor-bottombar").forEach((part) => {
      part.inert = inert;
    });
  }

  function closeViewerMenu() {
    elements.viewerMenu.classList.add("hidden");
    elements.viewerMenuBtn.setAttribute("aria-expanded", "false");
  }

  // Edit mode starts the way it does on the phone, which has no Edit button: tap the title or the text. A link, a
  // tick-box or a selection being made is left alone.
  function editFromViewerText(event) {
    const note = findNote(appState.viewingNoteId);
    if (!note || isReadOnly(note)) return;
    if (event.target.closest("a, input, label, button")) return;
    if (String(window.getSelection()).length > 0) return;
    openEditor(note);
  }

  // A tile in the viewer's options card: on a note that can be edited it opens the editor on that option (the way the
  // phone's tile opens its sheet); the picture opens full size and the files open as a list.
  function wireViewer() {
    [elements.viewerTitle, elements.viewerMarkdown].forEach((part) => part.addEventListener("click", editFromViewerText));
    elements.viewerChecklist.addEventListener("click", (event) => {
      if (event.target === elements.viewerChecklist) editFromViewerText(event);
    });
    const editOn = (sheet) => () => {
      const note = findNote(appState.viewingNoteId);
      if (!note || isReadOnly(note)) return;
      openEditor(note);
      if (sheet) openEditorSheet(sheet);
    };
    elements.voptTags.addEventListener("click", editOn("tags"));
    elements.voptReminders.addEventListener("click", editOn("reminders"));
    elements.voptAction.addEventListener("click", editOn("action"));
    elements.voptBehavior.addEventListener("click", editOn("behavior"));
    elements.voptPicture.addEventListener("click", () => {
      const note = findNote(appState.viewingNoteId);
      if (note && note.hasPicture) elements.viewerHeroBtn.click();
      else editOn(null)();
    });
    elements.voptAttachments.addEventListener("click", () => {
      const note = findNote(appState.viewingNoteId);
      if (note && (note.attachments || []).length) openViewerSheet();
      else editOn("attachments")();
    });
    elements.viewerAttachmentsDone.addEventListener("click", closeViewerSheet);
    elements.viewerSheetScrim.addEventListener("click", closeViewerSheet);
    elements.viewerMenuBtn.addEventListener("click", () => {
      const open = elements.viewerMenu.classList.toggle("hidden") === false;
      elements.viewerMenuBtn.setAttribute("aria-expanded", String(open));
      if (open) refreshMenuGlassMap(elements.viewerMenu);
    });
    elements.viewerModal.addEventListener("click", (event) => {
      if (!event.target.closest(".editor-menu-wrap")) closeViewerMenu();
    });
  }

  function renderViewer(note) {
    elements.viewerModal.dataset.noteId = note.id;
    elements.viewerTitle.textContent = "";
    const viewerIcon = makeNoteIcon(note.icon);
    if (viewerIcon) elements.viewerTitle.appendChild(viewerIcon);
    elements.viewerTitle.appendChild(node("span", "", note.title || "(Untitled)"));

    elements.viewerHeroBtn.classList.toggle("hidden", !note.hasPicture);
    if (note.hasPicture) showHero(elements.viewerHero, note.heroUrl, note.heroFraming);
    else clearHero(elements.viewerHero);

    const settled = isReadOnly(note);
    elements.viewerModal.classList.toggle("editable", !settled);
    const notice = READ_ONLY_NOTICE[note.trashed ? "trashed" : "archived"];
    elements.viewerShelfNotice.classList.toggle("hidden", !settled);
    elements.viewerShelfNotice.classList.toggle("trashed", Boolean(note.trashed));
    elements.viewerShelfNoticeIcon.textContent = notice.icon;
    elements.viewerShelfNoticeTitle.textContent = notice.title;
    elements.viewerShelfNoticeBody.textContent = notice.body;

    if (note.kind === "LIST") {
      elements.viewerMarkdown.classList.add("hidden");
      elements.viewerChecklist.classList.remove("hidden");
      renderViewerChecklist(note);
    } else {
      elements.viewerChecklist.classList.add("hidden");
      elements.viewerMarkdown.classList.remove("hidden");
      elements.viewerMarkdown.classList.toggle("muted", !note.body);
      if (note.body) {
        elements.viewerMarkdown.innerHTML = MD.render(note.body, { interactiveTasks: !isReadOnly(note) });
      } else {
        elements.viewerMarkdown.textContent = "No content";
      }
    }

    renderViewerOptions(note);
    // A tile does something only where there is something to do: edit the note, open its picture, open its files.
    const inert = (button, isInert) => {
      button.classList.toggle("inert", isInert);
      button.setAttribute("aria-disabled", String(isInert));
    };
    [elements.voptTags, elements.voptReminders, elements.voptAction, elements.voptBehavior].forEach((tile) => inert(tile, settled));
    inert(elements.voptPicture, settled && !note.hasPicture);
    inert(elements.voptAttachments, settled && !(note.attachments || []).length);
    renderAttachmentLinks(note, elements.viewerAttachments);
    if (viewerSheetOpen() && !(note.attachments || []).length) closeViewerSheet();

    // The bottom bar, as on the phone: Pin, Star, Notify, Done, Archive, Trash; Unarchive and Trash on an archived note;
    // Restore, Archive and Delete forever on a trashed one.
    const { pinned, starred, completedAt, archived, trashed } = note;
    [elements.viewerPinBtn, elements.viewerStarBtn, elements.viewerCompleteBtn].forEach((button) => {
      button.classList.toggle("hidden", settled);
    });
    elements.viewerNotifyBtn.classList.toggle("hidden", settled || !canUseManualNotify());
    setBarItem(elements.viewerPinBtn, "push_pin", pinned ? "Unpin" : "Pin", Boolean(pinned), Boolean(pinned));
    setBarItem(elements.viewerStarBtn, "star", "Star", Boolean(starred), Boolean(starred));
    setBarItem(elements.viewerNotifyBtn, "notifications", "Notify", false, false);
    setBarItem(elements.viewerCompleteBtn, "check_circle", completedAt ? "Reopen" : "Done", Boolean(completedAt), Boolean(completedAt));
    elements.viewerArchiveBtn.classList.remove("hidden");
    setBarItem(elements.viewerArchiveBtn, archived ? "unarchive" : "archive", archived ? "Unarchive" : "Archive", false, true);
    elements.viewerTrashBtn.classList.toggle("hidden", Boolean(trashed));
    elements.viewerRestoreBtn.classList.toggle("hidden", !trashed);
    elements.viewerDeleteBtn.classList.toggle("hidden", !trashed);

    // The ⋮ menu, as on the phone: Export MD, Convert; plus Snooze while a reminder is due. No entries, no menu.
    const hasMenu = fillNoteMenu(elements.viewerMenu, viewerMenuEntries(note), closeViewerMenu);
    elements.viewerMenuWrap.classList.toggle("hidden", !hasMenu);
    elements.viewerModal.classList.toggle("no-menu", !hasMenu);
    if (!hasMenu) closeViewerMenu();
  }

  function renderViewerChecklist(note) {
    const container = elements.viewerChecklist;
    container.innerHTML = "";
    const { active, done } = orderChecklist(note.items || []);
    active.concat(done).forEach((item, position) => {
      if (done.length > 0 && position === active.length) {
        container.appendChild(node("div", "check-divider", `Completed · ${done.length}`));
      }
      const row = node("div", `viewer-check-row${item.checked ? " checked" : ""}${item.depth > 0 ? " nested" : ""}`);
      const main = node("label", "check-main");
      const checkbox = node("input");
      checkbox.type = "checkbox";
      checkbox.checked = Boolean(item.checked);
      checkbox.disabled = isReadOnly(note);
      checkbox.addEventListener("change", () => toggleChecklistItem(note.id, item.id));
      main.append(checkbox, node("span", "", item.text));
      row.appendChild(main);
      if (item.details) row.appendChild(node("div", "check-details", item.details));
      container.appendChild(row);
    });
  }

  // The body of a note as the API wants it back (reminders omitted = the phone keeps them as they are).
  function payloadFromNote(note) {
    return {
      kind: note.kind,
      title: note.title,
      body: note.body,
      colorIndex: note.colorIndex || 0,
      tags: note.tags || [],
      importance: note.importance,
      items: note.kind === "LIST" ? note.items : [],
      baseUpdatedAt: note.updatedAt,
    };
  }

  // ---------------------------------------------------------------------------------------------
  // The ⋮ menu: the phone's Import MD / Export MD / Convert to checklist (or note), by the phone's rules
  // (ui/edit/NoteMarkdownIo.kt), in the viewer and in the editor.
  // ---------------------------------------------------------------------------------------------

  const MAX_MARKDOWN_BYTES = 512 * 1024;
  const CHECKLIST_LINE = /^(\s*)(?:[-*+]|\d+[.)])\s+\[([ xX])\]\s*(.*)$/;
  const LIST_LINE = /^(\s*)(?:[-*+]|\d+[.)])\s+(.*)$/;
  const RICH_BLOCK = /^\s*(?:#{1,6}\s+|```|~~~|>\s?|(?:-{3,}|\*{3,}|_{3,})\s*$|\|.*\|)/;
  const INDENTED = /^( {2}|\t)/;

  function markdownLines(markdown) {
    return markdown.replace(/\r\n?/g, "\n").split("\n");
  }

  // One `- [ ] text`, `- text` or `1. text` line, or null.
  function parseListLine(line) {
    const task = CHECKLIST_LINE.exec(line);
    if (task) return { indent: task[1], checked: task[2].toLowerCase() === "x", text: task[3].trim() };
    const plain = LIST_LINE.exec(line);
    return plain ? { indent: plain[1], checked: false, text: plain[2].trim() } : null;
  }

  // A note can become a checklist only when every line is a list item (or an indented detail under one): the phone's rule.
  function canConvertToChecklist(markdown) {
    let count = 0;
    let hasTopLevel = false;
    let depth = 0;
    for (const line of markdownLines(markdown)) {
      if (!line.trim()) continue;
      if (RICH_BLOCK.test(line)) return false;
      const item = parseListLine(line);
      if (item) {
        if (!item.text) return false;
        const spaces = Array.from(item.indent).reduce((sum, ch) => sum + (ch === "\t" ? 2 : 1), 0);
        if (spaces >= 4 && depth === 1) return false;
        depth = spaces >= 2 && hasTopLevel ? 1 : 0;
        if (depth === 0) hasTopLevel = true;
        count += 1;
      } else if (!(INDENTED.test(line) && count > 0)) {
        return false;
      }
    }
    return count > 0;
  }

  function markdownToItems(markdown) {
    const items = [];
    let hasTopLevel = false;
    for (const line of markdownLines(markdown)) {
      if (!line.trim()) continue;
      const parsed = parseListLine(line);
      if (parsed) {
        if (!parsed.text) continue;
        const nested = hasTopLevel && (parsed.indent.includes("\t") || parsed.indent.length >= 2);
        if (!nested) hasTopLevel = true;
        items.push({ id: 0, text: parsed.text, details: "", checked: parsed.checked, depth: nested ? 1 : 0, parentId: null, sortOrder: items.length + 1 });
      } else if (INDENTED.test(line) && items.length) {
        const last = items[items.length - 1];
        last.details = last.details ? `${last.details}\n${line.trim()}` : line.trim();
      } else {
        hasTopLevel = true;
        items.push({ id: 0, text: line.trim(), details: "", checked: false, depth: 0, parentId: null, sortOrder: items.length + 1 });
      }
    }
    return items;
  }

  function itemsToMarkdown(items) {
    const lines = [];
    items.forEach((item) => {
      const text = (item.text || "").trim();
      const details = item.details || "";
      if (!text && !details.trim()) return;
      const indent = "  ".repeat(item.depth > 0 ? 1 : 0);
      lines.push(`${indent}- [${item.checked ? "x" : " "}] ${text}`);
      details.split("\n").forEach((line) => {
        if (line.trim()) lines.push(`${indent}  ${line.trim()}`);
      });
    });
    return lines.join("\n");
  }

  function hasListContent(items) {
    return (items || []).some((item) => (item.text || "").trim() || (item.details || "").trim());
  }

  function markdownFileName(title, fallback) {
    let name = (title || "").trim() || fallback;
    if (/\.md$/i.test(name)) name = name.slice(0, -3);
    name = name.replace(/[/\\:*?"<>|\r\n\t]/g, "_").trim().slice(0, 80);
    return `${name || "note"}.md`;
  }

  function markdownTitleFromFileName(fileName) {
    const base = fileName.split(/[\\/]/).pop().trim().replace(/\.(markdown|md|txt)$/i, "");
    return base.replace(/[\r\n]/g, " ").trim() || null;
  }

  function downloadMarkdown(title, kind, markdown) {
    const url = URL.createObjectURL(new Blob([markdown], { type: "text/markdown;charset=utf-8" }));
    const link = node("a");
    link.href = url;
    link.download = markdownFileName(title, kind === "LIST" ? "Untitled list" : "Untitled note");
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    showToast("Markdown exported");
  }

  let markdownPicked = null;

  function pickMarkdownFile(onRead) {
    markdownPicked = onRead;
    elements.markdownFileInput.click();
  }

  // Reads a picked file the way the phone does: UTF-8, no byte-order mark, \n line ends, at most 512 KB, not blank.
  async function readMarkdownFile(file, onRead) {
    if (file.size > MAX_MARKDOWN_BYTES) {
      showToast(`File is too large (max ${MAX_MARKDOWN_BYTES / 1024} KB)`);
      return;
    }
    let text;
    try {
      text = await file.text();
    } catch (err) {
      showToast("Could not import Markdown file");
      return;
    }
    text = text.replace(/^﻿/, "").replace(/\r\n?/g, "\n");
    if (!text.trim()) {
      showToast("Selected Markdown file is empty");
      return;
    }
    if (text.length > MAX_NOTE_BODY_CHARS) {
      showToast(`File is too large (max ${MAX_NOTE_BODY_CHARS.toLocaleString()} characters)`);
      return;
    }
    onRead(text, markdownTitleFromFileName(file.name).slice(0, MAX_TITLE_CHARS));
  }

  // Fills a ⋮ menu with its entries; says whether there are any.
  function fillNoteMenu(menu, entries, close) {
    menu.replaceChildren(
      ...entries.map(({ icon, label, run }) => {
        const item = node("button");
        item.type = "button";
        item.setAttribute("role", "menuitem");
        item.append(makeSym(icon), node("span", "", label));
        item.addEventListener("click", () => {
          close();
          run();
        });
        return item;
      }),
    );
    return entries.length > 0;
  }

  function noteHasContent(note) {
    return note.kind === "LIST" ? hasListContent(note.items) : Boolean((note.body || "").trim());
  }

  // The viewer's menu. A note that can't be changed (archived, trashed) can still be exported.
  function viewerMenuEntries(note) {
    const entries = [];
    if (noteHasContent(note)) {
      const items = (note.items || []).slice().sort((a, b) => a.sortOrder - b.sortOrder);
      entries.push({
        icon: "download",
        label: "Export MD",
        run: () => downloadMarkdown(note.title, note.kind, note.kind === "LIST" ? itemsToMarkdown(items) : note.body),
      });
    }
    if (!isReadOnly(note)) {
      if (note.kind === "LIST") entries.push({ icon: "description", label: "Convert to note", run: () => convertViewedNote(note) });
      else if (canConvertToChecklist(note.body || "")) entries.push({ icon: "checklist", label: "Convert to checklist", run: () => convertViewedNote(note) });
      if (isDue(note)) entries.push({ icon: "snooze", label: "Snooze", run: () => chooseSnooze(note, elements.viewerMenuBtn) });
    }
    return entries;
  }

  // Converting is a save with the other kind; the phone turns the body into items (or the items into `- [ ]` lines).
  async function convertViewedNote(note) {
    const toList = note.kind !== "LIST";
    const payload = Object.assign(payloadFromNote(note), { kind: toList ? "LIST" : "NOTE" });
    const saved = await guarded(() => apiFetch(`/api/notes/${note.id}`, { method: "PUT", body: JSON.stringify(payload) }));
    if (saved) {
      appState.notes = appState.notes.map((candidate) => (candidate.id === saved.id ? saved : candidate));
      if (appState.viewingNoteId === saved.id) renderViewer(saved);
      showToast(toList ? "Converted to a checklist" : "Converted to a note");
    }
    loadNotes();
  }

  // The editor's menu. Import is for a new, empty note, as on the phone.
  function editorMenuEntries() {
    const isList = appState.editorKind === "LIST";
    const body = elements.editorBody.value;
    const empty = isList ? !hasListContent(appState.editorItems) : !body.trim();
    const entries = [];
    if (!appState.editingNote && empty) entries.push({ icon: "upload_file", label: "Import MD", run: importIntoEditor });
    if (!empty) {
      entries.push({
        icon: "download",
        label: "Export MD",
        run: () => downloadMarkdown(elements.editorTitle.value, appState.editorKind, isList ? itemsToMarkdown(appState.editorItems) : body),
      });
    }
    if (isList) entries.push({ icon: "description", label: "Convert to note", run: convertEditorKind });
    else if (canConvertToChecklist(body)) entries.push({ icon: "checklist", label: "Convert to checklist", run: convertEditorKind });
    return entries;
  }

  function fillEditorMenu() {
    if (!fillNoteMenu(elements.editorMenu, editorMenuEntries(), closeEditorMenu)) {
      elements.editorMenu.replaceChildren(node("div", "menu-empty", "Nothing to export or convert yet"));
    }
  }

  function importIntoEditor() {
    pickMarkdownFile((markdown, title) => {
      if (appState.editorKind === "LIST") {
        const items = markdownToItems(markdown);
        if (!items.length) {
          showToast("Selected Markdown file is empty");
          return;
        }
        appState.editorItems = items;
        renderEditorChecklist();
      } else {
        elements.editorBody.value = markdown;
        liveEditor.setText(markdown);
      }
      if (title) elements.editorTitle.value = title;
      showToast("Markdown imported");
    });
  }

  // Note ⇄ checklist in the editor shows the converted content at once; Save sends it.
  function convertEditorKind() {
    if (appState.editorKind === "NOTE") {
      const items = markdownToItems(elements.editorBody.value);
      appState.editorItems = items.length ? items : [blankItem()];
      elements.editorBody.value = "";
      liveEditor.setText("");
      appState.editorKind = "LIST";
      reorderEditorItems();
      syncEditorKindUi();
      renderEditorChecklist();
    } else {
      const markdown = itemsToMarkdown(appState.editorItems);
      appState.editorItems = [blankItem()];
      elements.editorBody.value = markdown;
      liveEditor.setText(markdown);
      appState.editorKind = "NOTE";
      syncEditorKindUi();
    }
  }

  // A `- [ ]` ticked in the rendered viewer edits the Markdown line itself, like on the phone.
  async function toggleBodyTask(note, lineIndex) {
    if (isReadOnly(note)) return;
    const payload = Object.assign(payloadFromNote(note), { body: MD.toggleTaskLine(note.body, lineIndex) });
    const saved = await guarded(() => apiFetch(`/api/notes/${note.id}`, { method: "PUT", body: JSON.stringify(payload) }));
    if (saved) {
      appState.notes = appState.notes.map((candidate) => (candidate.id === saved.id ? saved : candidate));
      if (appState.viewingNoteId === saved.id) renderViewer(saved);
    }
    loadNotes();
  }

  // ---------------------------------------------------------------------------------------------
  // Editor
  // ---------------------------------------------------------------------------------------------

  function blankItem() {
    return { id: 0, text: "", details: "", checked: false, depth: 0, parentId: null, sortOrder: 1 };
  }

  function parseEditorTagsList() {
    return elements.editorTags.value
      .split(",")
      .map((tag) => tag.trim())
      .filter(Boolean);
  }

  function renderEditorTagSuggestions() {
    elements.editorTagSuggestions.innerHTML = "";
    const selected = new Set(parseEditorTagsList().map((tag) => tag.toLowerCase()));
    const allTags = Array.from(new Set([...(appState.tags || []), ...parseEditorTagsList()]));
    allTags.forEach((tag) => {
      const chip = node("button", `tag-chip${selected.has(tag.toLowerCase()) ? " active" : ""}`);
      chip.type = "button";
      chip.append(makeTagDot(tag), node("span", "", tag));
      chip.addEventListener("click", () => {
        const current = parseEditorTagsList();
        const existsIndex = current.findIndex((item) => item.toLowerCase() === tag.toLowerCase());
        if (existsIndex >= 0) {
          current.splice(existsIndex, 1);
        } else {
          current.push(tag);
        }
        elements.editorTags.value = current.join(", ");
        renderEditorTagSuggestions();
      });
      elements.editorTagSuggestions.appendChild(chip);
    });
  }

  // What would be sent on Save. Also the baseline for the "unsaved changes" check.
  function collectEditorPayload() {
    let draftKeyCounter = -1;
    let lastTopLevelKey = null;
    const items = appState.editorItems
      .filter((item) => (item.text || "").trim().length > 0)
      .map((item, idx) => {
        const key = item.id && item.id > 0 ? item.id : draftKeyCounter--;
        const isNested = item.depth > 0 && lastTopLevelKey !== null;
        if (!isNested) lastTopLevelKey = key;
        return {
          id: key,
          text: item.text.trim(),
          details: item.details || "",
          checked: Boolean(item.checked),
          sortOrder: idx + 1,
          parentId: isNested ? lastTopLevelKey : null,
          depth: isNested ? 1 : 0,
        };
      });

    // Always send the reminders back: untouched rows (and the repeat rules this editor can't
    // express) round-trip exactly as the phone has them.
    const reminders = appState.editorReminders
      .filter((reminder) => Number.isFinite(reminder.reminderAt))
      .slice(0, MAX_REMINDERS)
      .map((reminder) => ({
        reminderAt: reminder.reminderAt,
        recurrence: reminder.recurrence || undefined,
        originalReminderAt: reminder.originalReminderAt || undefined,
      }));

    // Sent only when it was changed here; left out, the phone keeps the note's action exactly as it is.
    const actions = editorNotifActionsToSend();

    return {
      kind: appState.editorKind,
      title: elements.editorTitle.value.trim(),
      body: elements.editorBody.value,
      colorIndex: appState.editingNote ? appState.editingNote.colorIndex || 0 : 0,
      tags: parseEditorTagsList(),
      importance: elements.editorImportance.value,
      visibility: elements.editorVisibility.value,
      reminders,
      ...(actions ? { actions } : {}),
      // Sent only when picked here; left out, the phone keeps the note's icon.
      ...(appState.editorIconKey !== undefined ? { icon: appState.editorIconKey } : {}),
      items,
    };
  }

  function serializeEditorState() {
    return JSON.stringify({ payload: collectEditorPayload(), pinned: appState.editorPinned, starred: appState.editorStarred });
  }

  function isEditorDirty() {
    return serializeEditorState() !== appState.editorBaseline || hasPendingMedia();
  }

  function openEditor(note, defaultKind = "NOTE") {
    // The one gate for every way in (Edit button, the E key, ...): archived / trashed notes are viewed, not edited.
    if (isReadOnly(note)) return;
    const fromViewer = !elements.viewerBackdrop.classList.contains("hidden");
    resetEditorOverlays();
    appState.editingNote = note;
    appState.editorKind = note ? note.kind : defaultKind;
    appState.editorPinned = note ? Boolean(note.pinned) : false;
    appState.editorStarred = note ? Boolean(note.starred) : false;
    appState.editorItems = note && note.items && note.items.length ? note.items.map((item) => Object.assign({}, item)) : [blankItem()];
    reorderEditorItems(); // ticked items sit below the to-do ones, as on the phone
    appState.editorReminders = note ? remindersOf(note).map((reminder) => Object.assign({}, reminder)) : [];
    const firstAction = note && note.actions && note.actions[0];
    appState.editorNotifActionBefore = firstAction
      ? { type: firstAction.type, title: firstAction.title || "", details: firstAction.details || "", extra: firstAction.extra || "", iconUrl: firstAction.iconUrl || "" }
      : null;
    appState.editorNotifAction = appState.editorNotifActionBefore ? Object.assign({}, appState.editorNotifActionBefore) : null;

    if (note) {
      elements.editorModal.dataset.noteId = note.id;
    } else {
      delete elements.editorModal.dataset.noteId;
    }
    elements.editorTitle.value = note ? note.title || "" : "";
    appState.editorIconKey = undefined; // drawn by syncEditorKindUi below
    elements.editorBody.value = note ? note.body || "" : "";
    liveEditor.setText(elements.editorBody.value);
    elements.editorTags.value = note && note.tags ? note.tags.join(", ") : "";
    elements.editorImportance.value = note ? note.importance || "DEFAULT" : "DEFAULT";
    elements.editorVisibility.value = note ? note.visibility || "DEFAULT" : "DEFAULT";
    syncVisibilityHint();

    syncEditorKindUi();
    syncEditorHeaderButtons();
    renderEditorChecklist();
    renderEditorReminders();
    renderEditorNotifAction();
    renderEditorTagSuggestions();
    resetEditorMedia();
    renderEditorMedia();
    setMarkdownTab("live"); // editing opens on the live preview

    // Notify, Done, Archive and Trash need a saved note to act on (a note being edited is never archived or trashed: those are only viewed).
    const isExisting = Boolean(note);
    [elements.editorDoneBtn, elements.editorArchiveBtn, elements.editorTrashBtn].forEach((button) =>
      button.classList.toggle("hidden", !isExisting),
    );
    elements.editorNotifyBtn.classList.toggle("hidden", !isExisting || !canUseManualNotify());
    setBarItem(elements.editorNotifyBtn, "notifications", "Notify", false, false);
    const completed = Boolean(note && note.completedAt);
    setBarItem(elements.editorDoneBtn, "check_circle", completed ? "Reopen" : "Done", completed, completed);
    renderEditorOptions();

    elements.editorBackdrop.classList.toggle("no-animate", fromViewer);
    elements.editorBackdrop.classList.remove("hidden");
    if (fromViewer) closeViewer();
    elements.editorTitle.focus();
    appState.editorBaseline = serializeEditorState();
  }

  function closeEditor() {
    resetEditorOverlays();
    elements.editorBackdrop.classList.add("hidden");
    appState.editingNote = null;
    resetEditorMedia();
  }

  // Esc / backdrop / X / Cancel: don't throw away typing without asking.
  function requestCloseEditor() {
    if (appState.saving) return; // the files are still going to the phone
    if (isEditorDirty() && !confirm("Discard your unsaved changes?")) return;
    closeEditor();
  }

  // ---------------------------------------------------------------------------------------------
  // Cover picture and attachments in the editor
  //
  // Picking (or removing) one only queues it, so Cancel still means cancel; Save sends the queue (uploadEditorMedia)
  // once the note exists, which is also how a brand-new note gets its files. The phone does the real work: it decides
  // whether a file is a picture it can read, applies its "compress images" setting, and stores it like its own.
  // ---------------------------------------------------------------------------------------------

  function newEditorMedia() {
    return { hero: null, heroPreviewUrl: "", removeHero: false, files: [], removeIds: new Set() };
  }

  function resetEditorMedia() {
    if (appState.editorMedia.heroPreviewUrl) URL.revokeObjectURL(appState.editorMedia.heroPreviewUrl);
    appState.editorMedia = newEditorMedia();
  }

  function hasPendingMedia() {
    const media = appState.editorMedia;
    return Boolean(media.hero || media.removeHero || media.files.length || media.removeIds.size);
  }

  // What is wrong with a file the phone would turn away, in words ("" when it is fine). The phone checks again.
  function uploadProblem(file, picturesOnly) {
    if (picturesOnly && !file.type.startsWith("image/")) return `${file.name} isn't a picture`;
    if (file.size === 0) return `${file.name} is empty`;
    if (file.size > appState.maxUploadBytes) return `${file.name} is larger than ${Math.round(appState.maxUploadBytes / 1048576)} MB`;
    return "";
  }

  function setHeroFile(file) {
    const problem = uploadProblem(file, true);
    if (problem) {
      showToast(problem);
      return;
    }
    const media = appState.editorMedia;
    if (media.heroPreviewUrl) URL.revokeObjectURL(media.heroPreviewUrl);
    media.hero = file;
    media.heroPreviewUrl = URL.createObjectURL(file);
    media.removeHero = false;
    renderEditorMedia();
  }

  // "Remove" always ends with no cover picture: it drops a picked one, and takes the note's current one off as well.
  function removeHeroFile() {
    const media = appState.editorMedia;
    if (media.heroPreviewUrl) URL.revokeObjectURL(media.heroPreviewUrl);
    media.hero = null;
    media.heroPreviewUrl = "";
    media.removeHero = Boolean(appState.editingNote && appState.editingNote.hasPicture);
    renderEditorMedia();
  }

  function addAttachmentFiles(files) {
    const problems = [];
    files.forEach((file) => {
      const problem = uploadProblem(file, false);
      if (problem) problems.push(problem);
      else appState.editorMedia.files.push(file);
    });
    if (problems.length) showToast(problems.join(" · "));
    renderEditorMedia();
  }

  // Opens the picture chooser; the picked file goes to `onPicked`. One chooser serves the add button, the editor's
  // Replace (which queues the file for Save) and the viewer's Replace (which sends it at once).
  let heroPicked = null;
  function pickHeroFile(onPicked) {
    heroPicked = onPicked;
    elements.heroFileInput.click();
  }

  // The viewer has no Save to wait for, so there Replace and Delete take effect immediately.
  async function replaceViewerHero(noteId, file) {
    const problem = uploadProblem(file, true);
    if (problem) {
      showToast(problem);
      return;
    }
    showToast("Uploading the picture…");
    if (await guarded(() => sendFile("PUT", `/api/notes/${noteId}/hero`, file))) {
      showToast("Cover picture replaced");
      loadNotes(); // redraws the open viewer too
    }
  }

  async function deleteViewerHero(noteId) {
    if (!confirm("Delete the cover picture?")) return;
    if (await guarded(() => apiFetch(`/api/notes/${noteId}/hero`, { method: "DELETE" }))) {
      showToast("Cover picture deleted");
      loadNotes();
    }
  }

  function makeChipRemove(name, onClick) {
    const button = node("button", "chip-x", "✕");
    button.type = "button";
    button.title = "Remove";
    button.setAttribute("aria-label", `Remove ${name}`);
    button.addEventListener("click", onClick);
    return button;
  }

  // The cover picture and attachments as they will be once saved: the note's own, minus what was removed, plus what was picked.
  function renderEditorMedia() {
    const media = appState.editorMedia;
    const note = appState.editingNote;

    // The cover picture looks just as it does in the viewer; a click opens it full size, where Replace and Delete are.
    const keepsHero = Boolean(note && note.hasPicture && !media.removeHero);
    const heroSrc = media.hero ? media.heroPreviewUrl : keepsHero ? note.heroUrl : "";
    elements.editorHeroBtn.classList.toggle("hidden", !heroSrc);
    // The note's own cover keeps the framing set on the phone; a picked one has none (the phone drops it on replacing too).
    if (heroSrc) showHero(elements.editorHero, heroSrc, media.hero ? null : note.heroFraming);
    else clearHero(elements.editorHero);

    const list = elements.editorAttachments;
    list.innerHTML = "";
    ((note && note.attachments) || [])
      .filter((attachment) => !media.removeIds.has(attachment.id))
      .forEach((attachment) => {
        const chip = node("span", "attachment-chip");
        const link = node("a", "attachment-link", `📎 ${attachment.displayName}`);
        link.href = attachment.url;
        link.target = "_blank";
        link.rel = "noopener";
        chip.appendChild(link);
        chip.appendChild(
          makeChipRemove(attachment.displayName, () => {
            media.removeIds.add(attachment.id);
            renderEditorMedia();
          }),
        );
        list.appendChild(chip);
      });
    media.files.forEach((file) => {
      const chip = node("span", "attachment-chip pending");
      chip.title = "Not on the phone yet: it is sent when you save";
      chip.appendChild(node("span", "attachment-link", `📎 ${file.name}`));
      chip.appendChild(
        makeChipRemove(file.name, () => {
          media.files.splice(media.files.indexOf(file), 1);
          renderEditorMedia();
        }),
      );
      list.appendChild(chip);
    });
    renderEditorOptions();
  }

  // A picture or file goes as the request body itself (no JSON, no form). Its name rides in a header, as a body has no room for one.
  function sendFile(method, path, file, headers = {}) {
    return apiFetch(path, {
      method,
      body: file,
      headers: Object.assign({ "Content-Type": file.type || "application/octet-stream" }, headers),
    });
  }

  // Sends the queue to the phone, one at a time, now that the note exists. The note itself is already saved, so a
  // failure here doesn't undo it: what went wrong comes back as words for the user, and the rest still goes.
  async function uploadEditorMedia(noteId) {
    const media = appState.editorMedia;
    const steps = [];
    if (media.removeHero && !media.hero) {
      steps.push({ label: "the cover picture", run: () => apiFetch(`/api/notes/${noteId}/hero`, { method: "DELETE" }) });
    }
    media.removeIds.forEach((id) => {
      steps.push({ label: "an attachment", run: () => apiFetch(`/api/notes/${noteId}/attachments/${id}`, { method: "DELETE" }) });
    });
    if (media.hero) {
      steps.push({ label: media.hero.name, run: () => sendFile("PUT", `/api/notes/${noteId}/hero`, media.hero) });
    }
    media.files.forEach((file) => {
      steps.push({
        label: file.name,
        run: () => sendFile("POST", `/api/notes/${noteId}/attachments`, file, { "X-File-Name": encodeURIComponent(file.name) }),
      });
    });

    const failed = [];
    for (let index = 0; index < steps.length; index++) {
      elements.editorSaveStatus.textContent = steps.length > 1 ? `Uploading ${index + 1}/${steps.length}…` : "Uploading…";
      try {
        await steps[index].run();
      } catch (err) {
        if (err.message === "Unauthorized") throw err;
        // A dropped connection reaches fetch as a bare TypeError ("Failed to fetch").
        failed.push(`${steps[index].label} (${err instanceof TypeError ? "the connection to the phone dropped" : err.message})`);
      }
    }
    return failed;
  }

  // A Secret note vanishes from this page unless the phone's "Include locked & secret notes" is on, so
  // say so before the user saves it away.
  function syncVisibilityHint() {
    elements.editorVisibilityHint.classList.toggle("hidden", elements.editorVisibility.value !== "SECRET");
  }

  function syncEditorKindUi() {
    const isList = appState.editorKind === "LIST";
    elements.noteBodyWrap.classList.toggle("hidden", isList);
    elements.listItemsWrap.classList.toggle("hidden", !isList);
    elements.editorContent.classList.toggle("is-list", isList);
    renderEditorIcon(); // a default icon follows the kind
  }

  // A bottom-bar button: its icon is filled while the thing it toggles is on, outlined while off (the phone's rule).
  function setBarItem(button, icon, label, active, filled) {
    const symbol = button.querySelector(".sym");
    symbol.textContent = icon;
    symbol.classList.toggle("outlined", !filled);
    button.querySelector(".bar-label").textContent = label;
    button.title = label;
    button.classList.toggle("active", active);
  }

  function syncEditorHeaderButtons() {
    const { editorPinned: pinned, editorStarred: starred } = appState;
    setBarItem(elements.editorPinBtn, "push_pin", pinned ? "Unpin" : "Pin", pinned, pinned);
    setBarItem(elements.editorStarBtn, "star", "Star", starred, starred);
    elements.editorOptions.classList.toggle("starred", starred); // the panel's amber wash, as on the phone
  }

  // ---------------------------------------------------------------------------------------------
  // Options card and bottom sheets (the phone's editor layout)
  //
  // The card shows one summary per option; a row opens its sheet inside the editor. The sheets edit the same state the
  // editor always had (appState.editor*, the hidden inputs), so Save and the unsaved-changes check are unchanged. A
  // sheet remembers what it opened with: Cancel (or Esc, or a click outside it) puts that back.
  // ---------------------------------------------------------------------------------------------

  // Same names and descriptions as the phone's Behavior sheet.
  const IMPORTANCE_CHOICES = [
    ["LOW", "Low", "Silent. No status bar icon or vibration."],
    ["DEFAULT", "Normal", "Standard sound and vibration."],
    ["HIGH", "High", "Pops up as a heads-up banner and fires with alarm-level timing priority."],
    ["CRITICAL", "Critical", "Rings like an alarm, even on silent, then again every 15 minutes until marked done."],
  ];
  const VISIBILITY_CHOICES = [
    ["DEFAULT", "Normal", "Show title and content."],
    ["PRIVATE", "Private", "Show title, redact content."],
    ["SECRET", "Secret", "Redact all info. Don't show in widgets."],
  ];

  // An icon from the phone's symbol font: the ligature name is the text.
  function makeSym(name, extraClass = "") {
    const icon = node("span", `sym${extraClass ? ` ${extraClass}` : ""}`, name);
    icon.setAttribute("aria-hidden", "true");
    return icon;
  }

  function choiceLabel(choices, value) {
    const found = choices.find(([key]) => key === value);
    return found ? found[1] : value;
  }

  function editorHasPicture() {
    const media = appState.editorMedia;
    const note = appState.editingNote;
    return Boolean(media.hero || (note && note.hasPicture && !media.removeHero));
  }

  function editorAttachmentCount() {
    const media = appState.editorMedia;
    const note = appState.editingNote;
    const kept = ((note && note.attachments) || []).filter((attachment) => !media.removeIds.has(attachment.id)).length;
    return kept + media.files.length;
  }

  // A link as the phone's summary shows it: no scheme, no "www.", no trailing slash.
  function cleanLinkForSummary(url) {
    return url
      .trim()
      .replace(/^[a-z][a-z0-9+.-]*:\/\//i, "")
      .replace(/^www\./i, "")
      .replace(/\/+$/, "");
  }

  // Writes the Created / Updated line under an options card (hidden for a note that isn't saved yet).
  function paintTimestamps(element, note) {
    const stamp = (epochMs) => new Date(epochMs).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
    const shown = Boolean(note && note.createdAt);
    element.classList.toggle("hidden", !shown);
    if (shown) element.textContent = `Created: ${stamp(note.createdAt)}` + (note.updatedAt ? ` · Updated: ${stamp(note.updatedAt)}` : "");
  }

  // The action's cell icon: the picture the phone draws (a contact's avatar, an app's or a shortcut's icon) when it has
  // one, else the type's symbol. If the picture can't be loaded, the symbol comes back.
  function paintActionPicture(symbolEl, symbol, url) {
    symbolEl.textContent = symbol;
    if (symbolEl.previousElementSibling && symbolEl.previousElementSibling.classList.contains("option-img")) symbolEl.previousElementSibling.remove();
    symbolEl.classList.remove("hidden");
    if (!url) return;
    const img = node("img", "option-img");
    img.alt = "";
    img.decoding = "async";
    img.addEventListener("error", () => {
      img.remove();
      symbolEl.classList.remove("hidden");
    });
    img.src = url;
    symbolEl.before(img);
    symbolEl.classList.add("hidden");
  }

  // Writes one summary per option into an options card. The card is the same in the editor and the viewer, so both
  // describe their note with the same fields and come here.
  function paintOptionSummaries(els, { tags, reminders, action, importance, visibility, hasPicture, attachmentCount }) {
    els.tags.replaceChildren();
    if (tags.length) tags.forEach((tag) => els.tags.appendChild(makeTagBadge(tag)));
    else els.tags.textContent = "None";

    const dated = reminders.filter((reminder) => Number.isFinite(reminder.reminderAt));
    if (dated.length) {
      const soonest = dated.reduce((first, other) => (other.reminderAt < first.reminderAt ? other : first));
      const parts = [formatDateTime(anchorOf(soonest))];
      if (soonest.recurrence) parts.push(describeRecurrence(soonest.recurrence, anchorOf(soonest)));
      els.reminders.textContent = parts.join(" · ");
    } else {
      els.reminders.textContent = "None";
    }
    els.remindersMore.textContent = `+${dated.length - 1} more`;
    els.remindersMore.classList.toggle("hidden", dated.length < 2);
    els.snoozed.classList.toggle("hidden", !dated.some((reminder) => reminder.originalReminderAt));

    const info = action ? NOTIF_ACTION_TYPES[action.type] : null;
    paintActionPicture(els.actionIcon, (info && info.icon) || "bolt", action && action.type !== "SEND_EMAIL" ? action.iconUrl : "");
    if (!action) els.action.textContent = "None";
    else if (action.type === "OPEN_LINK") els.action.textContent = cleanLinkForSummary(action.details) || action.title.trim() || "1 action";
    else els.action.textContent = action.title.trim() || "1 action";

    els.behavior.textContent = `Visibility: ${choiceLabel(VISIBILITY_CHOICES, visibility)} · Importance: ${choiceLabel(IMPORTANCE_CHOICES, importance)}`;
    els.picture.textContent = hasPicture ? "Attached" : "None";
    els.attachments.textContent = attachmentCount === 0 ? "None" : attachmentCount === 1 ? "1 file" : `${attachmentCount} files`;
  }

  // Redraws every summary in the editor's options card from the editor's current state.
  function renderEditorOptions() {
    paintOptionSummaries(editorOptionEls, {
      tags: parseEditorTagsList(),
      reminders: appState.editorReminders,
      action: appState.editorNotifAction,
      importance: elements.editorImportance.value,
      visibility: elements.editorVisibility.value,
      hasPicture: editorHasPicture(),
      attachmentCount: editorAttachmentCount(),
    });
    paintTimestamps(elements.editorTimestamps, appState.editingNote);
  }

  // The same card in the viewer, from the note as the phone has it.
  function renderViewerOptions(note) {
    const first = (note.actions || [])[0];
    paintOptionSummaries(viewerOptionEls, {
      tags: note.tags || [],
      reminders: remindersOf(note),
      action: first ? { type: first.type, title: first.title || "", details: first.details || "", iconUrl: first.iconUrl || "" } : null,
      importance: note.importance || "DEFAULT",
      visibility: note.visibility || "DEFAULT",
      hasPicture: Boolean(note.hasPicture),
      attachmentCount: (note.attachments || []).length,
    });
    paintTimestamps(elements.viewerTimestamps, note);
    elements.viewerOptions.classList.toggle("starred", Boolean(note.starred));
  }

  // The Behavior sheet's two radio groups. They write to the hidden inputs the payload reads.
  function renderBehaviorChoices() {
    const fill = (container, choices, input) => {
      container.replaceChildren();
      choices.forEach(([value, label, description], index) => {
        const row = node("button", "radio-row");
        row.type = "button";
        row.setAttribute("role", "radio");
        row.setAttribute("aria-checked", String(input.value === value));
        const text = node("span", "radio-text");
        text.append(node("span", "radio-label", label), node("span", "radio-desc", description));
        row.append(node("span", "radio-dot"), text);
        row.addEventListener("click", () => {
          input.value = value;
          renderBehaviorChoices();
          syncVisibilityHint();
          container.children[index].focus(); // the rows were rebuilt; keep the keyboard on the one just chosen
        });
        container.appendChild(row);
      });
    };
    fill(elements.behaviorVisibility, VISIBILITY_CHOICES, elements.editorVisibility);
    fill(elements.behaviorImportance, IMPORTANCE_CHOICES, elements.editorImportance);
  }

  // ---------------------------------------------------------------------------------------------
  // The note's icon (the phone's icon picker)
  //
  // The catalog and its search are the phone's (GET /api/icons), so the grid, its groups and the ranking of a search are the
  // phone's own. As on the phone a tap picks at once; Save then sends the choice with the note (collectEditorPayload).
  // ---------------------------------------------------------------------------------------------

  // The phone's defaults for a note and a list (DEFAULT_NOTE_HEADER_SYMBOL, DEFAULT_LIST_HEADER_SYMBOL).
  const DEFAULT_ICON_SYMBOL = { NOTE: "feed", LIST: "checklist" };
  // What counts as an emoji: a pictograph, a flag (two regional indicators) or a keycap.
  const EMOJI_PATTERN = /\p{Extended_Pictographic}|\p{Regional_Indicator}|\u20E3/u;
  const iconPicker = { style: "filled", tab: "icons", listing: null, requests: 0, searchTimer: 0, observer: null };

  function placeholderIcon(kind) {
    return { type: "symbol", value: DEFAULT_ICON_SYMBOL[kind] || DEFAULT_ICON_SYMBOL.NOTE, filled: true, placeholder: true };
  }

  // The icon a key as the phone stores it stands for (`emoji:🙂`, `symbol_outlined:note`, `drawable:ic_brand_netflix`); "" is the default.
  function iconViewOf(key, kind) {
    const colon = key.indexOf(":");
    const prefix = colon < 0 ? "" : key.slice(0, colon);
    const value = key.slice(colon + 1);
    if (prefix === "emoji") return { type: "emoji", value };
    if (prefix === "drawable") return { type: "image", value };
    if (prefix === "symbol" || prefix === "symbol_filled" || prefix === "symbol_outlined") return { type: "symbol", value, filled: prefix !== "symbol_outlined" };
    return placeholderIcon(kind);
  }

  // What the editor shows and the picker marks as chosen: the icon picked here, else the note's own (a default follows the kind).
  function currentEditorIcon() {
    const key = appState.editorIconKey;
    if (key !== undefined) return iconViewOf(key, appState.editorKind);
    const own = appState.editingNote && appState.editingNote.icon;
    return own && !own.placeholder ? own : placeholderIcon(appState.editorKind);
  }

  function renderEditorIcon() {
    elements.editorTitleIcon.replaceChildren(makeNoteIcon(currentEditorIcon()));
  }

  function chooseIcon(key) {
    appState.editorIconKey = key;
    renderEditorIcon();
    closeEditorSheet(true);
  }

  function loadIconCatalog() {
    if (!appState.iconCatalog) {
      appState.iconCatalog = apiFetch("/api/icons").catch((error) => {
        appState.iconCatalog = null; // ask again next time
        throw error;
      });
    }
    return appState.iconCatalog;
  }

  // A hundred and eighty brand images would all be asked for at once; only the ones scrolled near are.
  function brandObserver() {
    if (!iconPicker.observer) {
      iconPicker.observer = new IntersectionObserver(
        (entries) => {
          entries.forEach((entry) => {
            if (!entry.isIntersecting) return;
            entry.target.style.setProperty("--glyph", brandGlyph(entry.target.dataset.brand));
            iconPicker.observer.unobserve(entry.target);
          });
        },
        { root: elements.iconGrid, rootMargin: "240px" },
      );
    }
    return iconPicker.observer;
  }

  function makeIconTile(choice, current, defaultSymbol) {
    const filled = iconPicker.style === "filled";
    let selected;
    if (choice.brand) selected = current.type === "image" && current.value === choice.brand;
    else if (current.placeholder) selected = choice.symbol === defaultSymbol;
    else selected = current.type === "symbol" && current.value === choice.symbol && (current.filled !== false) === filled;

    const tile = node("button", `icon-tile${selected ? " selected" : ""}`);
    tile.type = "button";
    tile.title = choice.label;
    tile.setAttribute("aria-label", choice.label);
    tile.setAttribute("aria-pressed", String(selected));
    if (choice.brand) {
      const glyph = node("span", "note-icon image");
      glyph.dataset.brand = choice.brand;
      glyph.setAttribute("aria-hidden", "true");
      brandObserver().observe(glyph);
      tile.appendChild(glyph);
    } else {
      tile.appendChild(makeNoteIcon({ type: "symbol", value: choice.symbol, filled }));
    }
    tile.addEventListener("click", () => {
      if (choice.brand) chooseIcon(`drawable:${choice.brand}`);
      else if (choice.symbol === defaultSymbol) chooseIcon(""); // the default's own tile means "no icon of its own", as on the phone
      else chooseIcon(`${filled ? "symbol_filled" : "symbol_outlined"}:${choice.symbol}`);
    });
    return tile;
  }

  function paintIconGrid(keepScroll) {
    const grid = elements.iconGrid;
    const scrolled = grid.scrollTop;
    if (iconPicker.observer) iconPicker.observer.disconnect();
    grid.replaceChildren();
    const listing = iconPicker.listing;
    if (!listing) return;
    if (!listing.categories.length) {
      grid.appendChild(node("p", "sheet-hint", "No icons match that search."));
      return;
    }
    const current = currentEditorIcon();
    const defaultSymbol = DEFAULT_ICON_SYMBOL[appState.editorKind] || DEFAULT_ICON_SYMBOL.NOTE;
    listing.categories.forEach((category) => {
      const tiles = node("div", "icon-tiles");
      category.icons.forEach((choice) => tiles.appendChild(makeIconTile(choice, current, defaultSymbol)));
      grid.append(node("h3", "icon-category", category.name), tiles);
    });
    grid.scrollTop = keepScroll ? scrolled : 0;
  }

  // The whole grid, or what the phone finds for the search box.
  async function showIcons() {
    const ticket = (iconPicker.requests += 1);
    const query = elements.iconSearch.value.trim();
    let listing;
    try {
      listing = query ? await apiFetch(`/api/icons?q=${encodeURIComponent(query)}`) : await loadIconCatalog();
    } catch (_) {
      if (ticket !== iconPicker.requests) return;
      iconPicker.listing = null;
      elements.iconGrid.replaceChildren(node("p", "sheet-hint", "The phone didn't answer. Close this and try again."));
      return;
    }
    if (ticket !== iconPicker.requests) return; // a newer search has taken over
    iconPicker.listing = listing;
    paintIconGrid(false);
  }

  function syncIconStyleButton() {
    const filled = iconPicker.style === "filled";
    elements.iconStyleBtn.textContent = filled ? "Filled icons" : "Outlined icons";
    elements.iconStyleBtn.title = filled ? "Show outlined icons" : "Show filled icons";
  }

  function setIconTab(tab, focus) {
    iconPicker.tab = tab;
    const emoji = tab === "emoji";
    elements.iconPaneIcons.classList.toggle("hidden", emoji);
    elements.iconPaneEmoji.classList.toggle("hidden", !emoji);
    [
      [elements.iconTabIcons, !emoji],
      [elements.iconTabEmoji, emoji],
    ].forEach(([button, active]) => {
      button.classList.toggle("active", active);
      button.setAttribute("aria-selected", String(active));
    });
    if (focus) (emoji ? elements.iconEmojiInput : elements.iconSearch).focus({ preventScroll: true });
  }

  // The first emoji (or character) of what was typed or pasted; an emoji can be many code points, so not just the first one.
  function firstGrapheme(text) {
    if (window.Intl && Intl.Segmenter) {
      const first = new Intl.Segmenter(undefined, { granularity: "grapheme" }).segment(text)[Symbol.iterator]().next();
      return first.done ? "" : first.value.segment;
    }
    return Array.from(text)[0] || "";
  }

  function emojiShortcutHint() {
    const platform = (navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || "";
    if (/mac/i.test(platform)) return "Type or paste one emoji. On a Mac, Control + Command + Space opens the emoji keyboard.";
    if (/win/i.test(platform)) return "Type or paste one emoji. On Windows, the Windows key + . (period) opens the emoji keyboard.";
    return "Type or paste one emoji.";
  }

  // Always one emoji: whatever is typed, pasted or composed (the system emoji keyboards insert as composition on some browsers)
  // is cut back to its first one straight away, so a second one can never sit in the box.
  function syncEmojiInput() {
    const input = elements.iconEmojiInput;
    const first = firstGrapheme(input.value.trim());
    if (input.value !== first) input.value = first;
    const valid = EMOJI_PATTERN.test(input.value);
    elements.iconEmojiUse.disabled = !valid;
    elements.iconEmojiHint.textContent = input.value && !valid ? "That doesn't look like an emoji." : emojiShortcutHint();
  }

  function wireIconPicker() {
    elements.editorTitleIcon.addEventListener("click", () => openEditorSheet("icon"));
    elements.iconTabIcons.addEventListener("click", () => setIconTab("icons", true));
    elements.iconTabEmoji.addEventListener("click", () => setIconTab("emoji", true));
    elements.iconSearch.addEventListener("input", () => {
      clearTimeout(iconPicker.searchTimer);
      iconPicker.searchTimer = setTimeout(showIcons, 200);
    });
    elements.iconStyleBtn.addEventListener("click", () => {
      iconPicker.style = iconPicker.style === "filled" ? "outlined" : "filled";
      syncIconStyleButton();
      paintIconGrid(true);
    });
    elements.iconEmojiInput.addEventListener("input", syncEmojiInput);
    elements.iconEmojiInput.addEventListener("compositionend", syncEmojiInput);
    // Typing or pasting over an emoji that is already there replaces it, instead of being cut off as a second one.
    elements.iconEmojiInput.addEventListener("beforeinput", (event) => {
      if (!event.isComposing && event.inputType.startsWith("insert") && elements.iconEmojiInput.value) elements.iconEmojiInput.select();
    });
    elements.iconEmojiInput.addEventListener("keydown", (event) => {
      if (event.key !== "Enter" || event.isComposing || elements.iconEmojiUse.disabled) return;
      event.preventDefault();
      elements.iconEmojiUse.click();
    });
    elements.iconEmojiUse.addEventListener("click", () => chooseIcon(`emoji:${firstGrapheme(elements.iconEmojiInput.value.trim())}`));
    elements.iconResetBtn.addEventListener("click", () => chooseIcon(""));
  }

  // What each sheet needs: how to remember what it opened with and put it back (capture / restore), what to draw when
  // it opens, and optionally what must be right before Save may close it (validate; showProblem says what is wrong).
  const EDITOR_SHEETS = {
    tags: {
      capture: () => elements.editorTags.value,
      restore: (value) => {
        elements.editorTags.value = value;
        renderEditorTagSuggestions();
      },
      onOpen: renderEditorTagSuggestions,
      focus: () => elements.editorTags,
    },
    reminders: {
      capture: () => appState.editorReminders.map((reminder) => Object.assign({}, reminder)),
      restore: (reminders) => {
        appState.editorReminders = reminders;
        renderEditorReminders();
      },
      onOpen: renderEditorReminders,
    },
    action: {
      capture: () => (appState.editorNotifAction ? Object.assign({}, appState.editorNotifAction) : null),
      restore: (action) => {
        appState.editorNotifAction = action;
      },
      // Opens on the type list, or on the editor when the note already has an action (as the phone does).
      onOpen: () => {
        appState.actionStep = appState.editorNotifAction ? "edit" : "choose";
        renderEditorNotifAction();
      },
      validate: () => editorNotifActionProblem(),
      showProblem: (problem) => {
        const error = elements.editorNotifAction.querySelector(".action-error");
        const input = elements.editorNotifAction.querySelector("input");
        if (error && input) {
          error.textContent = problem;
          error.classList.remove("hidden");
          input.focus();
        } else {
          showToast(`Notification action: ${problem}`);
        }
      },
    },
    behavior: {
      capture: () => ({ importance: elements.editorImportance.value, visibility: elements.editorVisibility.value }),
      restore: (chosen) => {
        elements.editorImportance.value = chosen.importance;
        elements.editorVisibility.value = chosen.visibility;
        syncVisibilityHint();
      },
      onOpen: () => {
        renderBehaviorChoices();
        syncVisibilityHint();
      },
    },
    icon: {
      capture: () => appState.editorIconKey,
      restore: (key) => {
        appState.editorIconKey = key;
        renderEditorIcon();
      },
      // Opens on the tab and style of the current icon, as the phone does.
      onOpen: () => {
        const current = currentEditorIcon();
        iconPicker.style = current.type === "symbol" && current.filled === false ? "outlined" : "filled";
        syncIconStyleButton();
        elements.iconSearch.value = "";
        elements.iconEmojiInput.value = current.type === "emoji" ? current.value : "";
        syncEmojiInput();
        setIconTab(current.type === "emoji" ? "emoji" : "icons", false);
        showIcons();
      },
      focus: () => (iconPicker.tab === "emoji" ? elements.iconEmojiInput : elements.iconSearch),
    },
    // Picking and removing only queue the change for Save already, so there is nothing to put back.
    attachments: {},
  };

  const editorSheetElements = {};
  document.querySelectorAll("#editor-modal .sheet").forEach((sheet) => {
    editorSheetElements[sheet.id.replace(/^sheet-/, "")] = sheet;
  });

  // The sheet is modal: the note behind it can't be reached by keyboard or screen reader until it closes.
  function setEditorBehindSheet(inert) {
    elements.editorModal.querySelectorAll(".editor-topbar, .editor-body, .editor-bottombar").forEach((part) => {
      part.inert = inert;
    });
  }

  function openEditorSheet(name) {
    if (appState.editorSheet) return;
    const sheet = EDITOR_SHEETS[name];
    appState.editorSheet = { name, snapshot: sheet.capture ? sheet.capture() : null, opener: document.activeElement };
    if (sheet.onOpen) sheet.onOpen();
    setEditorBehindSheet(true);
    elements.editorSheetScrim.classList.remove("hidden");
    editorSheetElements[name].classList.remove("hidden");
    ((sheet.focus && sheet.focus()) || editorSheetElements[name]).focus({ preventScroll: true });
  }

  // `commit` = Save / Done; otherwise it is Cancel (Esc, a click outside) and the sheet's choices are put back.
  // Returns false when a Save was refused because something in the sheet is wrong.
  function closeEditorSheet(commit) {
    const open = appState.editorSheet;
    if (!open) return true;
    const sheet = EDITOR_SHEETS[open.name];
    if (commit && sheet.validate) {
      const problem = sheet.validate();
      if (problem) {
        sheet.showProblem(problem);
        return false;
      }
    }
    if (!commit && sheet.restore) sheet.restore(open.snapshot);
    editorSheetElements[open.name].classList.add("hidden");
    elements.editorSheetScrim.classList.add("hidden");
    setEditorBehindSheet(false);
    appState.editorSheet = null;
    renderEditorOptions();
    if (open.opener && open.opener.isConnected) open.opener.focus({ preventScroll: true });
    return true;
  }

  function closeEditorMenu() {
    elements.editorMenu.classList.add("hidden");
    elements.editorMenuBtn.setAttribute("aria-expanded", "false");
  }

  // The editor starts (and ends) with no sheet or menu open.
  function resetEditorOverlays() {
    Object.values(editorSheetElements).forEach((sheet) => sheet.classList.add("hidden"));
    elements.editorSheetScrim.classList.add("hidden");
    setEditorBehindSheet(false);
    appState.editorSheet = null;
    closeEditorMenu();
  }

  function wireEditorOptions() {
    wireIconPicker();
    const rows = {
      tags: elements.optTags,
      reminders: elements.optReminders,
      action: elements.optAction,
      behavior: elements.optBehavior,
      attachments: elements.optAttachments,
    };
    Object.entries(rows).forEach(([name, row]) => row.addEventListener("click", () => openEditorSheet(name)));
    elements.editorSheetScrim.addEventListener("click", () => closeEditorSheet(false));
    elements.editorModal.querySelectorAll("[data-sheet-cancel]").forEach((button) => {
      button.addEventListener("click", () => closeEditorSheet(false));
    });
    elements.editorModal.querySelectorAll("[data-sheet-done]").forEach((button) => {
      button.addEventListener("click", () => closeEditorSheet(true));
    });
    elements.clearRemindersBtn.addEventListener("click", () => {
      appState.editorReminders = [];
      renderEditorReminders();
    });
    elements.actionResetBtn.addEventListener("click", () => {
      appState.editorNotifAction = null;
      renderEditorNotifAction();
    });
    // With no picture the tile offers one; with one it opens it full size, where Replace and Delete are.
    elements.optPicture.addEventListener("click", () => {
      if (editorHasPicture()) elements.editorHeroBtn.click();
      else pickHeroFile(setHeroFile);
    });

    // The ⋮ menu: the phone's Import MD / Export MD / Convert, rebuilt each time it opens.
    elements.editorMenuBtn.addEventListener("click", () => {
      const opening = elements.editorMenu.classList.contains("hidden");
      if (opening) fillEditorMenu();
      elements.editorMenu.classList.toggle("hidden", !opening);
      elements.editorMenuBtn.setAttribute("aria-expanded", String(opening));
      if (opening) refreshMenuGlassMap(elements.editorMenu);
    });
    elements.editorModal.addEventListener("click", (event) => {
      if (!event.target.closest(".editor-menu-wrap")) closeEditorMenu();
    });
  }

  // The note body has two ways to edit the same text: "live" (the formatted note, editable in place; the
  // default) and "source" (the raw Markdown). Both surfaces always hold the same content.
  function setMarkdownTab(mode) {
    const live = mode === "live";
    appState.editorMode = live ? "live" : "source";
    elements.mdLiveTab.classList.toggle("active", live);
    elements.mdSourceTab.classList.toggle("active", !live);
    elements.liveEditor.classList.toggle("hidden", !live);
    elements.editorBody.classList.toggle("hidden", live);
    if (live && liveEditor.getText() !== elements.editorBody.value) liveEditor.setText(elements.editorBody.value);
    queueFormatSync();
  }

  // --- Reminders: up to 3 rows, each a time + a simple repeat. Rules the dropdown can't
  //     express (weekdays, nth weekday, interval > 1, end conditions) stay as the phone set them.

  function renderEditorReminders() {
    const container = elements.editorReminders;
    container.innerHTML = "";
    appState.editorReminders.forEach((reminder, index) => {
      const row = node("div", "reminder-row reminder-card");

      // The time is chosen in the page's own picker (the browser's date popup can't wear the theme), which also
      // offers the phone's quick times.
      const when = node("button", "when-btn");
      when.type = "button";
      const paintWhen = () => {
        const set = Number.isFinite(reminder.reminderAt);
        when.replaceChildren(makeSym("event"), node("span", "", set ? formatDateTimeLong(reminder.reminderAt) : "Pick a time"));
      };
      paintWhen();
      when.addEventListener("click", async () => {
        const presets = await loadPresets();
        picker.pickDateTime({
          anchor: when,
          at: reminder.reminderAt,
          presets: presets.presets,
          onPick: (picked) => {
            // A plain Weekly/Monthly follows its date: carry it to the new day instead of keeping the old
            // weekday / day of month the phone had written down. A custom rule keeps what it says.
            if (reminder.recurrence && isSimpleRule(reminder.recurrence, anchorOf(reminder))) {
              reminder.recurrence = { unit: reminder.recurrence.unit, interval: 1 };
            }
            reminder.reminderAt = picked;
            delete reminder.originalReminderAt; // an explicit new time replaces any snooze origin
            paintWhen();
          },
        });
      });

      const originalRule = reminder.recurrence || null;
      const isCustom = Boolean(originalRule) && !isSimpleRule(originalRule, anchorOf(reminder));
      const repeat = node("select");
      REPEAT_PRESETS.forEach(([value, label]) => repeat.appendChild(new Option(label, value)));
      if (isCustom) repeat.appendChild(new Option("Custom — edit on phone", "CUSTOM"));
      repeat.value = isCustom ? "CUSTOM" : originalRule ? originalRule.unit : "";
      repeat.addEventListener("change", () => {
        if (repeat.value === "CUSTOM") {
          reminder.recurrence = originalRule; // back to the phone's own rule
        } else {
          reminder.recurrence = repeat.value ? { unit: repeat.value, interval: 1 } : null;
        }
      });

      const remove = makeIconAction("✕", "Remove reminder");
      remove.addEventListener("click", () => {
        appState.editorReminders.splice(index, 1);
        renderEditorReminders();
      });

      row.append(when, repeat, remove);
      container.appendChild(row);
    });
    elements.addReminderBtn.classList.toggle("hidden", appState.editorReminders.length >= MAX_REMINDERS);
    elements.clearRemindersBtn.classList.toggle("hidden", appState.editorReminders.length === 0);
  }

  // --- Notification action: one per note, as on the phone: a type, the target that type needs, and the button's label.

  // What is wrong with the target typed for this action, or "" (same rules as the phone's action picker).
  function notifActionTargetProblem(action) {
    const info = NOTIF_ACTION_TYPES[action.type] || {};
    if (!info.field) return "";
    const value = action.details.trim();
    if (!value) return `${info.field} is required`;
    const isPhone = action.type === "CALL_NUMBER" || action.type === "SEND_MESSAGE";
    if (isPhone && !(/\d/.test(value) && PHONE_TARGET.test(value))) return "Enter a valid phone number";
    if (action.type === "SEND_EMAIL" && !EMAIL_TARGET.test(value)) return "Enter a valid email address";
    return "";
  }

  function sameNotifAction(a, b) {
    if (!a || !b) return !a && !b;
    return a.type === b.type && a.title.trim() === b.title.trim() && a.details.trim() === b.details.trim();
  }

  // null = untouched (leave it out of the save, so the phone keeps its action, contact name and icon as they are).
  function editorNotifActionsToSend() {
    const now = appState.editorNotifAction;
    if (sameNotifAction(now, appState.editorNotifActionBefore)) return null;
    if (!now) return [];
    const info = NOTIF_ACTION_TYPES[now.type] || {};
    return [{ type: now.type, title: now.title.trim() || info.label || now.type, details: now.details.trim() }];
  }

  function editorNotifActionProblem() {
    const action = appState.editorNotifAction;
    if (!action || sameNotifAction(action, appState.editorNotifActionBefore)) return "";
    return notifActionTargetProblem(action);
  }

  function makeChoiceRow(symbol, title, subtitle) {
    const row = node("button", "choice-row");
    row.type = "button";
    const text = node("span", "choice-text");
    text.appendChild(node("span", "choice-title", title));
    if (subtitle) text.appendChild(node("span", "choice-sub", subtitle));
    row.append(makeSym(symbol), text, makeSym("chevron_right"));
    return row;
  }

  // Picking a type in the list: a fresh action of that type, or what the note already had if it is that type.
  function pickNotifActionType(value) {
    const before = appState.editorNotifActionBefore;
    const current = appState.editorNotifAction;
    if (!(current && current.type === value)) {
      appState.editorNotifAction =
        before && before.type === value
          ? Object.assign({}, before) // back to the app / shortcut the phone set
          : { type: value, title: NOTIF_ACTION_TYPES[value].label, details: "", extra: "" };
    }
    appState.actionStep = "edit";
    renderEditorNotifAction();
    const first = elements.editorNotifAction.querySelector("input");
    if (first) first.focus();
  }

  // These fields hold a phone number, an address or a link, not a login or a saved contact: keep the browser's autofill and
  // the password managers' fill buttons out of them (each manager has its own opt-out attribute).
  function noAutofill(input) {
    input.type = "text"; // type="tel" / "email" invite the browser's contact autofill
    input.autocomplete = "off";
    input.autocapitalize = "off";
    input.spellcheck = false;
    input.name = "note-action-field";
    input.setAttribute("autocorrect", "off");
    ["data-lpignore", "data-1p-ignore", "data-bwignore", "data-protonpass-ignore"].forEach((attribute) => input.setAttribute(attribute, "true"));
    input.setAttribute("data-form-type", "other");
    return input;
  }

  function makeFieldInput(placeholder, value) {
    const input = noAutofill(node("input", "field-input"));
    input.placeholder = placeholder;
    input.value = value;
    return { input };
  }

  // The icon in its rounded tile, at the start of a row of the action editor.
  function makeFieldTile(symbol, tone, pictureUrl) {
    const tile = node("span", `field-tile ${tone}`);
    setFieldTilePicture(tile, symbol, pictureUrl);
    return tile;
  }

  // The tile shows the picture when there is one (it falls back to the symbol if it can't be loaded).
  function setFieldTilePicture(tile, symbol, pictureUrl) {
    const symbolOnly = () => tile.replaceChildren(makeSym(symbol));
    if (!pictureUrl) {
      symbolOnly();
      return;
    }
    const img = node("img", "field-tile-img");
    img.alt = "";
    img.addEventListener("error", symbolOnly);
    img.src = pictureUrl;
    tile.replaceChildren(img);
  }

  // A row of the editor with something to type: icon tile, the field's name above, the input below.
  function makeInputRow(symbol, tone, label, input, pictureUrl) {
    const row = node("label", "field-row editable");
    const text = node("span", "field-text");
    text.append(node("span", "field-label", label), input);
    row.append(makeFieldTile(symbol, tone, pictureUrl), text);
    return row;
  }

  // The Notification action sheet, in the phone's two steps: the list of types, then the editor (the type, the target
  // it needs, the button's label). The list has no footer; the editor has Cancel / Reset / Save.
  function renderEditorNotifAction() {
    const container = elements.editorNotifAction;
    container.innerHTML = "";
    const action = appState.editorNotifAction;
    const before = appState.editorNotifActionBefore;
    const choosing = appState.actionStep === "choose";
    elements.actionSheetSubtitle.classList.toggle("hidden", !choosing);
    elements.actionSheetActions.classList.toggle("hidden", choosing);
    elements.actionResetBtn.classList.toggle("hidden", !action);

    if (choosing) {
      const list = node("div", "choice-list");
      Object.entries(NOTIF_ACTION_TYPES).forEach(([value, info]) => {
        if (info.builtIn) return;
        if (info.phoneOnly && !(before && before.type === value)) return; // kept when the note has one, never created here
        const row = makeChoiceRow(info.icon, info.label, info.phoneOnly ? "Set on the phone" : "");
        row.addEventListener("click", () => pickNotifActionType(value));
        list.appendChild(row);
      });
      container.appendChild(list);
      return;
    }

    const info = action ? NOTIF_ACTION_TYPES[action.type] || { label: action.type, icon: "bolt" } : null;
    const typeRow = node("button", "field-row prominent");
    typeRow.type = "button";
    const typeText = node("span", "field-text");
    typeText.append(node("span", "field-label", "Action type"), node("span", "field-value", info ? info.label : "None"));
    typeRow.append(makeFieldTile(info ? info.icon : "bolt", "tone-primary"), typeText, makeSym("chevron_right"));
    typeRow.addEventListener("click", () => {
      appState.actionStep = "choose";
      renderEditorNotifAction();
    });
    container.appendChild(typeRow);
    if (!action) return;

    // The target the type needs: its name on the first line, what you typed on the second (as on the phone).
    if (info.field) {
      const target = makeFieldInput(info.field, action.details);
      const error = node("div", "action-error hidden");
      const showError = () => {
        const problem = action.details.trim() ? notifActionTargetProblem(action) : ""; // an empty box is only flagged on Save
        error.textContent = problem;
        error.classList.toggle("hidden", !problem);
      };
      target.input.inputMode = info.input; // phone keypad / email / URL keyboard on touch screens
      const targetRow = makeInputRow(info.icon, "tone-plain", info.field, target.input, action.iconUrl);
      target.input.addEventListener("input", () => {
        action.details = target.input.value;
        action.extra = ""; // typed in, so no longer the contact the phone picked
        if (action.iconUrl) {
          action.iconUrl = ""; // ...and not that contact's picture
          setFieldTilePicture(targetRow.querySelector(".field-tile"), info.icon, "");
        }
        showError();
      });
      container.append(targetRow, error);
      showError();
    } else if (info.phoneOnly) {
      const what = action.type === "OPEN_APP" ? "App" : "Shortcut";
      const row = node("div", "field-row static");
      const text = node("span", "field-text");
      text.append(node("span", "field-label", what), node("span", "field-value", notifActionTarget(action) || info.label));
      row.append(makeFieldTile(info.icon, "tone-plain", action.iconUrl), text);
      container.appendChild(row);
    }

    const label = makeFieldInput(info.label, action.title);
    label.input.addEventListener("input", () => {
      action.title = label.input.value;
    });
    container.appendChild(makeInputRow("edit", "tone-accent", "Button label", label.input));
  }

  // --- Checklist rows

  function moveEditorItem(index, direction) {
    const items = appState.editorItems;
    const isTopLevel = (item) => (item.depth || 0) === 0;
    // Start of the top-level block (a parent plus its children) that ends just before `from`.
    const blockEnd = (from) => {
      let end = from + 1;
      while (end < items.length && !isTopLevel(items[end])) end++;
      return end;
    };

    if (isTopLevel(items[index])) {
      // A parent moves together with its children.
      const end = blockEnd(index);
      const block = items.slice(index, end);
      if (direction < 0) {
        let previous = index - 1;
        while (previous >= 0 && !isTopLevel(items[previous])) previous--;
        if (previous < 0) return;
        items.splice(index, block.length);
        items.splice(previous, 0, ...block);
      } else {
        if (end >= items.length) return;
        const nextBlock = items.slice(end, blockEnd(end));
        items.splice(end, nextBlock.length);
        items.splice(index, 0, ...nextBlock);
      }
    } else {
      // A child only trades places with its siblings.
      const target = index + direction;
      if (target < 0 || target >= items.length || isTopLevel(items[target])) return;
      [items[index], items[target]] = [items[target], items[index]];
    }
    reorderEditorItems(); // a move can't carry an item across the to-do / completed boundary
    renderEditorChecklist();
  }

  // The split the phone makes in a checklist: what's still to do first, ticked items after it. A
  // parent travels with its children; inside a parent the unticked children come first.
  function orderChecklist(items) {
    const blocks = [];
    items.forEach((item) => {
      if ((item.depth || 0) === 0 || blocks.length === 0) {
        blocks.push({ parent: item, children: [] });
      } else {
        blocks[blocks.length - 1].children.push(item);
      }
    });
    const active = [];
    const done = [];
    blocks.forEach(({ parent, children }) => {
      const kids = children.filter((child) => !child.checked).concat(children.filter((child) => child.checked));
      (parent.checked ? done : active).push(parent, ...kids);
    });
    return { active, done };
  }

  function reorderEditorItems() {
    const { active, done } = orderChecklist(appState.editorItems);
    appState.editorItems = active.concat(done);
  }

  // Ticking follows the phone's rules (ChecklistEditor.toggleChecked): a parent ticks all its
  // children, the last child ticked ticks the parent, unticking a child unticks its parent.
  function toggleEditorItem(item, checked) {
    const items = appState.editorItems;
    const index = items.indexOf(item);
    item.checked = checked;
    if ((item.depth || 0) === 0) {
      for (let cursor = index + 1; cursor < items.length && (items[cursor].depth || 0) > 0; cursor += 1) {
        items[cursor].checked = checked;
      }
    } else {
      const parent = findNearestParent(index);
      if (parent) {
        const siblings = [];
        for (let cursor = items.indexOf(parent) + 1; cursor < items.length && (items[cursor].depth || 0) > 0; cursor += 1) {
          siblings.push(items[cursor]);
        }
        parent.checked = checked ? siblings.every((sibling) => sibling.checked) : false;
      }
    }
    reorderEditorItems();
    renderEditorChecklist();
  }

  function findNearestParent(index) {
    for (let cursor = index - 1; cursor >= 0; cursor -= 1) {
      if ((appState.editorItems[cursor].depth || 0) === 0) {
        return appState.editorItems[cursor];
      }
    }
    return null;
  }

  function focusChecklistInput(index) {
    const inputs = elements.editorChecklist.querySelectorAll('input[type="text"]');
    if (inputs[index]) inputs[index].focus();
  }

  // The nearest ancestor that scrolls (the open note's body), so a drag near its edge can scroll it.
  function scrollParentOf(el) {
    for (let parent = el.parentElement; parent; parent = parent.parentElement) {
      const overflow = getComputedStyle(parent).overflowY;
      if ((overflow === "auto" || overflow === "scroll") && parent.scrollHeight > parent.clientHeight) return parent;
    }
    return document.scrollingElement;
  }

  // Dragging a checklist item by its handle, with the phone's rules: a parent takes its children along and can only land
  // between other parents (with their children), a child can land anywhere and joins the parent above it (or stands alone
  // at the very top). While it is held, the items around it slide out of the way and a dashed slot shows where it will land.
  // Ticked items sit in their own part and don't move. Esc cancels. Works with a mouse, a finger or a pen.
  function startChecklistDrag(event, handle, item) {
    if (event.button > 0) return;
    const items = appState.editorItems;
    const from = items.indexOf(item);
    const activeCount = orderChecklist(items).active.length;
    if (from < 0 || from >= activeCount) return;
    event.preventDefault();

    const list = elements.editorChecklist;
    const blocks = Array.from(list.querySelectorAll(".editor-check-block"));
    const isParent = (item.depth || 0) === 0;
    let to = from + 1;
    if (isParent) while (to < items.length && (items[to].depth || 0) > 0) to += 1; // its children
    const moving = blocks.slice(from, to);
    const staying = []; // the to-do items that are not being dragged, in order
    for (let i = 0; i < activeCount; i += 1) if (i < from || i >= to) staying.push(i);
    const others = staying.map((index) => blocks[index]);

    // Measure the list as it is now. Positions are in the list's own coordinates, so scrolling doesn't change them.
    const listTop = list.getBoundingClientRect().top;
    const topOf = (block) => block.getBoundingClientRect().top - listTop;
    const bottomOf = (block) => block.getBoundingClientRect().bottom - listTop;
    const rowGap = parseFloat(getComputedStyle(list).rowGap) || 8;
    const movingTop = topOf(moving[0]);
    const span = bottomOf(moving[moving.length - 1]) - movingTop + rowGap; // the room the dragged items take in the list
    const otherTops = others.map(topOf);
    const otherBottoms = others.map(bottomOf);
    // How far the p-th item that stays has to slide when the dragged ones land before the `at`-th: the ones from there on
    // make room (down), and the ones that were below the dragged items close the hole they left (up).
    const shiftOf = (p, at) => (p >= at ? span : 0) - (staying[p] >= to ? span : 0);

    // Where it can land. `y` is where the pointer picks it (measured on the list as it was, so sliding can't make it flicker);
    // `slotTop` is where the room opens once everything has slid.
    const gaps = [];
    for (let at = 0; at <= staying.length; at += 1) {
      if (isParent && at < staying.length && (items[staying[at]].depth || 0) > 0) continue; // inside another parent's group
      const last = staying.length - 1;
      const y = at < staying.length ? otherTops[at] - 4 : last >= 0 ? otherBottoms[last] + 4 : movingTop;
      const slotTop = at < staying.length ? otherTops[at] + shiftOf(at, at) - span : last >= 0 ? otherBottoms[last] + shiftOf(last, at) + rowGap : movingTop;
      const nested = !isParent && staying.slice(0, at).some((index) => (items[index].depth || 0) === 0);
      gaps.push({ at, y, slotTop, nested });
    }

    const slot = node("div", "check-drop-slot");
    slot.style.height = `${Math.round(span - rowGap)}px`;
    list.appendChild(slot);
    requestAnimationFrame(() => slot.classList.add("ready")); // it appears in place, then glides from one landing to the next
    others.forEach((block) => block.classList.add("shifting"));
    moving.forEach((block) => block.classList.add("dragging"));
    document.body.classList.add("item-dragging");
    handle.setPointerCapture(event.pointerId);

    const scroller = scrollParentOf(list);
    const pointerInList = (clientY) => clientY - list.getBoundingClientRect().top;
    const startPointer = pointerInList(event.clientY);
    const wasNested = moving[0].classList.contains("nested");
    let lastClientY = event.clientY;
    let target = null;
    let frame = 0;
    let finished = false;

    const place = () => {
      others.forEach((block, p) => {
        const dy = shiftOf(p, target.at);
        block.style.transform = dy ? `translateY(${dy}px)` : "";
      });
      slot.style.top = `${Math.round(target.slotTop)}px`;
      slot.classList.toggle("nested", target.nested);
      if (!isParent) moving[0].classList.toggle("nested", target.nested); // shows whether it will join a parent
    };
    const update = () => {
      const pointer = pointerInList(lastClientY);
      moving.forEach((block) => {
        block.style.transform = `translateY(${Math.round(pointer - startPointer)}px)`;
      });
      const best = gaps.reduce((nearest, gap) => (Math.abs(gap.y - pointer) < Math.abs(nearest.y - pointer) ? gap : nearest), gaps[0]);
      if (best !== target) {
        target = best;
        place();
      }
    };
    // Near the top or bottom edge of the open note, keep scrolling while the item is held there.
    const scrollAtEdges = () => {
      const box = scroller === document.scrollingElement ? { top: 0, bottom: window.innerHeight } : scroller.getBoundingClientRect();
      const edge = 48;
      let step = 0;
      if (lastClientY < box.top + edge) step = -Math.ceil((box.top + edge - lastClientY) / 4);
      else if (lastClientY > box.bottom - edge) step = Math.ceil((lastClientY - (box.bottom - edge)) / 4);
      if (step !== 0) {
        scroller.scrollTop += clampNumber(step, -18, 18);
        update();
      }
      frame = requestAnimationFrame(scrollAtEdges);
    };

    const onMove = (moveEvent) => {
      lastClientY = moveEvent.clientY;
      update();
    };
    const onKey = (keyEvent) => {
      if (keyEvent.key !== "Escape") return;
      keyEvent.preventDefault();
      keyEvent.stopImmediatePropagation(); // the editor's own Esc (close the note) must not also run
      finish(false);
    };
    // Puts the list back as it was built; the dragged items are then either left alone or already re-rendered in place.
    const cleanUp = () => {
      document.body.classList.remove("item-dragging");
      slot.remove();
      others.forEach((block) => {
        block.classList.remove("shifting");
        block.style.transform = "";
      });
      moving.forEach((block) => {
        block.classList.remove("dragging", "settling");
        block.style.transform = "";
      });
      moving[0].classList.toggle("nested", wasNested);
    };
    const commit = () => {
      // `at` counts the items that stay, which are all that is left once the dragged ones are taken out.
      const moved = items.splice(from, to - from);
      items.splice(target.at, 0, ...moved);
      if (!isParent) {
        const parent = items.slice(0, target.at).reverse().find((other) => (other.depth || 0) === 0);
        moved[0].depth = parent ? 1 : 0;
        moved[0].parentId = parent ? parent.id || null : null;
      }
      renderEditorChecklist();
    };
    const finish = (drop) => {
      if (finished) return;
      finished = true;
      cancelAnimationFrame(frame);
      handle.removeEventListener("pointermove", onMove);
      handle.removeEventListener("pointerup", onUp);
      handle.removeEventListener("pointercancel", onCancel);
      document.removeEventListener("keydown", onKey, true);
      if (handle.hasPointerCapture(event.pointerId)) handle.releasePointerCapture(event.pointerId);
      if (!drop) {
        cleanUp();
        return;
      }
      // Settle into the slot, then rebuild the list in its new order.
      moving.forEach((block) => {
        block.classList.add("settling");
        block.style.transform = `translateY(${Math.round(target.slotTop - movingTop)}px)`;
      });
      setTimeout(() => {
        cleanUp();
        commit();
      }, 140);
    };
    const onUp = () => finish(true);
    const onCancel = () => finish(false);

    handle.addEventListener("pointermove", onMove);
    handle.addEventListener("pointerup", onUp);
    handle.addEventListener("pointercancel", onCancel);
    document.addEventListener("keydown", onKey, true);
    update();
    frame = requestAnimationFrame(scrollAtEdges);
  }

  function renderEditorChecklist() {
    elements.editorChecklist.innerHTML = "";
    reorderEditorItems(); // whatever changed (indent, remove, add), the to-do / completed split holds
    const todoCount = orderChecklist(appState.editorItems).active.length;
    appState.editorItems.forEach((item, index) => {
      if (index === todoCount && todoCount < appState.editorItems.length) {
        elements.editorChecklist.appendChild(node("div", "check-divider", "Completed"));
      }
      const block = node("div", `editor-check-block${item.depth > 0 ? " nested" : ""}`);
      const row = node("div", "editor-check-item");

      // The handle to drag by (ticked items are in their own part and don't move, so they have none). With the handle
      // focused, the up and down arrow keys move the item too.
      let handle;
      if (index < todoCount) {
        handle = node("button", "check-handle");
        handle.type = "button";
        handle.title = "Drag to reorder";
        handle.setAttribute("aria-label", "Move item: drag it, or use the up and down arrow keys");
        handle.appendChild(makeSym("drag_indicator"));
        handle.addEventListener("pointerdown", (event) => startChecklistDrag(event, handle, item));
        handle.addEventListener("keydown", (event) => {
          if (event.key !== "ArrowUp" && event.key !== "ArrowDown") return;
          event.preventDefault();
          moveEditorItem(appState.editorItems.indexOf(item), event.key === "ArrowUp" ? -1 : 1);
          const handles = elements.editorChecklist.querySelectorAll(".check-handle");
          const again = handles[appState.editorItems.indexOf(item)];
          if (again) again.focus();
        });
      } else {
        handle = node("span", "check-handle-space");
      }

      const checkbox = node("input");
      checkbox.type = "checkbox";
      checkbox.checked = Boolean(item.checked);
      checkbox.addEventListener("change", () => toggleEditorItem(item, checkbox.checked));

      const input = node("input");
      input.type = "text";
      input.maxLength = MAX_CHECKLIST_ITEM_TEXT_CHARS;
      input.value = item.text || "";
      input.placeholder = "Checklist item…";
      input.addEventListener("input", () => {
        item.text = input.value;
      });
      input.addEventListener("keydown", (event) => {
        if (event.key !== "Enter") return;
        event.preventDefault();
        if (appState.editorItems.length >= MAX_CHECKLIST_ITEMS) {
          showToast(`Checklist limit reached (max ${MAX_CHECKLIST_ITEMS} items)`);
          return;
        }
        // New items start unchecked, so they belong in the to-do part: right below this one, or at
        // the end of it when this one is already ticked.
        const todoCount = orderChecklist(appState.editorItems).active.length;
        const insertAt = item.checked ? todoCount : index + 1;
        const sibling = item.checked ? {} : { depth: item.depth, parentId: item.parentId };
        appState.editorItems.splice(insertAt, 0, Object.assign(blankItem(), sibling));
        renderEditorChecklist();
        focusChecklistInput(insertAt);
      });

      const tools = [
        ["≡", "Details", () => {
          item.showDetails = !item.showDetails;
          renderEditorChecklist();
        }],
        [item.depth > 0 ? "←" : "→", item.depth > 0 ? "Outdent" : "Indent", () => {
          if (item.depth > 0) {
            item.depth = 0;
            item.parentId = null;
          } else if (index > 0) {
            const parent = findNearestParent(index);
            if (parent) {
              item.depth = 1;
              item.parentId = parent.id || null;
            }
          }
          renderEditorChecklist();
        }],
        ["✕", "Remove item", () => {
          appState.editorItems.splice(index, 1);
          renderEditorChecklist();
        }],
      ];
      row.append(handle, checkbox, input);
      tools.forEach(([symbol, title, onClick]) => {
        const btn = makeIconAction(symbol, title);
        btn.addEventListener("click", onClick);
        row.appendChild(btn);
      });
      block.appendChild(row);

      if (item.showDetails || item.details) {
        const details = node("textarea", "check-details-input");
        details.rows = 2;
        details.maxLength = MAX_CHECKLIST_ITEM_DETAILS_CHARS;
        details.placeholder = "Details…";
        details.value = item.details || "";
        details.addEventListener("input", () => {
          item.details = details.value;
        });
        block.appendChild(details);
      }
      elements.editorChecklist.appendChild(block);
    });
  }

  function setAllEditorItemsChecked(checked) {
    appState.editorItems.forEach((item) => {
      item.checked = checked;
    });
    reorderEditorItems();
    renderEditorChecklist();
  }

  async function applyEditorFlags(noteId, previous) {
    const wasPinned = previous ? Boolean(previous.pinned) : false;
    const wasStarred = previous ? Boolean(previous.starred) : false;
    if (appState.editorPinned !== wasPinned) {
      await postJson("/api/notes/batch", { ids: [noteId], action: appState.editorPinned ? "pin" : "unpin" });
    }
    if (appState.editorStarred !== wasStarred) {
      await postJson("/api/notes/batch", { ids: [noteId], action: appState.editorStarred ? "star" : "unstar" });
    }
  }

  async function saveEditor() {
    if (appState.saving) return;
    if (!closeEditorSheet(true)) return; // Ctrl+S with a sheet open saves what it holds, if that is valid
    const actionProblem = editorNotifActionProblem();
    if (actionProblem) {
      showToast(`Notification action: ${actionProblem}`);
      return;
    }
    appState.saving = true;
    elements.editorSaveBtn.disabled = true;
    const editing = appState.editingNote;
    const payload = collectEditorPayload();
    const send = (baseUpdatedAt) =>
      editing
        ? apiFetch(`/api/notes/${editing.id}`, {
            method: "PUT",
            body: JSON.stringify(baseUpdatedAt ? Object.assign({}, payload, { baseUpdatedAt }) : payload),
          })
        : apiFetch("/api/notes", { method: "POST", body: JSON.stringify(payload) });

    try {
      let saved;
      try {
        saved = await send(editing && editing.updatedAt);
      } catch (err) {
        const overwrite =
          err.status === 409 && confirm("This note was changed on the phone while you were editing.\n\nOverwrite the phone's version with yours?");
        if (!overwrite) throw err;
        saved = await send(null);
      }
      await applyEditorFlags(saved.id, editing);
      const notUploaded = await uploadEditorMedia(saved.id);
      openViewer(saved, { animate: false });
      closeEditor();
      const done = editing ? "Saved" : "Created";
      showToast(notUploaded.length ? `${done}, but not sent to the phone: ${notUploaded.join("; ")}` : done);
      if (!editing) appState.pendingRevealId = saved.id;
      loadNotes();
    } catch (err) {
      if (err.message !== "Unauthorized") showToast(err.message);
    } finally {
      appState.saving = false;
      elements.editorSaveBtn.disabled = false;
      elements.editorSaveStatus.textContent = "";
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Reminder alerts
  //
  // While the tab is open (foreground or background) a due reminder raises a banner, flashes the tab
  // title and plays a short chime; the phone still rings too. Reminders that came due longer ago than
  // ALERT_WINDOW_MS aren't announced one by one: a single "N overdue" alert sums them up when the page
  // opens and when it reconnects.
  //
  // Browsers only allow real desktop notifications from a secure context, so when the phone serves
  // HTTPS the page also offers them (after one click on "Enable notifications"), shown only while this
  // tab isn't the one in front of you. Plain HTTP on the LAN is not a secure context, so there the
  // banner is all there is. Where the browser also trusts the certificate (it runs service workers),
  // a reminder's notification has Done and Snooze buttons that work even after the tab is closed
  // (see sw.js); otherwise it is a plain notification that needs the tab to stay open.
  // ---------------------------------------------------------------------------------------------

  const DIGEST_KEY = "overdue-digest";

  function updateReminderIndex(notes) {
    appState.reminderNotes = notes;
    if (appState.digestPending) {
      appState.digestPending = false;
      announceOverdueBacklog();
    }
    checkDueReminders();
  }

  async function refreshReminderIndex() {
    const data = await guarded(() => apiFetch("/api/notes?shelf=active"));
    if (data) updateReminderIndex(data.notes || []);
  }

  function alertKey(note, reminder) {
    return `${note.id}:${reminder.reminderAt}`;
  }

  function checkDueReminders() {
    if (!appState.token) return;
    const now = Date.now();
    // Cards decide "overdue" and whether to offer Snooze at render time, so repaint the moment a
    // reminder crosses into due while the page sits open.
    const crossedIntoDue = appState.reminderNotes.some(
      (note) =>
        !note.completedAt &&
        remindersOf(note).some((reminder) => reminder.reminderAt > appState.lastDueCheck && reminder.reminderAt <= now),
    );
    appState.lastDueCheck = now;
    if (crossedIntoDue) {
      renderNotes();
      refreshViewer();
    }
    appState.reminderNotes.forEach((note) => {
      if (note.completedAt || note.archived || note.trashed) return;
      remindersOf(note).forEach((reminder) => {
        const age = now - reminder.reminderAt;
        if (age < 0 || age > ALERT_WINDOW_MS) return;
        const key = alertKey(note, reminder);
        if (appState.firedAlerts.has(key)) return;
        appState.firedAlerts.add(key);
        localStorage.setItem(FIRED_ALERTS_KEY, JSON.stringify(Array.from(appState.firedAlerts).slice(-200)));
        showDueBanner(note, reminder, key);
      });
    });
    pruneDueBanners();
  }

  function showDueBanner(note, reminder, key) {
    const banner = node("div", "alert-banner");
    banner.dataset.key = key;
    banner.dataset.noteId = note.id;
    banner.appendChild(node("div", "alert-title", note.title || "(Untitled reminder)"));
    banner.appendChild(node("div", "alert-sub", `Due ${formatDateTime(reminder.reminderAt)}`));

    const buttons = node("div", "alert-actions");
    const add = (label, className, onClick) => {
      const btn = node("button", `btn btn-sm ${className}`, label);
      btn.type = "button";
      btn.addEventListener("click", onClick);
      buttons.appendChild(btn);
    };
    add("Done", "btn-primary", async () => {
      if (await runNoteAction([note.id], "done")) dismissBanner(banner);
    });
    add("Snooze", "btn-tonal", async (event) => {
      if (await chooseSnooze(note, event.currentTarget)) dismissBanner(banner);
    });
    add("Open", "btn-text", async () => {
      await openNoteFromAlert(note.id);
      dismissBanner(banner);
    });
    add("✕", "btn-text", () => dismissBanner(banner));
    banner.appendChild(buttons);
    elements.alertStack.appendChild(banner);

    const isDefaultVis = (note.visibility || "DEFAULT") === "DEFAULT";
    showDesktopNotice({
      key,
      noteId: note.id,
      title: note.title || "(Untitled reminder)",
      body: `Due ${formatDateTime(reminder.reminderAt)}`,
      image: isDefaultVis && note.hasPicture ? note.heroUrl : "",
      heroFraming: isDefaultVis && note.hasPicture ? note.heroFraming : null,
      customAction: isDefaultVis ? buildDesktopCustomAction(note, note.title || "(Untitled reminder)", "") : null,
    });
    playChime();
    updateTitleFlash();
  }

  async function openNoteFromAlert(noteId) {
    setShelf("active");
    await loadNotes();
    const fresh = findNote(noteId);
    if (fresh) openViewer(fresh);
  }

  function findBanner(key) {
    return elements.alertStack.querySelector(`[data-key="${CSS.escape(key)}"]`);
  }

  // A notification (or its banner) was clicked: show what it is about, and drop the banner.
  async function openFromNotice(key, noteId) {
    if (key === DIGEST_KEY) {
      await showOverdue();
    } else if (noteId) {
      await openNoteFromAlert(noteId);
    }
    const banner = findBanner(key);
    if (banner) dismissBanner(banner);
  }

  function dismissBanner(banner) {
    closeDesktopNotice(banner.dataset.key);
    banner.remove();
    updateTitleFlash();
  }

  // The active list with its Overdue section open and scrolled to, if the list has one.
  async function showOverdue() {
    setShelf("active");
    await loadNotes();
    const group = elements.notesContainer.querySelector('[data-section="OVERDUE"]');
    if (!group) return;
    group.classList.remove("collapsed");
    group.querySelector(".section-header-btn")?.setAttribute("aria-expanded", "true");
    // The top bar (search, + Note, + List) is sticky, so stop below it rather than under it.
    const top = group.getBoundingClientRect().top + window.scrollY - elements.topbar.offsetHeight - 8;
    window.scrollTo({ top: Math.max(0, top), behavior: "smooth" });
  }

  // Reminders that came due longer ago than the alert window, and are still waiting.
  function overdueBacklog() {
    const cutoff = Date.now() - ALERT_WINDOW_MS;
    return appState.reminderNotes.filter(
      (note) =>
        !note.completedAt && !note.archived && !note.trashed && remindersOf(note).some((reminder) => reminder.reminderAt < cutoff),
    );
  }

  // One alert for everything overdue, instead of one per reminder. Said again only when the set has changed since
  // the last time (a Wi-Fi blip that reconnects shouldn't repeat itself).
  function announceOverdueBacklog() {
    const backlog = overdueBacklog();
    if (backlog.length === 0) return;
    const signature = backlog
      .map((note) => note.id)
      .sort((a, b) => a - b)
      .join(",");
    if (signature === appState.lastDigestSignature) return;
    appState.lastDigestSignature = signature;

    const count = backlog.length;
    const title = `${count} overdue reminder${count === 1 ? "" : "s"}`;
    const names = backlog.slice(0, 3).map((note) => note.title || "Untitled");
    const body = names.join(", ") + (count > 3 ? ` and ${count - 3} more` : "");

    findBanner(DIGEST_KEY)?.remove();
    const banner = node("div", "alert-banner");
    banner.dataset.key = DIGEST_KEY;
    banner.appendChild(node("div", "alert-title", title));
    banner.appendChild(node("div", "alert-sub", body));
    const buttons = node("div", "alert-actions");
    const view = node("button", "btn btn-sm btn-primary", "View");
    view.type = "button";
    view.addEventListener("click", () => openFromNotice(DIGEST_KEY));
    const close = node("button", "btn btn-sm btn-text", "✕");
    close.type = "button";
    close.addEventListener("click", () => dismissBanner(banner));
    buttons.append(view, close);
    banner.appendChild(buttons);
    elements.alertStack.appendChild(banner);

    showDesktopNotice({ key: DIGEST_KEY, title, body });
    updateTitleFlash();
  }

  // Desktop notifications exist only in a secure context, i.e. when the phone serves HTTPS (or localhost).
  function desktopNotificationsAvailable() {
    return window.isSecureContext && "Notification" in window;
  }

  // Hide the per-note Notify button whenever the browser can't post notifications (plain HTTP or blocked).
  function canUseManualNotify() {
    return desktopNotificationsAvailable() && Notification.permission !== "denied";
  }

  // The "Enable notifications" button is there only until the browser has been asked (a granted or blocked
  // answer is the browser's to change, in its site settings).
  function updateNotifyButton() {
    const askable = desktopNotificationsAvailable() && Notification.permission === "default";
    elements.notifyBtn.classList.toggle("hidden", !askable);
    if (!canUseManualNotify()) {
      elements.viewerNotifyBtn.classList.add("hidden");
      elements.editorNotifyBtn.classList.add("hidden");
      elements.notesContainer.querySelectorAll('[data-act="toggle-notify"]').forEach((button) => button.remove());
    }
  }

  async function enableDesktopNotifications() {
    try {
      await Notification.requestPermission(); // must come from a click, which this is
    } catch (_) {}
    updateNotifyButton();
    if (Notification.permission === "granted") {
      showToast("Notifications are on");
      registerNotificationWorker();
    }
  }

  // The service worker (sw.js) is what gives a notification Done and Snooze buttons, and lets it be answered with no
  // tab open. Browsers run one only over HTTPS with a certificate they trust, so where it can't be registered
  // `swReg` stays null and notifications are the plain kind, handled by this page.
  // `swPending` lets a notification that is due the moment the page opens wait for the worker rather than going out
  // as a plain one without buttons.
  function registerNotificationWorker() {
    if (appState.swPending || !desktopNotificationsAvailable() || !("serviceWorker" in navigator)) return;
    if (Notification.permission !== "granted") return;
    appState.swPending = (async () => {
      try {
        const reg = await navigator.serviceWorker.register("/sw.js", { updateViaCache: "none" });
        await reg.update().catch(() => {});
        appState.swReg = await navigator.serviceWorker.ready;
      } catch (_) {}
    })();
  }

  const NOTICE_HERO_WIDTH = 728;
  const NOTICE_HERO_HEIGHT = 360;

  // Renders a cover picture onto a 2:1 Windows-toast-sized canvas using the same HeroFraming math as placeHero,
  // so the OS toast shows the user's chosen framing (or centered crop when unframed) instead of the top-left corner.
  async function renderFramedNoticeImage(src, framing) {
    if (!src) return "";
    try {
      const img = await new Promise((resolve, reject) => {
        const element = new Image();
        element.onload = () => resolve(element);
        element.onerror = reject;
        element.src = src;
      });
      const imgW = img.naturalWidth;
      const imgH = img.naturalHeight;
      if (!imgW || !imgH) return src;
      const boxW = NOTICE_HERO_WIDTH;
      const boxH = NOTICE_HERO_HEIGHT;
      const effective = framing || { x: 0.5, y: 0.5, zoom: 1 };
      const windowW = boxW / boxH > HERO_ASPECT ? boxW : boxH * HERO_ASPECT;
      const windowH = windowW / HERO_ASPECT;
      const scale = Math.max(windowW / imgW, windowH / imgH) * clampNumber(effective.zoom || 1, 1, 8);
      const width = imgW * scale;
      const height = imgH * scale;
      const offset = (box, win, size, focal) => {
        const low = (box + win) / 2 - size;
        const high = (box - win) / 2;
        return low <= high ? clampNumber(box / 2 - focal * size, low, high) : (low + high) / 2;
      };
      const left = offset(boxW, windowW, width, effective.x);
      const top = offset(boxH, windowH, height, effective.y);
      const canvas = document.createElement("canvas");
      canvas.width = boxW;
      canvas.height = boxH;
      const ctx = canvas.getContext("2d");
      if (!ctx) return src;
      ctx.drawImage(img, left, top, width, height);
      return canvas.toDataURL("image/jpeg", 0.9);
    } catch (_) {
      return src;
    }
  }

  // Maps a note's first desktop-supported notification action into the payload carried by the toast button.
  // Phone-only actions (Open app / Open shortcut) and built-in actions (Done / Snooze) are skipped.
  function buildDesktopCustomAction(note, title, body, editingThis = false) {
    const rawAction = editingThis ? appState.editorNotifAction : note.actions && note.actions[0];
    if (!rawAction || !rawAction.type) return null;
    const meta = NOTIF_ACTION_TYPES[rawAction.type];
    if (!meta || meta.phoneOnly || meta.builtIn) return null;
    const label = (rawAction.title || "").trim() || meta.label;
    const details = (rawAction.details || "").trim();
    const shareText = [title, body].filter(Boolean).join("\n");
    switch (rawAction.type) {
      case "OPEN_LINK": {
        if (!details) return null;
        const url = /^[a-z][a-z0-9+.-]*:/i.test(details) ? details : `https://${details}`;
        if (!/^https?:/i.test(url)) return null;
        return { type: rawAction.type, label, url };
      }
      case "SEND_EMAIL":
        return details ? { type: rawAction.type, label, url: `mailto:${details}` } : null;
      case "CALL_NUMBER":
        return details ? { type: rawAction.type, label, url: `tel:${details}` } : null;
      case "SEND_MESSAGE":
        return details ? { type: rawAction.type, label, url: `sms:${details}` } : null;
      case "GET_DIRECTIONS":
        return details
          ? { type: rawAction.type, label, url: `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(details)}` }
          : null;
      case "COPY_TO_CLIPBOARD":
      case "SHARE_CONTENT":
        return { type: rawAction.type, label, title, text: shareText };
      default:
        return null;
    }
  }

  async function runDesktopCustomAction(custom) {
    if (!custom) return;
    if (custom.url) {
      if (/^https?:/i.test(custom.url)) {
        window.open(custom.url, "_blank", "noopener,noreferrer");
      } else {
        window.location.href = custom.url;
      }
      return;
    }
    if (custom.type === "SHARE_CONTENT" && navigator.share) {
      try {
        await navigator.share({ title: custom.title || "Remember", text: custom.text || "" });
        return;
      } catch (_) {
        // User cancelled or share failed; fall through to clipboard if needed only on non-abort.
      }
    }
    if (custom.type === "COPY_TO_CLIPBOARD" || custom.type === "SHARE_CONTENT") {
      try {
        await navigator.clipboard.writeText(custom.text || custom.title || "");
        showToast("Copied to clipboard");
      } catch (_) {
        showToast("Could not copy to clipboard");
      }
    }
  }

  // The banner is enough while this tab is in front of you, so the desktop notification is for when it isn't
  // (unless `spec.force` is true, as when the user explicitly clicks Notify). It stays until dismissed (like the
  // phone's reminder), and goes by itself when the banner does (done or snoozed elsewhere).
  // `spec`: { key, title, body, noteId?, force?, image?, heroFraming?, customAction? }.
  // Windows caps web notifications at 2 action buttons: when a note has a desktop-supported custom action, it takes
  // the first slot alongside Done; otherwise the buttons are Done and Snooze.
  async function showDesktopNotice(spec) {
    if (!desktopNotificationsAvailable() || Notification.permission !== "granted") return false;
    if (!spec.force && !document.hidden && document.hasFocus()) return false;
    const options = { body: spec.body, tag: spec.key, icon: "/icon.png", requireInteraction: true, renotify: true };
    if (spec.image) {
      options.image = await renderFramedNoticeImage(spec.image, spec.heroFraming);
    }
    try {
      if (appState.swPending) await appState.swPending;
      if (appState.swReg) {
        let buttons = [];
        if (spec.noteId) {
          if (spec.customAction) {
            buttons = [
              { action: "custom", title: spec.customAction.label },
              { action: "done", title: "Done" },
            ];
          } else {
            // A notification can't ask how long, so its Snooze button takes the phone's first choice: the first named time
            // with Timing ("Soon"), a short length of time with Duration. The worker works it out again when it is pressed.
            const presets = await loadPresets();
            const first = presets && presets.type === "TIMING" && presets.presets.length > 0 ? presets.presets[0] : null;
            const snoozeTitle = first ? `Snooze · ${first.title}` : `Snooze ${DEFAULT_SNOOZE_MINUTES} min`;
            buttons = [
              { action: "done", title: "Done" },
              { action: "snooze", title: snoozeTitle },
            ];
          }
          buttons = buttons.slice(0, Notification.maxActions || 0);
        }
        await appState.swReg.showNotification(
          spec.title,
          Object.assign(options, {
            actions: buttons,
            data: {
              key: spec.key,
              noteId: spec.noteId,
              token: appState.token,
              snoozeMinutes: DEFAULT_SNOOZE_MINUTES,
              customAction: spec.customAction || null,
            },
          }),
        );
        return true;
      }
      const notice = new Notification(spec.title, options);
      notice.onclick = () => {
        window.focus();
        notice.close();
        openFromNotice(spec.key, spec.noteId);
      };
      notice.onclose = () => {
        if (appState.desktopNotices.get(spec.key) === notice) appState.desktopNotices.delete(spec.key);
      };
      appState.desktopNotices.set(spec.key, notice);
      return true;
    } catch (_) {
      // Some browsers (Chrome on Android) only show notifications through a service worker; the banner remains.
      return false;
    }
  }

  function manualNoticePrefix(noteId) {
    return `manual:${noteId}:`;
  }

  // Closes any active manual desktop notification(s) for [noteId].
  async function closeManualNotice(noteId) {
    const prefix = manualNoticePrefix(noteId);
    for (const [key, notice] of Array.from(appState.desktopNotices.entries())) {
      if (key.startsWith(prefix)) {
        appState.desktopNotices.delete(key);
        notice.close();
      }
    }
    if (appState.swReg) {
      try {
        const list = await appState.swReg.getNotifications();
        list.forEach((notice) => {
          if (notice.tag && notice.tag.startsWith(prefix)) notice.close();
        });
      } catch (_) {}
    }
  }

  // Builds the desktop notification's title and body for a note, matching the phone's visibility rules and
  // reflecting any unsaved edits if this note is open in the editor.
  function buildManualNoticeContent(note) {
    const editingThis = Boolean(appState.editingNote && appState.editingNote.id === note.id);
    const kind = editingThis ? appState.editorKind : note.kind;
    const visibility = editingThis ? elements.editorVisibility.value : note.visibility || "DEFAULT";
    const rawTitle = (editingThis ? elements.editorTitle.value : note.title || "").trim();
    const fallbackTitle = kind === "LIST" ? "(Untitled list)" : "(Untitled note)";
    if (visibility === "SECRET") {
      return { title: "Remember", body: "Hidden content", image: "", heroFraming: null, customAction: null };
    }
    const title = rawTitle || fallbackTitle;
    if (visibility === "PRIVATE") {
      return { title, body: "Hidden content", image: "", heroFraming: null, customAction: null };
    }
    const image = editingThis
      ? appState.editorMedia.hero
        ? appState.editorMedia.heroPreviewUrl
        : !appState.editorMedia.removeHero && note.hasPicture
          ? note.heroUrl
          : ""
      : note.hasPicture
        ? note.heroUrl
        : "";
    const heroFraming = editingThis && appState.editorMedia.hero ? null : note.heroFraming || null;
    let body = "";
    if (kind === "LIST") {
      const items = editingThis ? appState.editorItems : note.items || [];
      const remaining = items
        .filter((item) => !item.checked && (item.text || "").trim())
        .map((item) => RememberMarkdown.plainSnippet(item.text.trim(), 120));
      if (remaining.length > 0) {
        const preview = remaining.slice(0, 5).map((text) => `☐ ${text}`);
        if (remaining.length > 5) preview.push(`+${remaining.length - 5} more`);
        body = preview.join("\n");
      } else {
        const anyText = items.some((item) => (item.text || "").trim());
        body = anyText ? "All items completed" : "";
      }
    } else {
      const rawBody = editingThis ? elements.editorBody.value : note.body || "";
      body = RememberMarkdown.plainSnippet(rawBody, 220);
    }
    const customAction = buildDesktopCustomAction(note, title, body, editingThis);
    return { title, body, image, heroFraming, customAction };
  }

  // Posts (or re-posts) a desktop-only notification for [note] on this browser (never notifies the phone).
  // Uses a per-note tag with renotify:true so re-clicking updates any existing toast without duplicating.
  async function toggleNoteNotification(note) {
    if (!desktopNotificationsAvailable()) {
      showToast("Desktop notifications require HTTPS (turn on Secure connection in Device pairing)");
      return;
    }
    if (Notification.permission === "default") {
      try {
        await Notification.requestPermission();
      } catch (_) {}
      updateNotifyButton();
      if (Notification.permission === "granted") {
        registerNotificationWorker();
      }
    }
    if (Notification.permission !== "granted") {
      showToast("Notifications are blocked in your browser's site settings");
      return;
    }
    if (appState.swPending) await appState.swPending;
    await closeManualNotice(note.id);
    const key = `${manualNoticePrefix(note.id)}${Date.now()}`;
    const { title, body, image, heroFraming, customAction } = buildManualNoticeContent(note);
    const shown = await showDesktopNotice({ key, noteId: note.id, title, body, image, heroFraming, customAction, force: true });
    if (shown) {
      showToast("Notification posted");
    } else {
      showToast("Could not show desktop notification");
    }
  }

  // Closes the notification for [key], or every notification when no key is given.
  function closeDesktopNotice(key) {
    const plain = key === undefined ? Array.from(appState.desktopNotices.keys()) : [key];
    plain.forEach((one) => {
      const notice = appState.desktopNotices.get(one);
      if (!notice) return;
      appState.desktopNotices.delete(one);
      notice.close();
    });
    if (appState.swReg) {
      appState.swReg
        .getNotifications(key === undefined ? {} : { tag: key })
        .then((list) => list.forEach((notice) => notice.close()))
        .catch(() => {});
    }
  }

  // A banner goes away on its own once the phone (or this page) handled the reminder.
  function pruneDueBanners() {
    elements.alertStack.querySelectorAll(".alert-banner").forEach((banner) => {
      if (banner.dataset.key === DIGEST_KEY) {
        if (overdueBacklog().length === 0) dismissBanner(banner);
        return;
      }
      const note = appState.reminderNotes.find((candidate) => candidate.id === Number(banner.dataset.noteId));
      const stillDue = note && !note.completedAt && remindersOf(note).some((reminder) => alertKey(note, reminder) === banner.dataset.key);
      if (!stillDue) dismissBanner(banner);
    });
  }

  function updateTitleFlash() {
    const count = elements.alertStack.childElementCount;
    clearInterval(appState.flashTimer);
    appState.flashTimer = null;
    document.title = BASE_TITLE;
    if (count === 0 || !document.hidden) return;
    let alternate = false;
    appState.flashTimer = setInterval(() => {
      alternate = !alternate;
      document.title = alternate ? `(${count}) Reminder due` : BASE_TITLE;
    }, 1000);
  }

  function unlockAudio() {
    if (!appState.audioCtx && window.AudioContext) {
      try {
        appState.audioCtx = new AudioContext();
      } catch (_) {}
    }
    if (appState.audioCtx && appState.audioCtx.state === "suspended") appState.audioCtx.resume();
  }

  function playChime() {
    const ctx = appState.audioCtx;
    if (!ctx || ctx.state !== "running") return; // browsers need one click on the page first
    [0, 0.28].forEach((offset) => {
      const start = ctx.currentTime + offset;
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = "sine";
      osc.frequency.value = 880;
      gain.gain.setValueAtTime(0.0001, start);
      gain.gain.exponentialRampToValueAtTime(0.2, start + 0.02);
      gain.gain.exponentialRampToValueAtTime(0.0001, start + 0.22);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(start);
      osc.stop(start + 0.25);
    });
  }

  function startDueAlerts() {
    clearInterval(appState.alertTimer);
    appState.alertTimer = setInterval(checkDueReminders, ALERT_CHECK_MS);
  }

  function stopDueAlerts() {
    clearInterval(appState.alertTimer);
    appState.alertTimer = null;
    elements.alertStack.innerHTML = "";
    closeDesktopNotice();
    appState.reminderNotes = [];
    updateTitleFlash();
  }

  // ---------------------------------------------------------------------------------------------
  // Segmented controls: a thumb that slides to the active button (All | Notes | Lists, sun | moon)
  // ---------------------------------------------------------------------------------------------

  function initSlidingSegments() {
    document.querySelectorAll(".segmented-group").forEach((group) => {
      group.prepend(node("span", "seg-thumb"));
      const place = () => {
        const active = group.querySelector(".seg-btn.active");
        if (!active || !active.offsetWidth) return; // not laid out yet (signed-out page); the resize observer retries
        group.style.setProperty("--thumb-x", `${active.offsetLeft}px`);
        group.style.setProperty("--thumb-w", `${active.offsetWidth}px`);
        // Animate only from the second placement on, so the thumb doesn't fly in from the corner at load.
        if (!group.classList.contains("ready")) requestAnimationFrame(() => group.classList.add("ready"));
      };
      new MutationObserver(place).observe(group, { attributes: true, subtree: true, attributeFilter: ["class"] });
      new ResizeObserver(place).observe(group);
      place();
    });
  }

  // ---------------------------------------------------------------------------------------------
  // Due-reminder banners start just below the top bar, so +Note / +List (and the bulk bar) stay usable
  // ---------------------------------------------------------------------------------------------

  function initAlertPlacement() {
    const place = () => {
      // The bar is sticky, so its bottom edge is where banners start. Before it sticks (narrow layout, page not
      // scrolled yet) it sits lower, which getBoundingClientRect reports too.
      const bottom = Math.max(0, elements.topbar.getBoundingClientRect().bottom);
      elements.alertStack.style.setProperty("--alert-top", `${Math.round(bottom) + 12}px`);
    };
    window.addEventListener("scroll", place, { passive: true });
    window.addEventListener("resize", place);
    new ResizeObserver(place).observe(elements.topbar);
    place();
  }

  // ---------------------------------------------------------------------------------------------
  // Rich paste: formatted text from a browser / docs / GitHub arrives as Markdown, like on the phone
  // ---------------------------------------------------------------------------------------------

  // Inside a ``` block or `inline code` pasted text stays as typed, same rule as the phone's editor.
  function isInsideCode(text, position) {
    const before = text.slice(0, position);
    const fenceCount = before.split("\n").filter((line) => /^\s*```\s*$/.test(line)).length;
    if (fenceCount % 2 === 1) return true;
    const lineSoFar = before.slice(before.lastIndexOf("\n") + 1);
    return (lineSoFar.match(/`/g) || []).length % 2 === 1;
  }

  function insertIntoEditorBody(text, start, end) {
    if (appState.editorMode === "live") {
      liveEditor.replaceRange(start, end, text);
      return;
    }
    const field = elements.editorBody;
    field.focus();
    field.setSelectionRange(start, end);
    // execCommand keeps the browser's own Ctrl+Z history; setRangeText is the fallback.
    const done = document.execCommand && (text === "" ? start === end || document.execCommand("delete") : document.execCommand("insertText", false, text));
    if (!done) field.setRangeText(text, start, end, "end");
  }

  // --- Formatting toolbar: the phone's buttons, in the phone's order, with its own icons. The logic
  //     lives in mdformat.js (plain functions: text + selection in, text + selection out).

  // [command, glyph, name, shortcut]. A lower-case glyph is a Material Symbols icon name; the rest is text.
  const FORMAT_TOOLS = [
    ["undo", "undo", "Undo", "Ctrl+Z"],
    ["redo", "redo", "Redo", "Ctrl+Y"],
    ["bold", "format_bold", "Bold", "Ctrl+B"],
    ["italic", "format_italic", "Italic", "Ctrl+I"],
    ["underline", "format_underlined", "Underline", "Ctrl+U"],
    ["strike", "format_strikethrough", "Strikethrough"],
    ["h1", "H1", "Heading 1"],
    ["h2", "H2", "Heading 2"],
    ["h3", "H3", "Heading 3"],
    ["bullet", "format_list_bulleted", "Bulleted list"],
    ["number", "format_list_numbered", "Numbered list"],
    ["task", "checklist", "Checklist"],
    ["quote", "format_quote", "Quote"],
    ["code", "code", "Inline code"],
    ["codeblock", "```", "Code block"],
    ["link", "add_link", "Link", "Ctrl+K"],
    ["date", "calendar_month", "Insert date"],
  ];

  function buildFormatBar() {
    FORMAT_TOOLS.forEach(([command, glyph, name, shortcut]) => {
      const button = node("button", "fmt-btn", glyph);
      button.type = "button";
      button.dataset.fmt = command;
      button.title = shortcut ? `${name} (${shortcut})` : name;
      button.setAttribute("aria-label", name);
      if (/^[a-z_]+$/.test(glyph)) button.classList.add("symbol");
      else if (glyph === "```") button.classList.add("mono");
      elements.formatBar.appendChild(button);
    });
    // Parked right under the date button so the browser's calendar opens next to it.
    elements.formatDate = node("input", "fmt-date-input");
    elements.formatDate.type = "date";
    elements.formatDate.tabIndex = -1;
    elements.formatDate.setAttribute("aria-hidden", "true");
    elements.formatBar.appendChild(elements.formatDate);
  }

  function editorTextState() {
    if (appState.editorMode === "live") return liveEditor.getState();
    const field = elements.editorBody;
    return { text: field.value, start: field.selectionStart, end: field.selectionEnd };
  }

  // Applies a result. The live editor takes the whole state; the raw text box gets only the part of the
  // text that changed, through the browser's own editing pipeline, so Ctrl+Z still undoes a formatting
  // step and the scroll position stays put.
  function writeFormatted(result) {
    if (!result) return;
    if (appState.editorMode === "live") {
      liveEditor.applyState(result);
      queueFormatSync();
      return;
    }
    const field = elements.editorBody;
    const before = field.value;
    const after = result.text;
    const limit = Math.min(before.length, after.length);
    let head = 0;
    while (head < limit && before[head] === after[head]) head++;
    let tail = 0;
    while (tail < limit - head && before[before.length - 1 - tail] === after[after.length - 1 - tail]) tail++;
    if (head + tail < Math.max(before.length, after.length)) {
      insertIntoEditorBody(after.slice(head, after.length - tail), head, before.length - tail);
    }
    field.focus();
    field.setSelectionRange(result.start, result.end);
    queueFormatSync();
  }

  function insertDateChip(iso) {
    const [year, month, day] = iso.split("-").map(Number);
    const label = new Date(year, month - 1, day).toLocaleDateString(undefined, { year: "numeric", month: "numeric", day: "numeric" });
    writeFormatted(MDFormat.apply("date", editorTextState(), { iso, label }));
  }

  function runFormat(command) {
    const live = appState.editorMode === "live";
    if (live) liveEditor.focus();
    else elements.editorBody.focus();
    if (command === "undo" || command === "redo") {
      if (live) liveEditor[command]();
      else document.execCommand(command);
      queueFormatSync();
      return;
    }
    const state = editorTextState();
    if (command === "link") {
      const existing = MDFormat.linkAt(state);
      const url = window.prompt("Link address", existing ? existing.url : "https://");
      if (url && url.trim()) writeFormatted(MDFormat.apply("link", state, { url }));
      return;
    }
    if (command === "date") {
      const picker = elements.formatDate;
      const existing = MDFormat.dateAt(state);
      picker.value = existing ? existing.iso : "";
      picker.style.left = `${elements.formatBar.querySelector('[data-fmt="date"]').offsetLeft}px`;
      try {
        picker.showPicker();
      } catch (error) {
        const typed = window.prompt("Date (YYYY-MM-DD)", picker.value);
        if (typed && /^\d{4}-\d{2}-\d{2}$/.test(typed.trim())) insertDateChip(typed.trim());
      }
      return;
    }
    writeFormatted(MDFormat.apply(command, state));
  }

  let liveEditor = null; // the live-preview editor (liveedit.js), created in wireEvents()

  // Lights up the buttons that apply at the caret (bold inside bold text, "H2" on an H2 line, ...).
  let formatSyncQueued = false;
  function queueFormatSync() {
    if (formatSyncQueued) return;
    formatSyncQueued = true;
    requestAnimationFrame(() => {
      formatSyncQueued = false;
      if (elements.editorBackdrop.classList.contains("hidden") || elements.noteBodyWrap.classList.contains("hidden")) return;
      const on = MDFormat.active(editorTextState());
      elements.formatBar.querySelectorAll(".fmt-btn").forEach((button) => {
        const lit = Boolean(on[button.dataset.fmt]);
        button.classList.toggle("active", lit);
        button.setAttribute("aria-pressed", String(lit));
      });
    });
  }

  function wireFormatBar() {
    buildFormatBar();
    // Keep the text box focused (and its selection) while a button is pressed.
    elements.formatBar.addEventListener("mousedown", (event) => {
      if (event.target.closest(".fmt-btn")) event.preventDefault();
    });
    elements.formatBar.addEventListener("click", (event) => {
      const button = event.target.closest(".fmt-btn");
      if (button) runFormat(button.dataset.fmt);
    });
    elements.formatDate.addEventListener("change", () => {
      if (elements.formatDate.value) insertDateChip(elements.formatDate.value);
    });
    // Both editing surfaces (live preview, raw Markdown) feed the toolbar state and take its shortcuts.
    [elements.editorBody, elements.liveEditor].forEach((surface) => {
      ["input", "keyup", "mouseup", "focus", "select"].forEach((name) => surface.addEventListener(name, queueFormatSync));
      surface.addEventListener("keydown", (event) => {
        if (!(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey) return;
        const command = { b: "bold", i: "italic", u: "underline", k: "link" }[event.key.toLowerCase()];
        if (!command) return;
        event.preventDefault();
        runFormat(command);
      });
    });
  }

  function handleEditorPaste(event) {
    const clipboard = event.clipboardData;
    const html = clipboard ? clipboard.getData("text/html") : "";
    // The clipboard is only readable during this event, so take everything we need before awaiting.
    const plain = clipboard ? clipboard.getData("text/plain") : "";
    const { text: value, start, end } = editorTextState();
    if (!html || isInsideCode(value, start)) {
      // Nothing rich to convert. The raw text box pastes natively; the live editor must never receive
      // HTML (it keeps one line element per Markdown line), so it gets the plain text.
      if (appState.editorMode === "live") {
        event.preventDefault();
        if (plain) liveEditor.replaceRange(start, end, plain);
      }
      return;
    }
    event.preventDefault();
    apiFetch("/api/convert/html", { method: "POST", body: JSON.stringify({ html }) })
      .then((result) => (result && result.markdown && result.markdown.trim() ? result.markdown : plain))
      .catch(() => plain) // any failure still pastes what the browser would have
      .then((text) => insertIntoEditorBody(text, start, end));
  }

  // ---------------------------------------------------------------------------------------------
  // Wiring
  // ---------------------------------------------------------------------------------------------

  function wireEvents() {
    elements.authForm.addEventListener("submit", (event) => {
      event.preventDefault();
      unlockAudio();
      submitPin(elements.pinInput.value.replace(/\s+/g, ""));
    });

    elements.authQrRefresh.addEventListener("click", () => startQrPairing());
    // A code that expired in a background tab is renewed when the tab comes back.
    document.addEventListener("visibilitychange", () => {
      if (!document.hidden && qrPairing.refreshWhenVisible) startQrPairing();
    });

    elements.navItems.forEach((btn) => {
      btn.addEventListener("click", () => {
        setShelf(btn.dataset.shelf);
        loadNotes();
      });
    });

    elements.searchInput.addEventListener("input", () => {
      appState.searchQuery = elements.searchInput.value;
      clearTimeout(appState.searchTimer);
      appState.searchTimer = setTimeout(loadNotes, 180);
    });

    elements.notifyBtn.addEventListener("click", enableDesktopNotifications);
    elements.newNoteBtn.addEventListener("click", () => openEditor(null, "NOTE"));
    elements.newListBtn.addEventListener("click", () => openEditor(null, "LIST"));

    elements.typeFilterBtns.forEach((btn) => {
      btn.addEventListener("click", () => {
        appState.typeFilter = btn.dataset.type;
        saveViewPrefs();
        syncToolbarUi();
        renderNotes();
      });
    });

    function wireToolbarDropdown(triggerBtn, valueElement, menuElement, onSelect) {
      const optionButtons = Array.from(menuElement.querySelectorAll(".dropdown-option"));
      const openMenu = (focusFirstOrSelected) => {
        closeToolbarDropdowns(false);
        menuElement.classList.remove("hidden");
        triggerBtn.setAttribute("aria-expanded", "true");
        refreshMenuGlassMap(menuElement);
        if (focusFirstOrSelected) {
          const selectedOption = optionButtons.find((optionBtn) => optionBtn.getAttribute("aria-selected") === "true") || optionButtons[0];
          if (selectedOption) selectedOption.focus();
        }
      };

      triggerBtn.addEventListener("click", (event) => {
        event.stopPropagation();
        if (menuElement.classList.contains("hidden")) {
          openMenu(false);
        } else {
          closeToolbarDropdowns(false);
        }
      });

      triggerBtn.addEventListener("keydown", (event) => {
        if (event.key === "ArrowDown" || event.key === "ArrowUp" || event.key === "Enter" || event.key === " ") {
          event.preventDefault();
          openMenu(true);
        }
      });

      menuElement.addEventListener("click", (event) => {
        const optionBtn = event.target.closest(".dropdown-option");
        if (!optionBtn) return;
        const chosenValue = optionBtn.dataset.value;
        setDropdownValue(valueElement, menuElement, chosenValue);
        closeToolbarDropdowns(true);
        onSelect(chosenValue);
      });

      menuElement.addEventListener("keydown", (event) => {
        const currentIndex = optionButtons.indexOf(document.activeElement);
        if (event.key === "ArrowDown") {
          event.preventDefault();
          optionButtons[(currentIndex + 1 + optionButtons.length) % optionButtons.length].focus();
        } else if (event.key === "ArrowUp") {
          event.preventDefault();
          optionButtons[(currentIndex - 1 + optionButtons.length) % optionButtons.length].focus();
        } else if (event.key === "Home") {
          event.preventDefault();
          optionButtons[0].focus();
        } else if (event.key === "End") {
          event.preventDefault();
          optionButtons[optionButtons.length - 1].focus();
        } else if (event.key === "Tab") {
          closeToolbarDropdowns(false);
        }
      });
    }

    wireToolbarDropdown(elements.groupByBtn, elements.groupByValue, elements.groupByMenu, (chosenValue) => {
      appState.groupBy = chosenValue;
      saveViewPrefs();
      loadNotes();
    });

    wireToolbarDropdown(elements.sortByBtn, elements.sortByValue, elements.sortByMenu, (chosenValue) => {
      appState.sortKey = chosenValue;
      saveViewPrefs();
      loadNotes();
    });

    document.addEventListener("click", (event) => {
      if (!event.target.closest(".dropdown-wrap")) closeToolbarDropdowns(false);
    });

    elements.sortDirBtn.addEventListener("click", () => {
      appState.sortDir = appState.sortDir === "DESC" ? "ASC" : "DESC";
      saveViewPrefs();
      syncToolbarUi();
      loadNotes();
    });

    elements.filterItems.forEach((item) => {
      item.addEventListener("click", () => {
        const key = NOTE_FILTERS[item.dataset.filter][0];
        appState[key] = !appState[key];
        saveViewPrefs();
        syncToolbarUi();
        renderNotes();
      });
    });

    elements.clearFiltersBtn.addEventListener("click", clearAllFilters);

    elements.emptyTrashBtn.addEventListener("click", async () => {
      if (!confirm("Permanently delete all notes in Trash?")) return;
      if (await guarded(() => postJson("/api/trash/empty", {}))) {
        showToast("Trash emptied");
        loadNotes();
      }
    });

    elements.bulkSelectAllBtn.addEventListener("click", selectAllVisible);
    elements.bulkClearBtn.addEventListener("click", clearSelection);

    elements.themeSwitch.addEventListener("click", (event) => {
      const choice = event.target.closest("[data-theme-choice]");
      if (!choice) return;
      localStorage.setItem(THEME_KEY, choice.dataset.themeChoice);
      applySavedTheme();
    });
    // Until you pick explicitly, the page follows the OS and the switch should follow along.
    if (window.matchMedia) {
      window.matchMedia("(prefers-color-scheme: dark)").addEventListener("change", applySavedTheme);
    }

    elements.signOutBtn.addEventListener("click", signOut);

    // Editor
    wireEditorOptions();
    elements.editorPinBtn.addEventListener("click", () => {
      appState.editorPinned = !appState.editorPinned;
      syncEditorHeaderButtons();
    });
    elements.editorStarBtn.addEventListener("click", () => {
      appState.editorStarred = !appState.editorStarred;
      syncEditorHeaderButtons();
    });
    liveEditor = LiveEdit.create(elements.liveEditor, {
      placeholder: elements.liveEditor.dataset.placeholder,
      // The raw text box mirrors the live text, so saving / dirty-checking only ever read the text box.
      onChange: (text) => {
        elements.editorBody.value = text;
      },
      onSelect: queueFormatSync,
    });
    elements.editorBody.addEventListener("paste", handleEditorPaste);
    elements.liveEditor.addEventListener("paste", handleEditorPaste);
    wireFormatBar();
    elements.mdLiveTab.addEventListener("click", () => setMarkdownTab("live"));
    elements.mdSourceTab.addEventListener("click", () => setMarkdownTab("source"));
    elements.addChecklistItemBtn.addEventListener("click", () => {
      if (appState.editorItems.length >= MAX_CHECKLIST_ITEMS) {
        showToast(`Checklist limit reached (max ${MAX_CHECKLIST_ITEMS} items)`);
        return;
      }
      // A new item is unticked, so it goes at the end of the to-do part (above the completed ones).
      const insertAt = orderChecklist(appState.editorItems).active.length;
      appState.editorItems.splice(insertAt, 0, blankItem());
      renderEditorChecklist();
      focusChecklistInput(insertAt);
    });
    elements.checkAllBtn.addEventListener("click", () => setAllEditorItemsChecked(true));
    elements.uncheckAllBtn.addEventListener("click", () => setAllEditorItemsChecked(false));
    elements.addReminderBtn.addEventListener("click", () => {
      if (appState.editorReminders.length >= MAX_REMINDERS) return;
      const nextHour = Math.ceil((Date.now() + 60000) / 3600000) * 3600000;
      appState.editorReminders.push({ reminderAt: nextHour });
      renderEditorReminders();
    });
    elements.editorTags.addEventListener("input", renderEditorTagSuggestions);
    elements.editorCloseBtn.addEventListener("click", requestCloseEditor);
    elements.editorSaveBtn.addEventListener("click", saveEditor);
    elements.attachFileBtn.addEventListener("click", () => elements.attachFileInput.click());
    elements.attachFileInput.addEventListener("change", () => {
      const picked = Array.from(elements.attachFileInput.files);
      elements.attachFileInput.value = ""; // so picking the same file again still counts
      addAttachmentFiles(picked);
    });
    [elements.viewerHero, elements.editorHero].forEach((img) => watchHero(img.parentElement, heroObserver));
    elements.markdownFileInput.addEventListener("change", () => {
      const picked = elements.markdownFileInput.files[0];
      elements.markdownFileInput.value = "";
      const onRead = markdownPicked;
      markdownPicked = null;
      if (picked && onRead) readMarkdownFile(picked, onRead);
    });
    elements.heroFileInput.addEventListener("change", () => {
      const picked = elements.heroFileInput.files[0];
      elements.heroFileInput.value = "";
      const onPicked = heroPicked;
      heroPicked = null;
      if (picked && onPicked) onPicked(picked);
    });
    // The picture, full size. In the editor Replace and Delete only queue the change for Save.
    elements.editorHeroBtn.addEventListener("click", () => {
      photo.open(elements.editorHero.getAttribute("src"), { replace: () => pickHeroFile(setHeroFile), remove: removeHeroFile });
    });
    elements.editorBackdrop.addEventListener("click", (event) => {
      if (event.target === elements.editorBackdrop) requestCloseEditor();
    });

    // Viewer
    elements.viewerCloseBtn.addEventListener("click", closeViewer);
    wireViewer();
    elements.viewerBackdrop.addEventListener("click", (event) => {
      if (event.target === elements.viewerBackdrop) closeViewer();
    });
    elements.viewerHeroBtn.addEventListener("click", () => {
      const note = findNote(appState.viewingNoteId);
      if (!note || !note.hasPicture) return;
      // Archived and trashed notes can't be changed, so they only get the picture.
      const change = {
        replace: () => pickHeroFile((file) => replaceViewerHero(note.id, file)),
        remove: () => deleteViewerHero(note.id),
      };
      photo.open(note.heroUrl, isReadOnly(note) ? null : change);
    });
    elements.viewerMarkdown.addEventListener("change", (event) => {
      const box = event.target.closest("input[data-md-line]");
      const note = findNote(appState.viewingNoteId);
      if (box && note) toggleBodyTask(note, Number(box.dataset.mdLine));
    });

    document.addEventListener("pointerdown", unlockAudio, { passive: true });
    document.addEventListener("visibilitychange", updateTitleFlash);

    document.addEventListener("keydown", (event) => {
      const hasModifier = event.ctrlKey || event.metaKey || event.altKey;
      if (about.isOpen() || photo.isOpen()) return; // their own handlers take Escape and Tab; no shortcut should fire behind them
      if (!elements.editorBackdrop.classList.contains("hidden")) {
        // Escape belongs to an open dropdown first (it closes the list, not the whole editor).
        const inDropdown = event.target.closest && event.target.closest("select");
        if (event.key === "Escape" && !inDropdown) {
          if (!elements.editorMenu.classList.contains("hidden")) closeEditorMenu();
          else if (appState.editorSheet) closeEditorSheet(false);
          else requestCloseEditor();
        }
        if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "s") {
          event.preventDefault();
          saveEditor();
        }
        return;
      }
      if (!elements.viewerBackdrop.classList.contains("hidden")) {
        if (event.key === "Escape") {
          if (!elements.viewerMenu.classList.contains("hidden")) closeViewerMenu();
          else if (viewerSheetOpen()) closeViewerSheet();
          else closeViewer();
        }
        if (!hasModifier && event.key.toLowerCase() === "e") {
          const note = findNote(appState.viewingNoteId);
          if (note) openEditor(note);
        }
        return;
      }
      if (!appState.token) return;
      const tag = document.activeElement && document.activeElement.tagName;
      if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;
      if (event.key === "Escape") {
        if (closeToolbarDropdowns(true)) return;
        if (appState.selected.size > 0) clearSelection();
      } else if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "a") {
        event.preventDefault();
        selectAllVisible();
      } else if (hasModifier) {
        return; // leave browser shortcuts such as Ctrl+N / Ctrl+L alone
      } else if (event.key === "/") {
        event.preventDefault();
        elements.searchInput.focus();
      } else if (event.key.toLowerCase() === "n") {
        event.preventDefault();
        openEditor(null, "NOTE");
      } else if (event.key.toLowerCase() === "l") {
        event.preventDefault();
        openEditor(null, "LIST");
      }
    });
  }

  function enterApp() {
    stopQrPairing();
    securityHelp.close(); // signing in by QR can happen while the help is open
    about.close(); // ...or the About window
    elements.authScreen.classList.add("hidden");
    elements.appShell.classList.remove("hidden");
    appState.digestPending = true; // opening the page says what is already overdue
    connectWebSocket();
    loadNotes();
    startDueAlerts();
    updateNotifyButton();
    registerNotificationWorker();
    about.load();
    openFromAddress();
  }

  // A click on a notification, or its button, with no tab open starts the page at `#note=ID` or `#overdue` (see sw.js).
  // Like the pairing PIN, it's in the fragment, which never reaches the server, and it is used once.
  function openFromAddress() {
    const note = /^#note=(\d+)$/.exec(location.hash);
    if (!note && location.hash !== "#overdue") return;
    history.replaceState(null, "", location.pathname + location.search);
    if (note) {
      openNoteFromAlert(Number(note[1]));
    } else {
      showOverdue();
    }
  }

  // The service worker, when a tab is open, hands a notification click or custom action to it.
  if ("serviceWorker" in navigator) {
    navigator.serviceWorker.onmessage = (event) => {
      const message = event.data || {};
      if (message.type === "open" && message.key) openFromNotice(message.key, message.noteId);
      if (message.type === "custom-action" && message.customAction) runDesktopCustomAction(message.customAction);
    };
  }

  // The login screen's footer says what the connection is (HTTPS: Settings -> Device pairing -> Secure connection).
  const about = initAbout();

  // A cover picture at full size, over the viewer or the editor. `change` ({ replace, remove }) adds the Replace and
  // Delete buttons and says what each does; without it the picture is just shown.
  function initPhoto() {
    const image = $("photo-image");
    let change = null;
    const dialog = createDialog($("photo-backdrop"), $("photo-close"), { onClose: () => image.removeAttribute("src") });

    // The buttons close the window first, so the file chooser and any confirmation open over the page, not over the picture.
    function onButton(action) {
      const current = change;
      dialog.close();
      if (current) current[action]();
    }
    $("photo-replace-btn").addEventListener("click", () => onButton("replace"));
    $("photo-delete-btn").addEventListener("click", () => onButton("remove"));

    function open(src, actions) {
      hideToast(); // it would sit on top of the buttons (the toast is above every window)
      change = actions;
      image.src = src;
      $("photo-actions").classList.toggle("hidden", !actions);
      dialog.open();
    }
    return { open, close: dialog.close, isOpen: dialog.isOpen };
  }
  const photo = initPhoto();

  const securityHelp = initSecurityHelp(() => ({
    secure: location.protocol === "https:",
    platform: detectPlatform(navigator.userAgent, navigator.maxTouchPoints),
  }));

  applySavedTheme();
  wireEvents();
  initSlidingSegments();
  initAlertPlacement();
  initLiquidGlass();
  const pinFromAddress = takePinFromAddress();
  if (appState.token) {
    enterApp();
  } else {
    elements.authScreen.classList.remove("hidden");
    elements.pinInput.focus();
    if (location.hash === SECURITY_HELP_HASH) securityHelp.open(); // a link straight to the help
    // Arrived from the phone's QR code: sign in with the PIN it carried. If that fails (already used), offer the rest.
    if (pinFromAddress) {
      submitPin(pinFromAddress).then((signedIn) => {
        if (!signedIn) startQrPairing();
      });
    } else {
      startQrPairing();
    }
  }
})();
