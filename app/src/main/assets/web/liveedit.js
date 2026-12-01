/*
 * Live-preview note editor, the web counterpart of the phone's editor: you type Markdown but see it
 * formatted. The markers (**, #, "- ", ...) are hidden, except on the line the caret is on (the one
 * deliberate difference from the phone, whose Compose text field can map a caret across hidden text;
 * a browser caret cannot, so hiding them on the caret line made typed text land in the wrong place).
 *
 * How it works, in one paragraph: the editor is a contenteditable with ONE <div class="ll"> PER MARKDOWN
 * LINE, and every line keeps its raw Markdown as text (the marker characters sit inside styled spans that
 * CSS hides on the other lines). So the document is simply the lines' text joined with "\n"; there is no
 * second model to keep in sync and no HTML-to-Markdown conversion that could lose anything. After every
 * edit the changed lines are re-rendered from their text and the caret is put back by character offset.
 * Enter, Backspace-at-a-marker, paste, undo/redo and task ticking are handled here (the browser's own
 * undo can't survive the re-render), everything else is plain typing.
 *
 * What a line IS (heading, bullet, bold span, nested emphasis...) comes from mdsyntax.js, the phone's own
 * parser ported line for line, so a note reads the same here, on the phone and in the viewer.
 */
(() => {
  "use strict";

  const S = window.MDSyntax;
  const I = window.MDInline;

  const escapeHtml = (raw) =>
    String(raw).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

  // ----------------------------------------------------------------------------- rendering

  const SPAN_CLASS = { Bold: "b", Italic: "i", BoldItalic: "b i", Underline: "u", Strikethrough: "s", Link: "lnk", Date: "dchip" };

  // One line's inline Markdown as HTML. Every character of the source survives as text (markers inside
  // <span class="mk">), so the line's textContent is exactly its source.
  function inlineHtml(raw) {
    const spans = S.parseInline(raw);
    if (!spans.length) return escapeHtml(raw);
    const marker = (text) => `<span class="mk">${escapeHtml(text)}</span>`;
    return S.renderInline(raw, spans, {
      text: escapeHtml,
      code: (_span, content, open, close) => `${marker(open)}<span class="cd">${escapeHtml(content)}</span>${marker(close)}`,
      wrap: (span, inner, open, close) => `${marker(open)}<span class="${SPAN_CLASS[span.kind]}">${inner}</span>${marker(close)}`,
    });
  }

  const indentStyle = (whitespace) => ` style="--indent:${Math.min(2, Math.floor(whitespace.replace(/\t/g, "  ").length / 2))}"`;

  // One line as HTML. `line` is the phone parser's reading of it (kind, where its content starts, ...).
  function blockHtml(raw, line) {
    if (line.kind === "CodeFence") return `<div class="ll ll-fence">${escapeHtml(raw)}</div>`;
    if (line.kind === "Code") return `<div class="ll ll-code">${raw ? escapeHtml(raw) : "<br>"}</div>`;
    if (!raw) return '<div class="ll"><br></div>';
    if (line.kind === "Rule") return `<div class="ll ll-rule">${escapeHtml(raw)}</div>`;
    if (line.kind === "Plain") return `<div class="ll">${inlineHtml(raw)}</div>`;
    const cut = line.contentStart - line.start;
    const prefix = escapeHtml(raw.slice(0, cut));
    const content = raw.slice(cut);
    const body = content ? inlineHtml(content) : "<br>";
    switch (line.kind) {
      case "Quote":
        return `<div class="ll ll-quote"><span class="mkb">${prefix}</span>${body}</div>`;
      case "Heading":
        return `<div class="ll ll-h${line.headingLevel}"><span class="mkb">${prefix}</span>${body}</div>`;
      case "Checklist":
        return `<div class="ll ll-task${line.checked ? " done" : ""}"${indentStyle(line.indent)}><span class="chk" contenteditable="false"></span><span class="mkb">${prefix}</span>${body}</div>`;
      case "Bullet":
        return `<div class="ll ll-li"${indentStyle(line.indent)}><span class="mkb">${prefix}</span>${body}</div>`;
      default: // Numbered: the number stays visible
        return `<div class="ll ll-num"${indentStyle(line.indent)}><span class="mkn">${prefix}</span>${body}</div>`;
    }
  }

  // Each line's HTML, knowing which lines sit inside a ``` fence.
  function renderLines(lines) {
    const parsed = S.parseLines(lines.join("\n"));
    return lines.map((raw, index) => blockHtml(raw, parsed[index] || S.parseLine(raw)));
  }

  const lineStartOf = (text, position) => (position === 0 ? 0 : text.lastIndexOf("\n", position - 1) + 1);

  // The phone parser's reading of the line that starts at `lineStart`.
  const lineAt = (text, lineStart) => S.parseLines(text).find((line) => line.start === lineStart);

  // ----------------------------------------------------------------------------- the editor

  function create(root, options = {}) {
    const state = { htmls: [], last: { text: "", start: 0, end: 0 }, undo: [], redo: [], typedAt: 0, composing: false };

    root.setAttribute("contenteditable", "plaintext-only");
    if (root.contentEditable !== "plaintext-only") root.setAttribute("contenteditable", "true");
    root.setAttribute("role", "textbox");
    root.setAttribute("aria-multiline", "true");
    if (options.placeholder) root.dataset.placeholder = options.placeholder;

    const lineEls = () => Array.from(root.children);

    // The document: every line's text, one per line element.
    function readLines() {
      const out = [];
      root.childNodes.forEach((node) => {
        if (node.nodeType === 3) out.push(node.nodeValue);
        else if (node.nodeName === "BR") out.push("");
        else out.push(node.textContent);
      });
      const lines = out.join("\n").replace(/ /g, " ").replace(/\r\n?/g, "\n").split("\n");
      return lines.length ? lines : [""];
    }

    // --- caret <-> character offsets (the hidden marker text counts: offsets are into the Markdown)

    function toOffset(node, nodeOffset) {
      const els = lineEls();
      if (!els.length) return 0;
      let el;
      let inLine;
      if (node === root) {
        if (nodeOffset >= els.length) {
          el = els[els.length - 1];
          inLine = el.textContent.length;
        } else {
          el = els[nodeOffset];
          inLine = 0;
        }
      } else {
        el = node;
        while (el && el.parentNode !== root) el = el.parentNode;
        if (!el) return 0;
        const range = document.createRange();
        range.setStart(el, 0);
        range.setEnd(node, nodeOffset);
        inLine = range.toString().length;
      }
      let offset = 0;
      for (const candidate of els) {
        if (candidate === el) break;
        offset += candidate.textContent.length + 1;
      }
      return offset + inLine;
    }

    function place(el, inLine, index) {
      const walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
      let seen = 0;
      let node;
      while ((node = walker.nextNode())) {
        const length = node.nodeValue.length;
        if (inLine <= seen + length) return { node, offset: inLine - seen, index };
        seen += length;
      }
      return { node: el, offset: 0, index };
    }

    function locate(offset) {
      const els = lineEls();
      let remaining = offset;
      for (let i = 0; i < els.length; i++) {
        const length = els[i].textContent.length;
        if (remaining <= length) return place(els[i], remaining, i);
        remaining -= length + 1;
      }
      const lastIndex = els.length - 1;
      return place(els[lastIndex], els[lastIndex].textContent.length, lastIndex);
    }

    function selectionInside() {
      const selection = window.getSelection();
      return selection && selection.rangeCount > 0 && root.contains(selection.anchorNode) && root.contains(selection.focusNode);
    }

    function getOffsets() {
      if (!selectionInside()) return { start: state.last.start, end: state.last.end };
      const selection = window.getSelection();
      const a = toOffset(selection.anchorNode, selection.anchorOffset);
      const b = toOffset(selection.focusNode, selection.focusOffset);
      return { start: Math.min(a, b), end: Math.max(a, b) };
    }

    // The line(s) holding the caret / selection show their Markdown markers. Every character of that line is
    // then visible, so the caret always has a real place to sit (even inside an empty `****` that a toolbar
    // button just made) and what you type lands exactly where the caret is drawn.
    function markActive(first, last) {
      lineEls().forEach((el, index) => el.classList.toggle("active", index >= first && index <= last));
    }

    function updateActive() {
      if (!selectionInside()) {
        markActive(-1, -1);
        return;
      }
      const { start, end } = getOffsets();
      markActive(locate(start).index, locate(end).index);
    }

    function scrollCaretIntoView() {
      const selection = window.getSelection();
      if (!selectionInside()) return;
      const range = selection.getRangeAt(0).cloneRange();
      range.collapse(false);
      let rect = range.getBoundingClientRect();
      if (!rect.height) {
        const el = lineEls()[locate(getOffsets().end).index];
        if (el) rect = el.getBoundingClientRect();
      }
      const box = root.getBoundingClientRect();
      if (rect.bottom > box.bottom - 8) root.scrollTop += rect.bottom - box.bottom + 24;
      else if (rect.top < box.top + 8) root.scrollTop -= box.top - rect.top + 24;
    }

    function select(start, end) {
      const a = locate(start);
      const b = locate(end);
      // Reveal the markers first: a caret placed inside hidden text would make the browser type elsewhere.
      markActive(Math.min(a.index, b.index), Math.max(a.index, b.index));
      const range = document.createRange();
      range.setStart(a.node, a.offset);
      range.setEnd(b.node, b.offset);
      const selection = window.getSelection();
      selection.removeAllRanges();
      selection.addRange(range);
    }

    // --- rendering: only lines whose text (or fence context) changed are rebuilt

    function render(lines) {
      const htmls = renderLines(lines);
      const els = lineEls();
      const sameShape = els.length === state.htmls.length && els.length === htmls.length && els.every((el) => el.classList.contains("ll"));
      if (!sameShape) {
        root.innerHTML = htmls.join("");
      } else {
        const template = document.createElement("template");
        htmls.forEach((html, index) => {
          if (html === state.htmls[index] && els[index].textContent === lines[index]) return;
          template.innerHTML = html;
          els[index].replaceWith(template.content.firstChild);
        });
      }
      state.htmls = htmls;
      root.classList.toggle("is-empty", lines.length === 1 && lines[0] === "");
    }

    // --- history (the browser's own can't cope with us rebuilding lines)

    function commit(next, typing) {
      const previous = state.last;
      if (next.text !== previous.text) {
        const now = Date.now();
        if (!typing || now - state.typedAt > 800 || state.undo.length === 0) {
          state.undo.push(previous);
          if (state.undo.length > 300) state.undo.shift();
        }
        state.typedAt = typing ? now : 0;
        state.redo = [];
        state.last = next;
        if (options.onChange) options.onChange(next.text);
      } else {
        state.last = next;
      }
    }

    function restore(snapshot) {
      render(snapshot.text.split("\n"));
      root.focus({ preventScroll: true });
      select(snapshot.start, snapshot.end);
      state.last = snapshot;
      state.typedAt = 0;
      if (options.onChange) options.onChange(snapshot.text);
      scrollCaretIntoView();
      if (options.onSelect) options.onSelect();
    }

    function undo() {
      if (!state.undo.length) return;
      state.redo.push({ ...state.last, ...getOffsets() });
      restore(state.undo.pop());
    }

    function redo() {
      if (!state.redo.length) return;
      state.undo.push({ ...state.last, ...getOffsets() });
      restore(state.redo.pop());
    }

    // --- changing the document from code (toolbar, Enter, paste, tick boxes)

    function getState() {
      const { start, end } = getOffsets();
      return { text: readLines().join("\n"), start, end };
    }

    // `start`/`end` null: leave the selection alone (a tick box clicked without focusing the editor).
    function applyState(next) {
      const text = String(next.text).replace(/\r\n?/g, "\n");
      render(text.split("\n"));
      if (next.start !== null && next.start !== undefined) {
        root.focus({ preventScroll: true });
        select(next.start, next.end === undefined ? next.start : next.end);
        scrollCaretIntoView();
      }
      commit({ text, start: next.start ?? state.last.start, end: next.end ?? next.start ?? state.last.end }, false);
      if (options.onSelect) options.onSelect();
    }

    function replaceRange(start, end, insert) {
      const { text } = getState();
      const caret = start + insert.length;
      applyState({ text: text.slice(0, start) + insert + text.slice(end), start: caret, end: caret });
    }

    function insertText(insert) {
      const { start, end } = getState();
      replaceRange(start, end, String(insert).replace(/\r\n?/g, "\n"));
    }

    function setText(text) {
      const value = String(text || "").replace(/\r\n?/g, "\n");
      render(value.split("\n"));
      markActive(-1, -1);
      state.undo = [];
      state.redo = [];
      state.last = { text: value, start: 0, end: 0 };
      state.typedAt = 0;
    }

    // --- keys

    // Enter inside inline formatting moves the line break past the closing markers, so the break never cuts a
    // formatted run in two (the phone's withInlineWrapperEnterAdjusted): `**bold|**` + Enter keeps `**bold**`
    // whole and starts the next line after it.
    function lineBreakPoint(text, start) {
      const spans = I.formatSpans(text);
      let at = start;
      for (;;) {
        let closing = null;
        for (const span of spans) if (span.closeStart === at && (!closing || span.closeEnd > closing.closeEnd)) closing = span;
        if (!closing) return at;
        at = closing.closeEnd;
      }
    }

    function handleEnter() {
      const { text, start, end } = getState();
      const lineStart = lineStartOf(text, start);
      let lineEnd = text.indexOf("\n", start);
      if (lineEnd < 0) lineEnd = text.length;
      const line = lineAt(text, lineStart);
      let insert = "\n";

      if (start === end && line && line.kind !== "Code" && line.kind !== "CodeFence") {
        // A list item / quote continues on the next line; Enter on an empty one ends the list.
        const raw = text.slice(lineStart, lineEnd);
        let next = null;
        if (line.kind === "Checklist") next = `${line.indent}- [ ] `;
        else if (line.kind === "Bullet") next = `${line.indent}${raw[line.indent.length]} `;
        else if (line.kind === "Numbered") next = `${line.indent}${Number(line.number) + 1}${raw[line.indent.length + line.number.length]} `;
        else if (line.kind === "Quote") next = "> ";
        if (next !== null && start >= line.contentStart) {
          if (line.contentStart === lineEnd) {
            applyState({ text: text.slice(0, lineStart) + text.slice(lineEnd), start: lineStart, end: lineStart });
            return;
          }
          insert = `\n${next}`;
        }
      }
      const at = start === end ? lineBreakPoint(text, start) : start;
      replaceRange(at, start === end ? at : end, insert);
    }

    // Backspace is done on the Markdown rather than by the browser wherever hidden characters are involved:
    //  - at the start of a line it removes the line break (the browser would merge the two line elements and,
    //    with the previous line's markers hidden, delete one of those hidden marker characters instead);
    //  - right after a date chip it removes the whole chip (its brackets are hidden);
    //  - right after a hidden block marker (the visible start of a bullet / heading / quote / tick-box item)
    //    it removes the marker, turning the line back into plain text.
    function handleBackspace() {
      const { text, start, end } = getState();
      if (start !== end || start === 0) return false;
      const line = S.parseLines(text).find((l) => l.start <= start && start <= l.end);
      if (!line) return false;
      if (start === line.start) {
        applyState({ text: text.slice(0, start - 1) + text.slice(start), start: start - 1, end: start - 1 });
        return true;
      }
      if (line.kind === "Code" || line.kind === "CodeFence") return false;
      const chip = S.parseDocument(text).spans.find((span) => span.kind === "Date" && span.closeEnd === start);
      if (chip) {
        applyState({ text: text.slice(0, chip.openStart) + text.slice(chip.closeEnd), start: chip.openStart, end: chip.openStart });
        return true;
      }
      const hasMarker = ["Heading", "Checklist", "Bullet", "Numbered", "Quote"].includes(line.kind);
      if (hasMarker && start === line.contentStart) {
        applyState({ text: text.slice(0, line.start) + text.slice(line.contentStart), start: line.start, end: line.start });
        return true;
      }
      return false;
    }

    // Delete at the end of a line joins the next line on, for the same reason as Backspace at a line start.
    function handleDelete() {
      const { text, start, end } = getState();
      if (start !== end || text[start] !== "\n") return false;
      applyState({ text: text.slice(0, start) + text.slice(start + 1), start, end: start });
      return true;
    }

    function toggleTask(index) {
      const lines = readLines();
      if (lines[index] === undefined) return;
      lines[index] = lines[index].replace(/^(\s*- \[)([ xX])(\])/, (_m, open, mark, close) => `${open}${mark === " " ? "x" : " "}${close}`);
      const focused = selectionInside();
      const { start, end } = getOffsets();
      applyState({ text: lines.join("\n"), start: focused ? start : null, end: focused ? end : null });
    }

    // --- events

    root.addEventListener("input", () => {
      if (state.composing) return;
      let { start, end } = getOffsets();
      let lines = readLines();
      let text = lines.join("\n");
      // Deleting the last character inside a format leaves an empty pair of markers behind (`**|**`).
      // Like the phone, drop the empty pair instead of leaving invisible Markdown in the note.
      if (text.length < state.last.text.length && start === end) {
        const cleaned = I.withCompleteEmptyWrappersRemoved({ text, start, end });
        if (cleaned.text !== text) {
          text = cleaned.text;
          start = cleaned.start;
          end = cleaned.end;
          lines = text.split("\n");
        }
      }
      render(lines);
      select(start, end);
      commit({ text, start, end }, true);
      if (options.onSelect) options.onSelect();
    });

    root.addEventListener("compositionstart", () => {
      state.composing = true;
    });
    root.addEventListener("compositionend", () => {
      state.composing = false;
      root.dispatchEvent(new Event("input"));
    });

    root.addEventListener("keydown", (event) => {
      if (event.isComposing) return;
      const modifier = event.ctrlKey || event.metaKey;
      const key = event.key.toLowerCase();
      if (event.key === "Enter" && !modifier && !event.altKey) {
        event.preventDefault();
        handleEnter();
      } else if (event.key === "Backspace" && !modifier && !event.altKey && !event.shiftKey) {
        if (handleBackspace()) event.preventDefault();
      } else if (event.key === "Delete" && !modifier && !event.altKey && !event.shiftKey) {
        if (handleDelete()) event.preventDefault();
      } else if (modifier && !event.altKey && key === "z") {
        event.preventDefault();
        if (event.shiftKey) redo();
        else undo();
      } else if (modifier && !event.altKey && key === "y") {
        event.preventDefault();
        redo();
      }
    });

    root.addEventListener("beforeinput", (event) => {
      if (event.inputType === "insertParagraph" || event.inputType === "insertLineBreak") {
        event.preventDefault();
        handleEnter();
      } else if (event.inputType === "historyUndo") {
        event.preventDefault();
        undo();
      } else if (event.inputType === "historyRedo") {
        event.preventDefault();
        redo();
      }
    });

    // Tick boxes toggle on press, without moving the caret.
    root.addEventListener("mousedown", (event) => {
      const box = event.target.closest && event.target.closest(".chk");
      if (!box) return;
      event.preventDefault();
      let el = box;
      while (el && el.parentNode !== root) el = el.parentNode;
      toggleTask(lineEls().indexOf(el));
    });

    // Dropped content would bypass the line structure; text goes in through paste / typing instead.
    ["dragover", "drop"].forEach((name) => root.addEventListener(name, (event) => event.preventDefault()));

    root.addEventListener("blur", () => markActive(-1, -1));

    // A bold / italic / link span is open to typing at its edges, as on the phone: a caret placed at the end
    // of bold text (a click, the arrow keys) continues the bold, and the revealed closing `**` shows which
    // side of it the caret is on; End goes past it. The toolbar's Bold button steps out of the span. A DATE
    // CHIP is one unit, also as on the phone: a caret that
    // lands at the end of its text is moved past its `](date:...)` tail and one at the start before the `[`,
    // so typing beside a chip never goes inside it.
    function settleCaretAtDateChip() {
      const selection = window.getSelection();
      if (!selection.isCollapsed || !selection.anchorNode) return false;
      const chip = selection.anchorNode.parentElement && selection.anchorNode.parentElement.closest(".dchip");
      if (!chip || !root.contains(chip)) return false;
      const range = document.createRange();
      range.setStart(chip, 0);
      range.setEnd(selection.anchorNode, selection.anchorOffset);
      const within = range.toString().length;
      const offset = toOffset(selection.anchorNode, selection.anchorOffset);
      let target = offset;
      if (within === chip.textContent.length && chip.nextElementSibling) target = offset + chip.nextElementSibling.textContent.length;
      else if (within === 0 && chip.previousElementSibling) target = offset - chip.previousElementSibling.textContent.length;
      if (target === offset) return false;
      select(target, target);
      return true;
    }

    const onSelectionChange = () => {
      if (!selectionInside()) return;
      if (settleCaretAtDateChip()) return; // select() fires this handler again, now outside the chip
      updateActive();
      const { start, end } = getOffsets();
      state.last = { ...state.last, start, end }; // so undo restores the caret from before a burst of typing
      if (options.onSelect) options.onSelect();
    };
    document.addEventListener("selectionchange", onSelectionChange);

    setText("");

    return {
      getText: () => readLines().join("\n"),
      getState,
      setText,
      applyState,
      replaceRange,
      insertText,
      select: (start, end) => {
        root.focus({ preventScroll: true });
        select(start, end === undefined ? start : end);
      },
      focus: () => root.focus({ preventScroll: true }),
      undo,
      redo,
      destroy: () => document.removeEventListener("selectionchange", onSelectionChange),
      // exposed for tests
      _renderLines: renderLines,
    };
  }

  window.LiveEdit = { create, inlineHtml, renderLines };
})();
