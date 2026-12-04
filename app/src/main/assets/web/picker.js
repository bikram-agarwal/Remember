// The page's small floating panels: the snooze menu and the date + time picker. The browser's own date and time popups
// are drawn by the browser itself and can't take the page's colours, so these are drawn here from the same theme.
// They know nothing about notes: the caller says what to offer (the phone's quick times arrive as `presets`) and gets
// the answer back.
(() => {
  "use strict";

  function node(tag, className, text) {
    const created = document.createElement(tag);
    if (className) created.className = className;
    if (text !== undefined) created.textContent = text;
    return created;
  }

  // An icon from the phone's symbol font: the ligature name is the text.
  function sym(name) {
    const icon = node("span", "sym", name);
    icon.setAttribute("aria-hidden", "true");
    return icon;
  }

  function button(className, label) {
    const made = node("button", className, label);
    made.type = "button";
    return made;
  }

  const clamp = (value, low, high) => Math.min(high, Math.max(low, value));
  const clockFormat = { hour: "numeric", minute: "2-digit" };

  // ---------------------------------------------------------------------------------------------
  // The panel: positioned under what opened it, put away by Escape or a click anywhere else
  // ---------------------------------------------------------------------------------------------

  let current = null; // the one panel that is open: { el, anchor, close }

  // Opens a panel under `anchor`. `build(el, close)` fills it and may return the element to focus first. Opening again
  // from the same anchor closes it, so the button that opened a panel also puts it away.
  function openPanel(anchor, className, build, onClose) {
    if (current && current.anchor === anchor) {
      current.close();
      return null;
    }
    if (current) current.close(false);

    const el = node("div", `popover ${className}`);
    el.setAttribute("role", "dialog");
    el.tabIndex = -1;
    const panel = { el, anchor };

    const place = () => {
      if (!anchor.isConnected) {
        panel.close(false);
        return;
      }
      const rect = anchor.getBoundingClientRect();
      const gap = 6;
      const margin = 8;
      const width = el.offsetWidth;
      const height = el.offsetHeight;
      const viewWidth = document.documentElement.clientWidth;
      const viewHeight = document.documentElement.clientHeight;
      const left = clamp(rect.left, margin, Math.max(margin, viewWidth - width - margin));
      let top = rect.bottom + gap;
      if (top + height > viewHeight - margin) {
        const above = rect.top - gap - height;
        top = above >= margin ? above : Math.max(margin, viewHeight - height - margin);
      }
      el.style.left = `${Math.round(left)}px`;
      el.style.top = `${Math.round(top)}px`;
    };

    const swallowClick = (event) => {
      event.stopPropagation();
      event.preventDefault();
    };
    const onPointerDown = (event) => {
      if (el.contains(event.target) || anchor.contains(event.target)) return;
      // The click that follows belongs to this dismissal alone. Without this, clicking the dimmed page behind a sheet
      // would put the panel away and then close the sheet too, throwing away what was chosen in it.
      document.addEventListener("click", swallowClick, { capture: true, once: true });
      setTimeout(() => document.removeEventListener("click", swallowClick, true), 400);
      panel.close(false);
    };
    const onKeyDown = (event) => {
      if (event.key !== "Escape") return;
      event.preventDefault();
      event.stopImmediatePropagation(); // the page's own Escape (close the sheet, the note) must not also run
      panel.close();
    };

    panel.close = (restoreFocus = true) => {
      if (current !== panel) return;
      current = null;
      document.removeEventListener("pointerdown", onPointerDown, true);
      document.removeEventListener("keydown", onKeyDown, true);
      window.removeEventListener("resize", place);
      document.removeEventListener("scroll", place, true);
      el.remove();
      if (restoreFocus && anchor.isConnected) anchor.focus({ preventScroll: true });
      if (onClose) onClose();
    };

    // Keys typed in a panel are the panel's: the page's shortcuts (n, l, e, /) must not fire behind it. Tab stays inside.
    el.addEventListener("keydown", (event) => {
      event.stopPropagation();
      if (event.key !== "Tab") return;
      const stops = Array.from(el.querySelectorAll("button:not([disabled]), input:not([disabled])")).filter((item) => item.tabIndex >= 0 && item.getClientRects().length > 0);
      if (stops.length === 0) return;
      const first = stops[0];
      const last = stops[stops.length - 1];
      const active = document.activeElement;
      if (event.shiftKey && (active === first || active === el)) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && active === last) {
        event.preventDefault();
        first.focus();
      }
    });

    const firstFocus = build(el, panel.close);
    current = panel;
    document.body.appendChild(el);
    place();
    document.addEventListener("pointerdown", onPointerDown, true);
    document.addEventListener("keydown", onKeyDown, true);
    window.addEventListener("resize", place);
    document.addEventListener("scroll", place, true);
    (firstFocus || el).focus({ preventScroll: true });
    return panel;
  }

  function roundUpToHalfHour(ms) {
    const half = 30 * 60000;
    return Math.ceil(ms / half) * half;
  }

  // ---------------------------------------------------------------------------------------------
  // Date + time
  // ---------------------------------------------------------------------------------------------

  // Sunday = 0. Browsers that can say what the locale's week starts on are asked; the rest get Sunday.
  function firstDayOfWeek() {
    try {
      const locale = new Intl.Locale(navigator.language);
      const info = typeof locale.getWeekInfo === "function" ? locale.getWeekInfo() : locale.weekInfo;
      if (info && info.firstDay) return info.firstDay % 7; // 1 = Monday ... 7 = Sunday
    } catch (_) {}
    return 0;
  }

  function uses12Hour() {
    const cycle = new Intl.DateTimeFormat(undefined, { hour: "numeric" }).resolvedOptions().hourCycle;
    return cycle === "h12" || cycle === "h11";
  }

  // The locale's words for the two halves of the day ("AM", "PM").
  function dayPeriods() {
    const part = (hour) => {
      const found = new Intl.DateTimeFormat(undefined, { hour: "numeric", hour12: true }).formatToParts(new Date(2021, 0, 1, hour)).find((item) => item.type === "dayPeriod");
      return found ? found.value : hour < 12 ? "AM" : "PM";
    };
    return [part(9), part(15)];
  }

  const dayKey = (date) => `${date.getFullYear()}-${date.getMonth()}-${date.getDate()}`;

  // The years the calendar can be jumped to, as on the phone (a date outside them that the note already has is kept).
  const FIRST_YEAR = 1900;
  const LAST_YEAR = 2100;

  // How this locale writes a date: the order of its day, month and year, and what stands between them ("mm/dd/yyyy").
  // Typed dates use plain digits whatever the locale's own numerals are.
  const dateFormat = (() => {
    let order = [];
    let separator = "/";
    try {
      const parts = new Intl.DateTimeFormat(undefined, { year: "numeric", month: "2-digit", day: "2-digit" }).formatToParts(new Date(2021, 10, 22));
      order = parts.filter((part) => part.type === "day" || part.type === "month" || part.type === "year").map((part) => part.type);
      const literal = parts.find((part) => part.type === "literal");
      const mark = literal ? literal.value.replace(/[\u200e\u200f\u061c\s]/g, "") : "";
      if (mark) separator = mark;
    } catch (_) {}
    if (order.length !== 3 || new Set(order).size !== 3) order = ["month", "day", "year"];
    const word = { day: "dd", month: "mm", year: "yyyy" };
    return {
      order,
      placeholder: order.map((type) => word[type]).join(separator),
      write: (y, m, d) => order.map((type) => (type === "year" ? String(y).padStart(4, "0") : String(type === "month" ? m + 1 : d).padStart(2, "0"))).join(separator),
    };
  })();

  // What was typed as { y, m, d } (m from 0), or null if it isn't a real date in range. Digits and any separator will do, in the
  // locale's order; a year first ("2026-12-03") is understood too.
  function parseTypedDate(text) {
    const digits = text.trim();
    let groups = digits.match(/\d+/g) || [];
    if (groups.length === 1 && digits.length === 8) {
      const sizes = dateFormat.order.map((type) => (type === "year" ? 4 : 2));
      groups = [digits.slice(0, sizes[0]), digits.slice(sizes[0], sizes[0] + sizes[1]), digits.slice(sizes[0] + sizes[1])];
    }
    if (groups.length !== 3) return null;
    const named = groups[0].length === 4 ? { year: groups[0], month: groups[1], day: groups[2] } : Object.fromEntries(dateFormat.order.map((type, index) => [type, groups[index]]));
    if (named.year.length !== 4) return null;
    const y = Number(named.year);
    const m = Number(named.month) - 1;
    const d = Number(named.day);
    if (y < FIRST_YEAR || y > LAST_YEAR) return null;
    const date = new Date(y, m, d);
    return date.getFullYear() === y && date.getMonth() === m && date.getDate() === d ? { y, m, d } : null;
  }

  // A little field for hours, minutes or an amount: digits only, the arrow keys step it, Enter confirms.
  function numberField(label, className = "") {
    const field = node("input", `time-field ${className}`.trim());
    field.type = "text";
    field.inputMode = "numeric";
    field.maxLength = 2;
    field.autocomplete = "off";
    field.setAttribute("aria-label", label);
    field.addEventListener("focus", () => field.select());
    field.addEventListener("input", () => {
      field.value = field.value.replace(/\D/g, "");
    });
    return field;
  }

  // `presets` are the phone's quick times ({ title, icon, at }); choosing one answers at once. `minAt` (optional) is the
  // earliest moment that may be chosen. `onPick(ms)` gets the answer; `onCancel()` is told if the panel went away without one.
  function pickDateTime({ anchor, at, presets = [], minAt = null, confirmLabel = "Set", onPick, onCancel }) {
    let answered = false;
    const panel = openPanel(
      anchor,
      "picker-panel",
      (el, close) => {
        const start = new Date(Number.isFinite(at) ? at : roundUpToHalfHour(Date.now()));
        const chosen = { y: start.getFullYear(), m: start.getMonth(), d: start.getDate(), h: start.getHours(), min: start.getMinutes() };
        const view = { y: chosen.y, m: chosen.m };
        let cursor = { y: chosen.y, m: chosen.m, d: chosen.d }; // the day the arrow keys are on
        const hour12 = uses12Hour();
        const firstDay = firstDayOfWeek();
        const [amLabel, pmLabel] = dayPeriods();
        const toMs = () => new Date(chosen.y, chosen.m, chosen.d, chosen.h, chosen.min, 0, 0).getTime();

        const answer = (ms) => {
          answered = true;
          close(false);
          onPick(ms);
        };

        // The phone's quick times stand in a column beside the calendar (chips above it on a narrow screen), so
        // neither crowds the other.
        const main = node("div", "pick-main");
        if (presets.length > 0) {
          el.classList.add("has-rail");
          const rail = node("div", "pick-rail");
          rail.appendChild(node("div", "pick-rail-title", "Quick times"));
          const todayKey = dayKey(new Date());
          presets.forEach((preset) => {
            const when = new Date(preset.at);
            const clock = when.toLocaleTimeString(undefined, clockFormat);
            const quick = button("pop-row pick-quick");
            const text = node("span", "pop-row-text");
            text.append(node("span", "pop-row-title", preset.title), node("span", "pop-row-sub", dayKey(when) === todayKey ? clock : `${when.toLocaleDateString(undefined, { weekday: "short" })} ${clock}`));
            quick.append(sym(preset.icon || "schedule"), text);
            quick.addEventListener("click", () => answer(preset.at));
            rail.appendChild(quick);
          });
          el.appendChild(rail);
        }
        el.appendChild(main);

        // As on the phone, the pencil switches between the calendar and typing the date.
        const top = node("div", "pick-top");
        const summary = node("div", "pick-summary");
        summary.setAttribute("aria-live", "polite");
        const modeButton = button("cal-nav pick-mode");
        top.append(summary, modeButton);
        main.appendChild(top);

        let mode = "calendar"; // "calendar", "years" (jumping to another year) or "input" (typing the date)
        let typedInvalid = false; // what is typed in the date box isn't a date (yet)
        let dateError = false; // ...and the box says so

        const head = node("div", "cal-head");
        // The symbol font holds only the phone's glyphs, which has no left chevron: the right one, mirrored.
        const prev = button("cal-nav cal-prev");
        prev.append(sym("chevron_right"));
        prev.setAttribute("aria-label", "Previous month");
        // The month and year are a button, as on the phone: it opens the years to jump to.
        const monthButton = button("cal-month");
        const monthText = node("span", "cal-month-text");
        monthButton.append(monthText, sym("arrow_drop_down"));
        monthButton.title = "Choose a year";
        monthButton.setAttribute("aria-expanded", "false");
        const next = button("cal-nav");
        next.append(sym("chevron_right"));
        next.setAttribute("aria-label", "Next month");
        head.append(prev, monthButton, next);

        const grid = node("div", "cal-grid");
        const yearList = node("div", "year-list");

        const dateField = node("div", "date-field");
        const dateInput = node("input", "date-input");
        dateInput.type = "text";
        dateInput.autocomplete = "off";
        dateInput.spellcheck = false;
        dateInput.placeholder = dateFormat.placeholder;
        dateInput.setAttribute("aria-label", "Date");
        ["data-lpignore", "data-1p-ignore", "data-bwignore"].forEach((attribute) => dateInput.setAttribute(attribute, "true"));
        const dateHelp = node("div", "date-help");
        dateField.append(node("div", "date-label", "Date"), dateInput, dateHelp);

        // One fixed-height place for the three, so the panel doesn't change size as you switch between them.
        const body = node("div", "cal-body");
        body.dataset.mode = mode;
        body.append(head, grid, yearList, dateField);
        main.appendChild(body);

        const timeRow = node("div", "time-row");
        const hourField = numberField("Hour");
        const minuteField = numberField("Minute");
        const amButton = button("seg-btn", amLabel);
        const pmButton = button("seg-btn", pmLabel);
        const seg = node("div", "seg");
        seg.append(amButton, pmButton);
        timeRow.append(sym("schedule"), hourField, node("span", "time-colon", ":"), minuteField);
        if (hour12) timeRow.appendChild(seg);
        main.appendChild(timeRow);

        const hint = node("div", "pick-hint");
        main.appendChild(hint);

        const actions = node("div", "pop-actions");
        const todayButton = button("btn btn-text btn-sm pop-today", "Today");
        const cancelButton = button("btn btn-text btn-sm", "Cancel");
        const okButton = button("btn btn-primary btn-sm", confirmLabel);
        actions.append(todayButton, cancelButton, okButton);
        main.appendChild(actions);

        const refresh = () => {
          const ms = toMs();
          summary.textContent = new Date(ms).toLocaleString(undefined, { weekday: "short", month: "short", day: "numeric", year: "numeric", hour: "numeric", minute: "2-digit" });
          const tooEarly = minAt !== null && ms <= minAt;
          okButton.disabled = tooEarly || typedInvalid;
          hint.textContent = tooEarly ? "Pick a time in the future" : "";
        };

        const paintTime = () => {
          hourField.value = hour12 ? String(chosen.h % 12 || 12) : String(chosen.h).padStart(2, "0");
          minuteField.value = String(chosen.min).padStart(2, "0");
          amButton.setAttribute("aria-pressed", String(chosen.h < 12));
          pmButton.setAttribute("aria-pressed", String(chosen.h >= 12));
        };

        const renderGrid = () => {
          monthText.textContent = new Date(view.y, view.m, 1).toLocaleDateString(undefined, { month: "long", year: "numeric" });
          const cells = [];
          for (let i = 0; i < 7; i++) {
            cells.push(node("div", "cal-dow", new Date(2021, 0, 3 + ((firstDay + i) % 7)).toLocaleDateString(undefined, { weekday: "narrow" })));
          }
          // Only this month's days, as the phone's calendar draws it; the days around them are left empty.
          const lead = (new Date(view.y, view.m, 1).getDay() - firstDay + 7) % 7;
          const daysInMonth = new Date(view.y, view.m + 1, 0).getDate();
          const todayKey = dayKey(new Date());
          const cursorKey = dayKey(new Date(cursor.y, cursor.m, cursor.d));
          for (let i = 0; i < lead; i++) cells.push(node("div", "cal-blank"));
          const days = [];
          for (let dayNumber = 1; dayNumber <= daysInMonth; dayNumber++) {
            const day = new Date(view.y, view.m, dayNumber);
            const cell = button("cal-day", String(dayNumber));
            cell.dataset.key = dayKey(day);
            cell.dataset.y = day.getFullYear();
            cell.dataset.m = day.getMonth();
            cell.dataset.d = dayNumber;
            cell.setAttribute("aria-label", day.toLocaleDateString(undefined, { weekday: "long", month: "long", day: "numeric", year: "numeric" }));
            if (cell.dataset.key === todayKey) cell.classList.add("today");
            const isChosen = day.getFullYear() === chosen.y && day.getMonth() === chosen.m && dayNumber === chosen.d;
            if (isChosen) cell.classList.add("selected");
            cell.setAttribute("aria-pressed", String(isChosen));
            cell.tabIndex = -1;
            days.push(cell);
          }
          // One stop in the grid for Tab; the arrow keys move within it.
          (days.find((cell) => cell.dataset.key === cursorKey) || days[0]).tabIndex = 0;
          grid.replaceChildren(...cells, ...days);
        };

        const focusCursor = () => {
          const key = dayKey(new Date(cursor.y, cursor.m, cursor.d));
          const cell = grid.querySelector(`.cal-day[data-key="${key}"]`);
          if (cell) cell.focus({ preventScroll: true });
        };

        const showMonthOf = (date) => {
          view.y = date.getFullYear();
          view.m = date.getMonth();
        };

        const moveCursor = (days, months = 0) => {
          const moved = new Date(cursor.y, cursor.m + months, cursor.d + days);
          if (months !== 0 && moved.getMonth() !== (((cursor.m + months) % 12) + 12) % 12) moved.setDate(0); // Jan 31 + 1 month = Feb's last day
          cursor = { y: moved.getFullYear(), m: moved.getMonth(), d: moved.getDate() };
          showMonthOf(moved);
          renderGrid();
          focusCursor();
        };

        const chooseDay = (cell) => {
          chosen.y = Number(cell.dataset.y);
          chosen.m = Number(cell.dataset.m);
          chosen.d = Number(cell.dataset.d);
          cursor = { y: chosen.y, m: chosen.m, d: chosen.d };
          showMonthOf(new Date(chosen.y, chosen.m, chosen.d));
          renderGrid();
          focusCursor();
          refresh();
        };

        grid.addEventListener("click", (event) => {
          const cell = event.target.closest(".cal-day");
          if (cell) chooseDay(cell);
        });
        grid.addEventListener("keydown", (event) => {
          const moves = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [-7, 0], ArrowDown: [7, 0], PageUp: [0, -1], PageDown: [0, 1] };
          const move = moves[event.key];
          if (!move) return;
          event.preventDefault();
          moveCursor(move[0], move[1]);
        });
        const shiftMonth = (delta) => {
          showMonthOf(new Date(view.y, view.m + delta, 1));
          cursor = { y: view.y, m: view.m, d: Math.min(cursor.d, new Date(view.y, view.m + 1, 0).getDate()) };
          renderGrid();
        };
        prev.addEventListener("click", () => shiftMonth(-1));
        next.addEventListener("click", () => shiftMonth(1));
        const renderYears = () => {
          const thisYear = new Date().getFullYear();
          const years = [];
          for (let year = Math.min(FIRST_YEAR, view.y); year <= Math.max(LAST_YEAR, view.y); year++) {
            const yearButton = button("year-btn", String(year));
            yearButton.dataset.year = year;
            if (year === thisYear) yearButton.classList.add("today");
            if (year === view.y) yearButton.classList.add("selected");
            yearButton.setAttribute("aria-pressed", String(year === view.y));
            yearButton.tabIndex = year === view.y ? 0 : -1;
            years.push(yearButton);
          }
          yearList.replaceChildren(...years);
        };

        const paintDateHelp = () => {
          dateHelp.textContent = dateError ? `Enter a valid date (${dateFormat.placeholder})` : dateFormat.placeholder;
          dateHelp.classList.toggle("error", dateError);
          dateInput.setAttribute("aria-invalid", String(dateError));
        };

        // Switches what the one place under the title shows, and moves focus into it.
        const setMode = (nextMode) => {
          mode = nextMode;
          body.dataset.mode = nextMode;
          const typing = nextMode === "input";
          const modeLabel = typing ? "Switch to calendar input mode" : "Switch to text input mode";
          modeButton.replaceChildren(sym(typing ? "calendar_month" : "edit"));
          modeButton.setAttribute("aria-label", modeLabel);
          modeButton.title = modeLabel;
          monthButton.setAttribute("aria-expanded", String(nextMode === "years"));
          monthButton.classList.toggle("open", nextMode === "years");
          if (nextMode === "years") {
            renderYears();
            const shown = yearList.querySelector(".year-btn.selected");
            yearList.scrollTop = shown.offsetTop - (yearList.clientHeight - shown.offsetHeight) / 2;
            shown.focus({ preventScroll: true });
          } else if (typing) {
            dateInput.value = dateFormat.write(chosen.y, chosen.m, chosen.d);
            typedInvalid = false;
            dateError = false;
            paintDateHelp();
            refresh();
            dateInput.focus({ preventScroll: true });
            dateInput.select();
          } else {
            typedInvalid = false; // what was typed and isn't a date is dropped: the calendar shows the last good one
            dateError = false;
            renderGrid();
            focusCursor();
            refresh();
          }
        };
        modeButton.addEventListener("click", () => setMode(mode === "input" ? "calendar" : "input"));
        monthButton.addEventListener("click", () => setMode(mode === "years" ? "calendar" : "years"));
        yearList.addEventListener("click", (event) => {
          const yearButton = event.target.closest(".year-btn");
          if (!yearButton) return;
          view.y = Number(yearButton.dataset.year);
          cursor = { y: view.y, m: view.m, d: Math.min(cursor.d, new Date(view.y, view.m + 1, 0).getDate()) };
          setMode("calendar"); // the month is shown in the new year; the chosen day stays what it was
        });
        yearList.addEventListener("keydown", (event) => {
          const steps = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -3, ArrowDown: 3, PageUp: -12, PageDown: 12 };
          const step = steps[event.key];
          const years = Array.from(yearList.querySelectorAll(".year-btn"));
          const from = years.indexOf(document.activeElement);
          if (!step || from < 0) return;
          event.preventDefault();
          const to = years[clamp(from + step, 0, years.length - 1)];
          years[from].tabIndex = -1;
          to.tabIndex = 0;
          to.focus();
        });

        // Typing the date: a good one is taken at once; a bad one holds back Set, and says so once it looks finished.
        dateInput.addEventListener("input", () => {
          const typed = parseTypedDate(dateInput.value);
          if (typed) {
            chosen.y = typed.y;
            chosen.m = typed.m;
            chosen.d = typed.d;
            cursor = { y: typed.y, m: typed.m, d: typed.d };
            showMonthOf(new Date(typed.y, typed.m, typed.d));
            typedInvalid = false;
            dateError = false;
          } else {
            typedInvalid = true;
            dateError = dateInput.value.trim().length >= dateFormat.placeholder.length;
          }
          paintDateHelp();
          refresh();
        });
        dateInput.addEventListener("blur", () => {
          if (typedInvalid && mode === "input") {
            dateError = true;
            paintDateHelp();
          }
        });
        dateInput.addEventListener("keydown", (event) => {
          if (event.key !== "Enter") return;
          event.preventDefault();
          if (typedInvalid) {
            dateError = true;
            paintDateHelp();
          } else if (!okButton.disabled) {
            okButton.click();
          }
        });

        // As on the phone: Today picks today's date (the time stays), shows its month, and goes back to the calendar.
        todayButton.addEventListener("click", () => {
          const now = new Date();
          chosen.y = now.getFullYear();
          chosen.m = now.getMonth();
          chosen.d = now.getDate();
          cursor = { y: chosen.y, m: chosen.m, d: chosen.d };
          showMonthOf(now);
          setMode("calendar");
        });

        // Time: what is typed is read when the field is left (or Enter is pressed); the arrow keys step it straight away.
        const readHour = () => {
          const typed = parseInt(hourField.value, 10);
          if (!Number.isFinite(typed)) return;
          chosen.h = hour12 ? (clamp(typed, 1, 12) % 12) + (chosen.h >= 12 ? 12 : 0) : clamp(typed, 0, 23);
        };
        const readMinute = () => {
          const typed = parseInt(minuteField.value, 10);
          if (Number.isFinite(typed)) chosen.min = clamp(typed, 0, 59);
        };
        const stepHour = (delta) => {
          chosen.h = hour12 ? ((chosen.h % 12) + delta + 12) % 12 + (chosen.h >= 12 ? 12 : 0) : (chosen.h + delta + 24) % 24;
        };
        const stepMinute = (delta) => {
          chosen.min = (chosen.min + delta + 60) % 60;
        };
        [
          [hourField, readHour, stepHour],
          [minuteField, readMinute, stepMinute],
        ].forEach(([field, read, step]) => {
          field.addEventListener("change", () => {
            read();
            paintTime();
            refresh();
          });
          field.addEventListener("keydown", (event) => {
            if (event.key === "ArrowUp" || event.key === "ArrowDown") {
              event.preventDefault();
              read();
              step(event.key === "ArrowUp" ? 1 : -1);
              paintTime();
              refresh();
              field.select();
            } else if (event.key === "Enter") {
              event.preventDefault();
              read();
              paintTime();
              refresh();
              if (!okButton.disabled) okButton.click();
            }
          });
        });
        const setHalf = (pm) => {
          chosen.h = (chosen.h % 12) + (pm ? 12 : 0);
          paintTime();
          refresh();
        };
        amButton.addEventListener("click", () => setHalf(false));
        pmButton.addEventListener("click", () => setHalf(true));

        cancelButton.addEventListener("click", () => close());
        okButton.addEventListener("click", () => {
          if (typedInvalid) return;
          readHour();
          readMinute();
          const ms = toMs();
          if (minAt !== null && ms <= minAt) return;
          answered = true;
          close();
          onPick(ms);
        });

        setMode("calendar"); // draws the pencil and the calendar; focus is taken below
        paintTime();
        return grid.querySelector(".cal-day[tabindex='0']");
      },
      () => {
        if (!answered && onCancel) onCancel();
      },
    );
    if (!panel && onCancel) onCancel(); // a second click on the button that opened it just puts it away
    return panel;
  }

  // ---------------------------------------------------------------------------------------------
  // Snooze
  // ---------------------------------------------------------------------------------------------

  const DURATION_UNITS = [
    { id: "MINUTES", label: "Minutes", noun: "minute", max: 60 },
    { id: "HOURS", label: "Hours", noun: "hour", max: 24 },
    { id: "DAYS", label: "Days", noun: "day", max: 30 },
  ];

  // One tappable line, as in the phone's snooze dialog: icon, title over subtitle, and a time on the right.
  function presetRow(icon, title, subtitle, trailing) {
    const row = button("pop-row");
    const text = node("span", "pop-row-text");
    text.appendChild(node("span", "pop-row-title", title));
    if (subtitle) text.appendChild(node("span", "pop-row-sub", subtitle));
    row.append(sym(icon), text);
    if (trailing) row.appendChild(node("span", "pop-row-end", trailing));
    return row;
  }

  // The phone's snooze dialog. `presets` is what the phone sent: with its Preset type on Timing, a list of named times;
  // on Duration, an amount and a unit to choose. Either way there is "Pick a specific time" at the end.
  // `onPick` gets { at } (a moment) or { minutes, label }; `onCancel()` is told if the panel went away without one.
  function snoozeMenu({ anchor, presets, onPick, onCancel }) {
    let settled = false;
    const panel = openPanel(
      anchor,
      "snooze-panel",
      (el, close) => {
        const pick = (choice) => {
          settled = true;
          close(false);
          onPick(choice);
        };
        const now = new Date();
        const top = node("div", "pop-head");
        top.append(node("span", "", "snooze until"), node("span", "", `now • ${now.toLocaleString(undefined, { weekday: "short", ...clockFormat })}`));
        el.append(top, node("div", "pop-title", "Pick a time"));

        let firstStop = null;
        const actions = node("div", "pop-actions");
        const cancelButton = button("btn btn-text btn-sm", "Cancel");
        cancelButton.addEventListener("click", () => close());
        actions.appendChild(cancelButton);

        if (presets.type === "TIMING" && presets.presets.length > 0) {
          presets.presets.forEach((preset, index) => {
            if (preset.dividerBefore && index > 0) el.appendChild(node("div", "pop-divider"));
            const row = presetRow(preset.icon || "schedule", preset.title, preset.subtitle, new Date(preset.at).toLocaleTimeString(undefined, clockFormat));
            row.addEventListener("click", () => pick({ at: preset.at }));
            el.appendChild(row);
            firstStop = firstStop || row;
          });
        } else {
          // Duration: an amount and a unit, snoozed from the moment of the click, like the phone's (10 minutes to begin with).
          let unit = DURATION_UNITS[0];
          const amount = numberField("Amount", "amount-field");
          amount.value = "10";
          const read = () => {
            const typed = parseInt(amount.value, 10);
            const value = clamp(Number.isFinite(typed) ? typed : 1, 1, unit.max);
            amount.value = String(value);
            return value;
          };
          const seg = node("div", "seg");
          const unitButtons = DURATION_UNITS.map((option) => {
            const unitButton = button("seg-btn", option.label);
            unitButton.addEventListener("click", () => {
              unit = option;
              read(); // the amount can't be more than the new unit allows
              paint();
            });
            seg.appendChild(unitButton);
            return unitButton;
          });
          const paint = () => unitButtons.forEach((unitButton, index) => unitButton.setAttribute("aria-pressed", String(DURATION_UNITS[index] === unit)));
          paint();

          const snooze = () => {
            const value = read();
            const label = `${value} ${unit.noun}${value === 1 ? "" : "s"}`;
            if (unit.id === "DAYS") {
              // Days keep the time of day across a clock change, as the phone's do.
              const later = new Date();
              later.setDate(later.getDate() + value);
              pick({ at: later.getTime(), label });
            } else {
              pick({ minutes: value * (unit.id === "HOURS" ? 60 : 1), label });
            }
          };
          amount.addEventListener("keydown", (event) => {
            if (event.key === "Enter") {
              event.preventDefault();
              snooze();
            } else if (event.key === "ArrowUp" || event.key === "ArrowDown") {
              event.preventDefault();
              amount.value = String(read() + (event.key === "ArrowUp" ? 1 : -1));
              read();
              amount.select();
            }
          });
          amount.addEventListener("change", read);
          const row = node("div", "duration-row");
          row.append(amount, seg);
          el.appendChild(row);
          const snoozeButton = button("btn btn-primary btn-sm", "Snooze");
          snoozeButton.addEventListener("click", snooze);
          actions.appendChild(snoozeButton);
          firstStop = amount;
        }

        el.appendChild(node("div", "pop-divider"));
        const custom = presetRow("more_time", "Pick a specific time", "Date and time picker");
        custom.addEventListener("click", () => {
          settled = true; // the date picker answers for it from here
          close(false);
          pickDateTime({
            anchor,
            at: roundUpToHalfHour(Date.now()),
            minAt: Date.now(),
            confirmLabel: "Snooze",
            onPick: (ms) => onPick({ at: ms }),
            onCancel,
          });
        });
        el.append(custom, actions);
        return firstStop || custom;
      },
      () => {
        if (!settled && onCancel) onCancel();
      },
    );
    if (!panel && onCancel) onCancel();
    return panel;
  }

  window.RememberPicker = {
    snoozeMenu,
    pickDateTime,
    close: () => {
      if (current) current.close(false);
    },
    isOpen: () => current !== null,
  };
})();
