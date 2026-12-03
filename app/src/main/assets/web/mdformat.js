/*
 * Formatting commands for the note editor's toolbar. Pure text-in / text-out functions over a textarea's
 * { text, start, end } selection, so they can be tested without a page.
 *
 * Inline formats (bold, italic, underline, strikethrough, code) are the phone's own logic, ported line for line
 * in mdinline.js and checked against the Kotlin original, so tapping a button writes exactly what the phone
 * writes. Block formats (headings, lists, quote, code block), links and date chips are done here, on top of
 * the phone's parser (mdsyntax.js).
 *
 * One deliberate difference: a list / heading / quote button is a plain toggle (press it on a line that already
 * has that format and it comes off); on the phone, pressing a list button again nests the item.
 */
(() => {
  "use strict";

  const S = typeof module === "object" && module.exports ? require("./mdsyntax.js") : window.MDSyntax;
  const I = typeof module === "object" && module.exports ? require("./mdinline.js") : window.MDInline;

  const INLINE_IDS = ["bold", "italic", "underline", "strike", "code"];
  const LIST_KINDS = ["bullet", "task", "number"];
  const BLOCK_KIND = { Heading: "heading", Checklist: "task", Bullet: "bullet", Numbered: "number", Quote: "quote" };
  const HAS_SCHEME = /^[a-z][a-z0-9+.-]*:/i;

  // ----------------------------------------------------------------------------- line formats

  // A line's block format as { kind, level, indent, prefixLen }; kind is "text" for a plain line.
  function describeLine(line) {
    const kind = BLOCK_KIND[line.kind];
    if (!kind) return { kind: "text", level: 0, indent: "", prefixLen: 0 };
    return { kind, level: line.headingLevel, indent: kind === "quote" || kind === "heading" ? "" : line.indent, prefixLen: line.contentStart - line.start };
  }

  // The lines the selection touches. A selection that ends right after a line break does not take the next line.
  function selectedLines(state) {
    const { text, start, end } = state;
    const last = end > start && text[end - 1] === "\n" ? end - 1 : end;
    return S.parseLines(text).filter((line) => line.start <= last && line.end >= start);
  }

  // Where a caret goes when its line's marker changes: text after the marker moves with the marker; a
  // caret on or inside the old marker lands just after the new one.
  function mapPosition(position, line, oldPrefix, newPrefix, newLength) {
    if (position > line.end) return position + newLength - (line.end - line.start);
    if (position < line.start) return position;
    const offset = position - line.start;
    return line.start + (offset <= oldPrefix ? newPrefix : offset - oldPrefix + newPrefix);
  }

  // Swaps each target line's text for its replacement, keeping the caret / selection where it was.
  // `prefixes[i]` is [old marker length, new marker length] for that line.
  function rewriteLines(state, targets, replacements, prefixes) {
    let { text, start, end } = state;
    for (let i = targets.length - 1; i >= 0; i--) {
      const line = targets[i];
      const replacement = replacements[i];
      const [oldPrefix, newPrefix] = prefixes[i];
      text = text.slice(0, line.start) + replacement + text.slice(line.end);
      start = mapPosition(start, line, oldPrefix, newPrefix, replacement.length);
      end = mapPosition(end, line, oldPrefix, newPrefix, replacement.length);
    }
    return { text, start, end };
  }

  function setBlock(kind, level, state) {
    const lines = selectedLines(state).filter((line) => line.kind !== "Code" && line.kind !== "CodeFence");
    const textOf = (line) => state.text.slice(line.start, line.end);
    // Blank lines between the lines of a multi-line selection stay blank.
    const targets = lines.length > 1 ? lines.filter((line) => textOf(line).trim() !== "") : lines;
    if (!targets.length) return null;

    const described = targets.map(describeLine);
    const alreadyThat = described.every((p) => p.kind === kind && (kind !== "heading" || p.level === level));
    let number = 0;
    const replacements = targets.map((line, index) => {
      const p = described[index];
      const content = textOf(line).slice(p.prefixLen);
      if (alreadyThat) return content;
      // A list item keeps its indent when it only changes to another kind of list item.
      const indent = LIST_KINDS.includes(p.kind) && LIST_KINDS.includes(kind) ? p.indent : "";
      switch (kind) {
        case "heading":
          return `${"#".repeat(level)} ${content}`;
        case "bullet":
          return `${indent}- ${content}`;
        case "task":
          return `${indent}- [ ] ${content}`;
        case "number":
          return `${indent}${++number}. ${content}`;
        default:
          return `> ${content}`;
      }
    });
    const prefixes = targets.map((line, index) => {
      const content = textOf(line).slice(described[index].prefixLen);
      return [described[index].prefixLen, replacements[index].length - content.length];
    });
    return rewriteLines(state, targets, replacements, prefixes);
  }

  function toggleCodeBlock(state) {
    const { text, start, end } = state;
    const before = text.slice(0, start);
    const after = text.slice(end);
    const selected = text.slice(start, end);
    if (before.endsWith("```\n") && after.startsWith("\n```")) {
      return { text: before.slice(0, -4) + selected + after.slice(4), start: start - 4, end: end - 4 };
    }
    const lead = before === "" || before.endsWith("\n") ? "" : "\n";
    const trail = after === "" || after.startsWith("\n") ? "" : "\n";
    const innerStart = start + lead.length + 4;
    return {
      text: `${before}${lead}\`\`\`\n${selected}\n\`\`\`${trail}${after}`,
      start: innerStart,
      end: innerStart + selected.length,
    };
  }

  // ----------------------------------------------------------------------------- links and dates

  // The link / date chip the selection sits in (or covers), by the phone's parser.
  function spanAt(state, kind) {
    return S.parseDocument(state.text).spans.find((span) => span.kind === kind && state.start >= span.openStart && state.end <= span.closeEnd) || null;
  }

  function linkAt(state) {
    const span = spanAt(state, "Link");
    return span && { from: span.openStart, to: span.closeEnd, label: state.text.slice(span.openEnd, span.closeStart), url: span.url };
  }

  function dateAt(state) {
    const span = spanAt(state, "Date");
    return span && { from: span.openStart, to: span.closeEnd, label: state.text.slice(span.openEnd, span.closeStart), iso: span.url.trim().slice(S.DATE_SCHEME.length) };
  }

  // Like the phone, an address with no scheme gets https://.
  function normalizeUrl(raw) {
    const url = String(raw).trim();
    return !url || HAS_SCHEME.test(url) ? url : `https://${url}`;
  }

  function insertLink(state, rawUrl) {
    const url = normalizeUrl(rawUrl);
    if (!url) return null;
    const existing = linkAt(state);
    const { text } = state;
    if (existing) {
      const replacement = `[${existing.label}](${url})`;
      const caret = existing.from + replacement.length;
      return { text: text.slice(0, existing.from) + replacement + text.slice(existing.to), start: caret, end: caret };
    }
    const label = text.slice(state.start, state.end) || url;
    return {
      text: `${text.slice(0, state.start)}[${label}](${url})${text.slice(state.end)}`,
      start: state.start + 1,
      end: state.start + 1 + label.length,
    };
  }

  function insertDate(state, iso, label) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(iso || "")) return null;
    const chip = `[${label || iso}](date:${iso})`;
    const existing = dateAt(state);
    const from = existing ? existing.from : state.start;
    const to = existing ? existing.to : state.end;
    return { text: state.text.slice(0, from) + chip + state.text.slice(to), start: from + chip.length, end: from + chip.length };
  }

  // ----------------------------------------------------------------------------- public

  const BLOCKS = { h1: ["heading", 1], h2: ["heading", 2], h3: ["heading", 3], bullet: ["bullet", 0], number: ["number", 0], task: ["task", 0], quote: ["quote", 0] };

  /** Runs one toolbar command. Returns the new { text, start, end }, or null when it changes nothing. */
  function apply(id, state, extra = {}) {
    if (INLINE_IDS.includes(id)) return I.toggle(id, state);
    if (BLOCKS[id]) return setBlock(BLOCKS[id][0], BLOCKS[id][1], state);
    if (id === "codeblock") return toggleCodeBlock(state);
    if (id === "link") return insertLink(state, extra.url);
    if (id === "date") return insertDate(state, extra.iso, extra.label);
    return null;
  }

  /** Which commands are "on" at the selection (to light the toolbar buttons up). */
  function active(state) {
    const on = { ...I.active(state) };
    const lines = selectedLines(state);
    on.codeblock = lines.some((line) => line.kind === "Code" || line.kind === "CodeFence");
    const described = lines.filter((line) => line.kind !== "Code" && line.kind !== "CodeFence").map(describeLine);
    if (described.length && described[0].kind !== "text" && described.every((p) => p.kind === described[0].kind && p.level === described[0].level)) {
      on[described[0].kind === "heading" ? `h${described[0].level}` : described[0].kind] = true;
    }
    on.link = Boolean(linkAt(state));
    on.date = Boolean(dateAt(state));
    return on;
  }

  const api = { apply, active, linkAt, dateAt, normalizeUrl };
  if (typeof module === "object" && module.exports) module.exports = api;
  else window.MDFormat = api;
})();
