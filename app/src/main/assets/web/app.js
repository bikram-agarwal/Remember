(() => {
  const TOKEN_KEY = "remember_companion_token";
  const THEME_KEY = "remember_companion_theme";

  // Matches Remember's card tint palette (light & dark).
  const NOTE_COLORS_LIGHT = [
    "var(--surface)",
    "#fde7e9",
    "#fce8d5",
    "#fbf4cc",
    "#e1f3e3",
    "#dcf2f1",
    "#ddebf9",
    "#e7e3fa",
    "#f7e1f1",
    "#eee4dc",
  ];
  const NOTE_COLORS_DARK = [
    "var(--surface)",
    "#3d2327",
    "#3d2d20",
    "#39341d",
    "#203525",
    "#1e3535",
    "#212f40",
    "#2d2740",
    "#3b2436",
    "#332a24",
  ];

  const appState = {
    token: localStorage.getItem(TOKEN_KEY) || "",
    shelf: "active", // active | starred | reminders | archived | trashed
    selectedTag: "",
    searchQuery: "",
    notes: [],
    sections: [],
    tags: [],
    ws: null,
    wsReconnectDelay: 1000,
    wsReconnectTimer: null,
    searchTimer: null,
    toastTimer: null,
    editingNote: null,
    editorKind: "NOTE",
    editorColorIndex: 0,
    editorPinned: false,
    editorStarred: false,
    editorItems: [],
  };

  const elements = {
    authScreen: document.getElementById("auth-screen"),
    authForm: document.getElementById("auth-form"),
    pinInput: document.getElementById("pin-input"),
    authError: document.getElementById("auth-error"),
    appShell: document.getElementById("app-shell"),
    connectionStatus: document.getElementById("connection-status"),
    navItems: Array.from(document.querySelectorAll(".nav-item")),
    tagList: document.getElementById("tag-list"),
    searchInput: document.getElementById("search-input"),
    newNoteBtn: document.getElementById("new-note-btn"),
    newListBtn: document.getElementById("new-list-btn"),
    emptyTrashBtn: document.getElementById("empty-trash-btn"),
    notesContainer: document.getElementById("notes-container"),
    themeToggleBtn: document.getElementById("theme-toggle-btn"),
    signOutBtn: document.getElementById("sign-out-btn"),
    editorBackdrop: document.getElementById("editor-backdrop"),
    kindNoteBtn: document.getElementById("kind-note-btn"),
    kindListBtn: document.getElementById("kind-list-btn"),
    editorPinBtn: document.getElementById("editor-pin-btn"),
    editorStarBtn: document.getElementById("editor-star-btn"),
    editorCloseBtn: document.getElementById("editor-close-btn"),
    editorTitle: document.getElementById("editor-title"),
    noteBodyWrap: document.getElementById("note-body-wrap"),
    mdWriteTab: document.getElementById("md-write-tab"),
    mdPreviewTab: document.getElementById("md-preview-tab"),
    editorBody: document.getElementById("editor-body"),
    editorPreview: document.getElementById("editor-preview"),
    listItemsWrap: document.getElementById("list-items-wrap"),
    editorChecklist: document.getElementById("editor-checklist"),
    addChecklistItemBtn: document.getElementById("add-checklist-item-btn"),
    editorReminder: document.getElementById("editor-reminder"),
    clearReminderBtn: document.getElementById("clear-reminder-btn"),
    editorImportance: document.getElementById("editor-importance"),
    editorTags: document.getElementById("editor-tags"),
    colorPicker: document.getElementById("color-picker"),
    editorAttachmentsWrap: document.getElementById("editor-attachments-wrap"),
    editorAttachments: document.getElementById("editor-attachments"),
    editorArchiveBtn: document.getElementById("editor-archive-btn"),
    editorTrashBtn: document.getElementById("editor-trash-btn"),
    editorRestoreBtn: document.getElementById("editor-restore-btn"),
    editorDeleteBtn: document.getElementById("editor-delete-btn"),
    editorCancelBtn: document.getElementById("editor-cancel-btn"),
    editorSaveBtn: document.getElementById("editor-save-btn"),
    toast: document.getElementById("toast"),
  };

  function applySavedTheme() {
    const saved = localStorage.getItem(THEME_KEY);
    if (saved === "dark" || saved === "light") {
      document.documentElement.setAttribute("data-theme", saved);
    } else {
      document.documentElement.removeAttribute("data-theme");
    }
  }

  function isDarkMode() {
    const explicit = document.documentElement.getAttribute("data-theme");
    if (explicit === "dark") return true;
    if (explicit === "light") return false;
    return window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
  }

  function cardColorForIndex(index) {
    const palette = isDarkMode() ? NOTE_COLORS_DARK : NOTE_COLORS_LIGHT;
    return palette[index % palette.length] || palette[0];
  }

  function showToast(message) {
    elements.toast.textContent = message;
    elements.toast.classList.remove("hidden");
    clearTimeout(appState.toastTimer);
    appState.toastTimer = setTimeout(() => {
      elements.toast.classList.add("hidden");
    }, 2600);
  }

  function setConnectionStatus(state, label) {
    elements.connectionStatus.className = `status-pill status-${state}`;
    elements.connectionStatus.querySelector(".status-text").textContent = label;
  }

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
      throw new Error(message);
    }
    return response.json();
  }

  function handleUnauthorized() {
    appState.token = "";
    localStorage.removeItem(TOKEN_KEY);
    closeWebSocket();
    elements.appShell.classList.add("hidden");
    elements.authScreen.classList.remove("hidden");
    elements.pinInput.focus();
  }

  function closeWebSocket() {
    clearTimeout(appState.wsReconnectTimer);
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
    const proto = location.protocol === "https:" ? "wss:" : "ws:";
    const wsUrl = `${proto}//${location.host}/ws?token=${encodeURIComponent(appState.token)}`;
    const socket = new WebSocket(wsUrl);
    appState.ws = socket;

    socket.onopen = () => {
      appState.wsReconnectDelay = 1000;
      setConnectionStatus("online", "Live on Wi-Fi");
    };

    socket.onmessage = (event) => {
      try {
        const payload = JSON.parse(event.data);
        if (payload.type === "notes_changed") {
          loadNotes();
        }
      } catch (_) {}
    };

    socket.onclose = () => {
      setConnectionStatus("offline", "Reconnecting…");
      appState.wsReconnectTimer = setTimeout(() => {
        appState.wsReconnectDelay = Math.min(appState.wsReconnectDelay * 1.6, 10000);
        connectWebSocket();
      }, appState.wsReconnectDelay);
    };
  }

  function backendShelfForUiShelf(uiShelf) {
    if (uiShelf === "archived") return "archived";
    if (uiShelf === "trashed") return "trashed";
    return "active";
  }

  async function loadNotes() {
    if (!appState.token) return;
    const shelf = backendShelfForUiShelf(appState.shelf);
    const params = new URLSearchParams({ shelf });
    if (appState.searchQuery.trim()) {
      params.set("q", appState.searchQuery.trim());
    }
    try {
      const data = await apiFetch(`/api/notes?${params.toString()}`);
      appState.notes = data.notes || [];
      appState.sections = data.sections || [];
      appState.tags = data.tags || [];
      renderTags();
      renderNotes();
    } catch (err) {
      if (err.message !== "Unauthorized") {
        showToast(err.message);
      }
    }
  }

  function filteredNotes() {
    return appState.notes.filter((note) => {
      if (appState.shelf === "starred" && !note.starred) return false;
      if (appState.shelf === "reminders" && !note.reminderAt) return false;
      if (appState.selectedTag && !(note.tags || []).includes(appState.selectedTag)) return false;
      return true;
    });
  }

  function renderTags() {
    elements.tagList.innerHTML = "";
    if (!appState.tags.length) {
      const empty = document.createElement("span");
      empty.className = "badge";
      empty.textContent = "No tags yet";
      elements.tagList.appendChild(empty);
      return;
    }
    appState.tags.forEach((tag) => {
      const chip = document.createElement("button");
      chip.type = "button";
      chip.className = `tag-chip${appState.selectedTag === tag ? " active" : ""}`;
      chip.textContent = `#${tag}`;
      chip.addEventListener("click", () => {
        appState.selectedTag = appState.selectedTag === tag ? "" : tag;
        renderTags();
        renderNotes();
      });
      elements.tagList.appendChild(chip);
    });
  }

  function renderNotes() {
    const notes = filteredNotes();
    elements.emptyTrashBtn.classList.toggle("hidden", appState.shelf !== "trashed" || notes.length === 0);
    elements.notesContainer.innerHTML = "";

    if (!notes.length) {
      const empty = document.createElement("div");
      empty.className = "empty-state";
      empty.innerHTML = `<h2>Nothing here</h2><p>Press <strong>N</strong> for a new note or <strong>L</strong> for a checklist.</p>`;
      elements.notesContainer.appendChild(empty);
      return;
    }

    if (appState.shelf === "archived" || appState.shelf === "trashed") {
      appendNoteGroup(appState.shelf === "archived" ? "Archived" : "Trash", notes);
      return;
    }

    if (appState.sections && appState.sections.length > 0) {
      const visibleById = new Map(notes.map((note) => [note.id, note]));
      let renderedAny = false;
      appState.sections.forEach((section) => {
        const sectionNotes = (section.noteIds || [])
          .map((id) => visibleById.get(id))
          .filter(Boolean);
        if (sectionNotes.length > 0) {
          appendNoteGroup(section.label || "", sectionNotes);
          renderedAny = true;
        }
      });
      if (renderedAny) return;
    }

    const pinned = notes.filter((note) => note.pinned && !note.completedAt);
    const active = notes.filter((note) => !note.pinned && !note.completedAt);
    const done = notes.filter((note) => Boolean(note.completedAt));

    if (pinned.length) appendNoteGroup("Pinned", pinned);
    if (active.length) appendNoteGroup(pinned.length || done.length ? "Notes" : "", active);
    if (done.length) appendNoteGroup("Done", done);
  }

  function appendNoteGroup(heading, notes) {
    const group = document.createElement("div");
    if (heading) {
      const label = document.createElement("div");
      label.className = "section-label";
      label.textContent = heading;
      group.appendChild(label);
    }
    const grid = document.createElement("div");
    grid.className = "notes-grid";
    notes.forEach((note) => grid.appendChild(createNoteCard(note)));
    group.appendChild(grid);
    elements.notesContainer.appendChild(group);
  }

  function createNoteCard(note) {
    const card = document.createElement("article");
    card.className = `note-card${note.completedAt ? " completed" : ""}`;
    card.style.background = cardColorForIndex(note.colorIndex || 0);
    card.addEventListener("click", () => openEditor(note));

    if (note.hasPicture) {
      const img = document.createElement("img");
      img.className = "note-hero";
      img.alt = "";
      img.loading = "lazy";
      img.src = `/api/media/hero/${note.id}?token=${encodeURIComponent(appState.token)}`;
      card.appendChild(img);
    }

    const content = document.createElement("div");
    content.className = "note-card-content";

    if (note.title) {
      const title = document.createElement("div");
      title.className = "note-title";
      title.textContent = note.title;
      content.appendChild(title);
    }

    if (note.kind === "LIST") {
      const listEl = document.createElement("div");
      listEl.className = "card-checklist";
      const previewItems = (note.items || []).slice(0, 8);
      previewItems.forEach((item) => {
        const row = document.createElement("label");
        row.className = `card-check-row${item.checked ? " checked" : ""}${item.depth > 0 ? " nested" : ""}`;
        row.addEventListener("click", (event) => event.stopPropagation());
        const checkbox = document.createElement("input");
        checkbox.type = "checkbox";
        checkbox.checked = Boolean(item.checked);
        checkbox.addEventListener("change", async () => {
          try {
            await apiFetch(`/api/notes/${note.id}/checklist/${item.id}/toggle`, { method: "POST" });
            loadNotes();
          } catch (err) {
            showToast(err.message);
          }
        });
        const textSpan = document.createElement("span");
        textSpan.textContent = item.text;
        row.appendChild(checkbox);
        row.appendChild(textSpan);
        listEl.appendChild(row);
      });
      if ((note.items || []).length > previewItems.length) {
        const more = document.createElement("div");
        more.className = "badge";
        more.textContent = `+${note.items.length - previewItems.length} more items`;
        listEl.appendChild(more);
      }
      content.appendChild(listEl);
    } else if (note.body) {
      const snippet = document.createElement("div");
      snippet.className = "note-body-snippet";
      snippet.textContent = note.body.slice(0, 320);
      content.appendChild(snippet);
    }

    const badges = document.createElement("div");
    badges.className = "note-badges";
    if (note.reminderAt) {
      const remBadge = document.createElement("span");
      const overdue = note.reminderAt < Date.now() && !note.completedAt;
      remBadge.className = `badge ${overdue ? "badge-overdue" : "badge-reminder"}`;
      remBadge.textContent = `${note.importance === "CRITICAL" ? "!! " : ""}${formatDateTime(note.reminderAt)}`;
      badges.appendChild(remBadge);
    }
    (note.tags || []).forEach((tag) => {
      const tagEl = document.createElement("span");
      tagEl.className = "badge";
      tagEl.textContent = `#${tag}`;
      badges.appendChild(tagEl);
    });
    if (badges.childElementCount > 0) {
      content.appendChild(badges);
    }
    card.appendChild(content);

    const actions = document.createElement("div");
    actions.className = "note-card-actions";
    actions.addEventListener("click", (event) => event.stopPropagation());

    if (!note.trashed && !note.archived) {
      actions.appendChild(
        makeIconAction(note.completedAt ? "\u21A9" : "\u2713", note.completedAt ? "Mark active" : "Mark done", async () => {
          await apiFetch(`/api/notes/${note.id}/complete`, {
            method: "POST",
            body: JSON.stringify({ value: !note.completedAt }),
          });
          showToast(note.completedAt ? "Moved back to active" : "Marked done");
          loadNotes();
        }),
      );
      if (note.reminderAt && !note.completedAt) {
        actions.appendChild(
          makeIconAction("\u23F0", "Snooze 15 min", async () => {
            await apiFetch(`/api/notes/${note.id}/snooze`, {
              method: "POST",
              body: JSON.stringify({ minutes: 15 }),
            });
            showToast("Snoozed 15 minutes");
            loadNotes();
          }),
        );
      }
      actions.appendChild(
        makeIconAction("\uD83D\uDCCC", note.pinned ? "Unpin" : "Pin", async () => {
          await apiFetch(`/api/notes/${note.id}/pin`, {
            method: "POST",
            body: JSON.stringify({ value: !note.pinned }),
          });
          loadNotes();
        }, note.pinned),
      );
      actions.appendChild(
        makeIconAction(note.starred ? "\u2605" : "\u2606", note.starred ? "Unstar" : "Star", async () => {
          await apiFetch(`/api/notes/${note.id}/star`, {
            method: "POST",
            body: JSON.stringify({ value: !note.starred }),
          });
          loadNotes();
        }, note.starred),
      );
      actions.appendChild(
        makeIconAction("\uD83D\uDCE6", "Archive", async () => {
          await apiFetch(`/api/notes/${note.id}/archive`, {
            method: "POST",
            body: JSON.stringify({ value: true }),
          });
          showToast("Archived");
          loadNotes();
        }),
      );
    } else if (note.archived) {
      actions.appendChild(
        makeIconAction("\u21A9", "Unarchive", async () => {
          await apiFetch(`/api/notes/${note.id}/archive`, {
            method: "POST",
            body: JSON.stringify({ value: false }),
          });
          showToast("Unarchived");
          loadNotes();
        }),
      );
    } else if (note.trashed) {
      actions.appendChild(
        makeIconAction("\u21A9", "Restore", async () => {
          await apiFetch(`/api/notes/${note.id}/trash`, {
            method: "POST",
            body: JSON.stringify({ value: false }),
          });
          showToast("Restored");
          loadNotes();
        }),
      );
      actions.appendChild(
        makeIconAction("\uD83D\uDDD1", "Delete forever", async () => {
          if (!confirm("Permanently delete this note?")) return;
          await apiFetch(`/api/notes/${note.id}`, { method: "DELETE" });
          showToast("Deleted forever");
          loadNotes();
        }),
      );
    }

    card.appendChild(actions);
    return card;
  }

  function makeIconAction(symbol, title, onClick, active = false) {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = `icon-btn${active ? " active" : ""}`;
    btn.title = title;
    btn.textContent = symbol;
    btn.addEventListener("click", async () => {
      try {
        await onClick();
      } catch (err) {
        showToast(err.message);
      }
    });
    return btn;
  }

  function openEditor(note, defaultKind = "NOTE") {
    appState.editingNote = note;
    appState.editorKind = note ? note.kind : defaultKind;
    appState.editorColorIndex = note ? note.colorIndex || 0 : 0;
    appState.editorPinned = note ? Boolean(note.pinned) : false;
    appState.editorStarred = note ? Boolean(note.starred) : false;
    appState.editorItems = note && note.items
      ? note.items.map((item) => Object.assign({}, item))
      : [{ id: 0, text: "", checked: false, depth: 0, parentId: null, sortOrder: 1 }];

    elements.editorTitle.value = note ? note.title || "" : "";
    elements.editorBody.value = note ? note.body || "" : "";
    elements.editorTags.value = note && note.tags ? note.tags.join(", ") : "";
    elements.editorImportance.value = note ? note.importance || "DEFAULT" : "DEFAULT";
    elements.editorReminder.value = note && note.reminderAt ? toDateTimeLocalValue(note.reminderAt) : "";

    syncEditorKindUi();
    syncEditorHeaderButtons();
    renderColorPicker();
    renderEditorChecklist();
    renderEditorAttachments(note);
    setMarkdownTab("write");

    const isExisting = Boolean(note);
    elements.editorArchiveBtn.classList.toggle("hidden", !isExisting || note.trashed);
    elements.editorArchiveBtn.textContent = note && note.archived ? "Unarchive" : "Archive";
    elements.editorTrashBtn.classList.toggle("hidden", !isExisting || note.trashed);
    elements.editorRestoreBtn.classList.toggle("hidden", !isExisting || !note.trashed);
    elements.editorDeleteBtn.classList.toggle("hidden", !isExisting || !note.trashed);

    elements.editorBackdrop.classList.remove("hidden");
    elements.editorTitle.focus();
  }

  function closeEditor() {
    elements.editorBackdrop.classList.add("hidden");
    appState.editingNote = null;
  }

  function syncEditorKindUi() {
    const isList = appState.editorKind === "LIST";
    elements.kindNoteBtn.classList.toggle("active", !isList);
    elements.kindListBtn.classList.toggle("active", isList);
    elements.noteBodyWrap.classList.toggle("hidden", isList);
    elements.listItemsWrap.classList.toggle("hidden", !isList);
  }

  function syncEditorHeaderButtons() {
    elements.editorPinBtn.classList.toggle("active", appState.editorPinned);
    elements.editorStarBtn.classList.toggle("active", appState.editorStarred);
    elements.editorStarBtn.textContent = appState.editorStarred ? "\u2605" : "\u2606";
  }

  function renderColorPicker() {
    elements.colorPicker.innerHTML = "";
    const count = NOTE_COLORS_LIGHT.length;
    for (let idx = 0; idx < count; idx += 1) {
      const swatch = document.createElement("button");
      swatch.type = "button";
      swatch.className = `color-swatch${appState.editorColorIndex === idx ? " active" : ""}`;
      swatch.style.background = cardColorForIndex(idx);
      swatch.title = idx === 0 ? "Default" : `Color ${idx}`;
      swatch.addEventListener("click", () => {
        appState.editorColorIndex = idx;
        renderColorPicker();
      });
      elements.colorPicker.appendChild(swatch);
    }
  }

  function renderEditorChecklist() {
    elements.editorChecklist.innerHTML = "";
    appState.editorItems.forEach((item, index) => {
      const row = document.createElement("div");
      row.className = `editor-check-item${item.depth > 0 ? " nested" : ""}`;

      const checkbox = document.createElement("input");
      checkbox.type = "checkbox";
      checkbox.checked = Boolean(item.checked);
      checkbox.addEventListener("change", () => {
        item.checked = checkbox.checked;
      });

      const input = document.createElement("input");
      input.type = "text";
      input.value = item.text || "";
      input.placeholder = "Checklist item…";
      input.addEventListener("input", () => {
        item.text = input.value;
      });
      input.addEventListener("keydown", (event) => {
        if (event.key === "Enter") {
          event.preventDefault();
          appState.editorItems.splice(index + 1, 0, {
            id: 0,
            text: "",
            checked: false,
            depth: item.depth,
            parentId: item.parentId,
            sortOrder: index + 2,
          });
          renderEditorChecklist();
          const inputs = elements.editorChecklist.querySelectorAll('input[type="text"]');
          if (inputs[index + 1]) inputs[index + 1].focus();
        }
      });

      const indentBtn = document.createElement("button");
      indentBtn.type = "button";
      indentBtn.className = "icon-btn";
      indentBtn.title = item.depth > 0 ? "Outdent" : "Indent";
      indentBtn.textContent = item.depth > 0 ? "\u2190" : "\u2192";
      indentBtn.addEventListener("click", () => {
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
      });

      const removeBtn = document.createElement("button");
      removeBtn.type = "button";
      removeBtn.className = "icon-btn";
      removeBtn.title = "Remove item";
      removeBtn.textContent = "\u2715";
      removeBtn.addEventListener("click", () => {
        appState.editorItems.splice(index, 1);
        renderEditorChecklist();
      });

      row.appendChild(checkbox);
      row.appendChild(input);
      row.appendChild(indentBtn);
      row.appendChild(removeBtn);
      elements.editorChecklist.appendChild(row);
    });
  }

  function findNearestParent(index) {
    for (let cursor = index - 1; cursor >= 0; cursor -= 1) {
      if ((appState.editorItems[cursor].depth || 0) === 0) {
        return appState.editorItems[cursor];
      }
    }
    return null;
  }

  function renderEditorAttachments(note) {
    const attachments = note && note.attachments ? note.attachments : [];
    elements.editorAttachmentsWrap.classList.toggle("hidden", attachments.length === 0);
    elements.editorAttachments.innerHTML = "";
    attachments.forEach((attachment) => {
      const link = document.createElement("a");
      link.className = "attachment-link";
      link.href = `/api/media/attachment/${note.id}/${attachment.id}?token=${encodeURIComponent(appState.token)}`;
      link.target = "_blank";
      link.rel = "noopener";
      link.textContent = `\uD83D\uDCCE ${attachment.displayName}`;
      elements.editorAttachments.appendChild(link);
    });
  }

  function setMarkdownTab(mode) {
    const preview = mode === "preview";
    elements.mdWriteTab.classList.toggle("active", !preview);
    elements.mdPreviewTab.classList.toggle("active", preview);
    elements.editorBody.classList.toggle("hidden", preview);
    elements.editorPreview.classList.toggle("hidden", !preview);
    if (preview) {
      elements.editorPreview.innerHTML = renderBasicMarkdown(elements.editorBody.value);
    }
  }

  function escapeHtml(raw) {
    return raw
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function renderBasicMarkdown(source) {
    const lines = escapeHtml(source || "").split(/\r?\n/);
    return lines
      .map((line) => {
        if (line.startsWith("### ")) return `<h3>${formatInlineMd(line.slice(4))}</h3>`;
        if (line.startsWith("## ")) return `<h2>${formatInlineMd(line.slice(3))}</h2>`;
        if (line.startsWith("# ")) return `<h1>${formatInlineMd(line.slice(2))}</h1>`;
        if (line.startsWith("- ") || line.startsWith("* ")) return `<div>&bull; ${formatInlineMd(line.slice(2))}</div>`;
        if (!line.trim()) return "<br/>";
        return `<div>${formatInlineMd(line)}</div>`;
      })
      .join("");
  }

  function formatInlineMd(text) {
    return text
      .replace(/`([^`]+)`/g, "<code>$1</code>")
      .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")
      .replace(/\*([^*]+)\*/g, "<em>$1</em>")
      .replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g, '<a href="$2" target="_blank" rel="noopener">$1</a>');
  }

  async function saveEditor() {
    const tags = elements.editorTags.value
      .split(",")
      .map((tag) => tag.trim())
      .filter(Boolean);
    const reminderRaw = elements.editorReminder.value;
    const reminderAt = reminderRaw ? new Date(reminderRaw).getTime() : null;

    let draftKeyCounter = -1;
    let lastTopLevelKey = null;
    const itemsPayload = appState.editorItems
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

    const payload = {
      kind: appState.editorKind,
      title: elements.editorTitle.value.trim(),
      body: elements.editorBody.value,
      colorIndex: appState.editorColorIndex,
      tags,
      importance: elements.editorImportance.value,
      reminderAt: Number.isFinite(reminderAt) ? reminderAt : null,
      items: itemsPayload,
    };

    try {
      let saved;
      if (appState.editingNote) {
        saved = await apiFetch(`/api/notes/${appState.editingNote.id}`, {
          method: "PUT",
          body: JSON.stringify(payload),
        });
      } else {
        saved = await apiFetch("/api/notes", {
          method: "POST",
          body: JSON.stringify(payload),
        });
      }

      const noteId = saved.id;
      if (noteId) {
        const prevPinned = appState.editingNote ? Boolean(appState.editingNote.pinned) : false;
        const prevStarred = appState.editingNote ? Boolean(appState.editingNote.starred) : false;
        if (appState.editorPinned !== prevPinned) {
          await apiFetch(`/api/notes/${noteId}/pin`, {
            method: "POST",
            body: JSON.stringify({ value: appState.editorPinned }),
          });
        }
        if (appState.editorStarred !== prevStarred) {
          await apiFetch(`/api/notes/${noteId}/star`, {
            method: "POST",
            body: JSON.stringify({ value: appState.editorStarred }),
          });
        }
      }

      closeEditor();
      showToast(appState.editingNote ? "Saved" : "Created");
      loadNotes();
    } catch (err) {
      showToast(err.message);
    }
  }

  function formatDateTime(epochMs) {
    return new Date(epochMs).toLocaleString(undefined, {
      month: "short",
      day: "numeric",
      hour: "numeric",
      minute: "2-digit",
    });
  }

  function toDateTimeLocalValue(epochMs) {
    const date = new Date(epochMs);
    const pad = (num) => String(num).padStart(2, "0");
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
  }

  function wireEvents() {
    elements.authForm.addEventListener("submit", async (event) => {
      event.preventDefault();
      elements.authError.classList.add("hidden");
      const pin = elements.pinInput.value.replace(/\s+/g, "");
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
        appState.token = data.token;
        localStorage.setItem(TOKEN_KEY, data.token);
        elements.pinInput.value = "";
        enterApp();
      } catch (err) {
        elements.authError.textContent = err.message;
        elements.authError.classList.remove("hidden");
      }
    });

    elements.navItems.forEach((btn) => {
      btn.addEventListener("click", () => {
        elements.navItems.forEach((item) => item.classList.remove("active"));
        btn.classList.add("active");
        appState.shelf = btn.dataset.shelf;
        appState.selectedTag = "";
        loadNotes();
      });
    });

    elements.searchInput.addEventListener("input", () => {
      appState.searchQuery = elements.searchInput.value;
      clearTimeout(appState.searchTimer);
      appState.searchTimer = setTimeout(loadNotes, 180);
    });

    elements.newNoteBtn.addEventListener("click", () => openEditor(null, "NOTE"));
    elements.newListBtn.addEventListener("click", () => openEditor(null, "LIST"));

    elements.emptyTrashBtn.addEventListener("click", async () => {
      if (!confirm("Permanently delete all notes in Trash?")) return;
      try {
        await apiFetch("/api/trash/empty", { method: "POST" });
        showToast("Trash emptied");
        loadNotes();
      } catch (err) {
        showToast(err.message);
      }
    });

    elements.themeToggleBtn.addEventListener("click", () => {
      const next = isDarkMode() ? "light" : "dark";
      localStorage.setItem(THEME_KEY, next);
      applySavedTheme();
      renderNotes();
    });

    elements.signOutBtn.addEventListener("click", handleUnauthorized);

    elements.kindNoteBtn.addEventListener("click", () => {
      appState.editorKind = "NOTE";
      syncEditorKindUi();
    });
    elements.kindListBtn.addEventListener("click", () => {
      appState.editorKind = "LIST";
      if (!appState.editorItems.length) {
        appState.editorItems.push({ id: 0, text: "", checked: false, depth: 0, parentId: null, sortOrder: 1 });
      }
      syncEditorKindUi();
      renderEditorChecklist();
    });

    elements.editorPinBtn.addEventListener("click", () => {
      appState.editorPinned = !appState.editorPinned;
      syncEditorHeaderButtons();
    });
    elements.editorStarBtn.addEventListener("click", () => {
      appState.editorStarred = !appState.editorStarred;
      syncEditorHeaderButtons();
    });

    elements.mdWriteTab.addEventListener("click", () => setMarkdownTab("write"));
    elements.mdPreviewTab.addEventListener("click", () => setMarkdownTab("preview"));

    elements.addChecklistItemBtn.addEventListener("click", () => {
      appState.editorItems.push({
        id: 0,
        text: "",
        checked: false,
        depth: 0,
        parentId: null,
        sortOrder: appState.editorItems.length + 1,
      });
      renderEditorChecklist();
      const inputs = elements.editorChecklist.querySelectorAll('input[type="text"]');
      if (inputs.length) inputs[inputs.length - 1].focus();
    });

    elements.clearReminderBtn.addEventListener("click", () => {
      elements.editorReminder.value = "";
    });

    elements.editorArchiveBtn.addEventListener("click", async () => {
      if (!appState.editingNote) return;
      const nextArchived = !appState.editingNote.archived;
      await apiFetch(`/api/notes/${appState.editingNote.id}/archive`, {
        method: "POST",
        body: JSON.stringify({ value: nextArchived }),
      });
      closeEditor();
      showToast(nextArchived ? "Archived" : "Unarchived");
      loadNotes();
    });

    elements.editorTrashBtn.addEventListener("click", async () => {
      if (!appState.editingNote) return;
      await apiFetch(`/api/notes/${appState.editingNote.id}/trash`, {
        method: "POST",
        body: JSON.stringify({ value: true }),
      });
      closeEditor();
      showToast("Moved to trash");
      loadNotes();
    });

    elements.editorRestoreBtn.addEventListener("click", async () => {
      if (!appState.editingNote) return;
      await apiFetch(`/api/notes/${appState.editingNote.id}/trash`, {
        method: "POST",
        body: JSON.stringify({ value: false }),
      });
      closeEditor();
      showToast("Restored from trash");
      loadNotes();
    });

    elements.editorDeleteBtn.addEventListener("click", async () => {
      if (!appState.editingNote) return;
      if (!confirm("Permanently delete this note?")) return;
      await apiFetch(`/api/notes/${appState.editingNote.id}`, { method: "DELETE" });
      closeEditor();
      showToast("Deleted forever");
      loadNotes();
    });

    elements.editorCloseBtn.addEventListener("click", closeEditor);
    elements.editorCancelBtn.addEventListener("click", closeEditor);
    elements.editorSaveBtn.addEventListener("click", saveEditor);
    elements.editorBackdrop.addEventListener("click", (event) => {
      if (event.target === elements.editorBackdrop) closeEditor();
    });

    document.addEventListener("keydown", (event) => {
      const editorOpen = !elements.editorBackdrop.classList.contains("hidden");
      if (editorOpen) {
        if (event.key === "Escape") closeEditor();
        if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "s") {
          event.preventDefault();
          saveEditor();
        }
        return;
      }
      if (!appState.token) return;
      const tag = document.activeElement && document.activeElement.tagName;
      if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;
      if (event.key === "/") {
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
    elements.authScreen.classList.add("hidden");
    elements.appShell.classList.remove("hidden");
    connectWebSocket();
    loadNotes();
  }

  applySavedTheme();
  wireEvents();
  if (appState.token) {
    enterApp();
  } else {
    elements.authScreen.classList.remove("hidden");
    elements.pinInput.focus();
  }
})();
