/*
 * The phone's inline-formatting toolbar logic, ported to JavaScript line for line: what tapping Bold, Italic,
 * Underline, Strikethrough or Code writes into the Markdown, and which of those formats are "on" at the caret.
 * Ported from ui/edit/MarkdownInlineWrapping.kt, MarkdownSelectionFormatting.kt, MarkdownWrapperSpans.kt and
 * the isFormatActive / toggle functions of MarkdownEditBuffer.kt. It sits on mdsyntax.js (the phone's parser),
 * and it is checked against the real Kotlin code on tens of thousands of generated cases, so keep it in step.
 *
 * A value is { text, start, end } with start <= end (the web editor never has a reversed selection).
 */
(() => {
  "use strict";

  const S = typeof module === "object" && module.exports ? require("./mdsyntax.js") : window.MDSyntax;

  const FORMAT_MARKERS = {
    bold: ["**", "**", "BOLD"],
    italic: ["*", "*", "ITALIC"],
    underline: ["<u>", "</u>", "UNDERLINE"],
    strike: ["~~", "~~", "STRIKETHROUGH"],
    code: ["`", "`", "INLINE_CODE"],
  };
  const FORMAT_OF_OPEN = { "**": "BOLD", "*": "ITALIC", "<u>": "UNDERLINE", "~~": "STRIKETHROUGH" };
  const EMPTY_WRAPPERS = [
    ["***", "***"],
    ["**", "**"],
    ["<u>", "</u>"],
    ["~~", "~~"],
    ["`", "`"],
    ["*", "*"],
  ];

  const clamp = (value, low, high) => Math.min(Math.max(value, low), high);
  const removeRange = (text, from, to) => text.slice(0, from) + text.slice(to);
  const trimEndLength = (text) => {
    let end = text.length;
    while (end > 0 && S.isWhitespace(text[end - 1])) end--;
    return end;
  };

  // ------------------------------------------------------------------------ MarkdownWrapperSpans.kt

  /** Inline spans expanded to one range per individually toggleable format (plus atomic date chips). */
  function formatSpans(source) {
    const out = [];
    const formatsOf = {
      Bold: ["BOLD"],
      Italic: ["ITALIC"],
      BoldItalic: ["BOLD", "ITALIC"],
      Underline: ["UNDERLINE"],
      Strikethrough: ["STRIKETHROUGH"],
      Code: ["INLINE_CODE"],
      Link: [],
    };
    for (const span of S.parseDocument(source).spans) {
      const base = { openStart: span.openStart, openEnd: span.openEnd, closeStart: span.closeStart, closeEnd: span.closeEnd };
      if (span.kind === "Date") out.push({ ...base, format: null, isAtomicDate: true });
      else formatsOf[span.kind].forEach((format) => out.push({ ...base, format, isAtomicDate: false }));
    }
    return out;
  }

  function lineStartBefore(source, cursor) {
    const bounded = clamp(cursor, 0, source.length);
    if (bounded === 0) return 0;
    const newline = source.lastIndexOf("\n", bounded - 1);
    return newline < 0 ? 0 : newline + 1;
  }

  function withCompleteEmptyWrappersRemoved(value) {
    let text = value.text;
    let cursor = clamp(value.start, 0, text.length);
    for (;;) {
      const wrapper = EMPTY_WRAPPERS.find(
        ([open, close]) => cursor >= open.length && text.substring(cursor - open.length, cursor) === open && text.startsWith(close, cursor),
      );
      if (!wrapper) break;
      text = removeRange(text, cursor - wrapper[0].length, cursor + wrapper[1].length);
      cursor -= wrapper[0].length;
    }
    return text === value.text ? value : { text, start: cursor, end: cursor };
  }

  // ------------------------------------------------------------------- MarkdownInlineWrapping.kt

  function withSelectionSurrounded(value, open, close) {
    const cleaned = withSelectedEmptyWrappersRemoved(value);
    const source = cleaned.text;
    const spans = formatSpans(source);
    const rawStart = clamp(cleaned.start, 0, source.length);
    const rawEnd = clamp(cleaned.end, rawStart, source.length);
    const adjusted = adjustedSelectionBoundaries(source, spans, rawStart, rawEnd);
    const start = adjusted.start;
    const end = adjusted.end;
    if (start === end) {
      const adjacentOpening = spans.find((span) => span.openStart === start && source.substring(span.openStart, span.openEnd) === open);
      if (adjacentOpening) {
        // Enabling the same format immediately before its existing opener can reuse that opener.
        // Adding an empty * pair here would turn *Word* into ***Word*.
        return { text: cleaned.text, start: adjacentOpening.openEnd, end: adjacentOpening.openEnd };
      }
    }
    // A triple delimiter represents two independently toggleable formats. Removing one
    // must preserve the other's markers, including when the wrapper is still empty.
    const combined = spans.find(
      (span) =>
        span.openEnd - span.openStart === 3 &&
        source.startsWith("***", span.openStart) &&
        ((start === span.openEnd && end === span.closeStart) || (start === span.openStart && end === span.closeEnd)),
    );
    if ((open === "*" || open === "**") && combined) {
      const remaining = "*".repeat(3 - open.length);
      const content = source.substring(combined.openEnd, combined.closeStart);
      const updatedText = source.slice(0, combined.openStart) + remaining + content + remaining + source.slice(combined.closeEnd);
      const contentStart = combined.openStart + remaining.length;
      return { text: updatedText, start: contentStart, end: contentStart + content.length };
    }
    const emptyEnclosingWrapper = spans.find(
      (span) =>
        start === end &&
        start >= span.openEnd &&
        start <= span.closeStart &&
        source.substring(span.openStart, span.openEnd) === open &&
        withCompleteEmptyWrappersRemoved({ text: source.substring(span.openEnd, span.closeStart), start: start - span.openEnd, end: start - span.openEnd }).text === "",
    );
    if (emptyEnclosingWrapper) {
      const updatedText = removeRange(removeRange(source, emptyEnclosingWrapper.closeStart, emptyEnclosingWrapper.closeEnd), emptyEnclosingWrapper.openStart, emptyEnclosingWrapper.openEnd);
      return { text: updatedText, start: start - open.length, end: start - open.length };
    }
    if (start === end) {
      const splitValue = valueWithActiveFormatSplitAtCursor(source, spans, open, close, start);
      if (splitValue) return splitValue;
    }
    const externalWrapper = externalWrapperRange(source, start, end, open, close);
    if (externalWrapper) {
      const updatedText = removeRange(removeRange(source, externalWrapper.closeStart, externalWrapper.closeEnd), externalWrapper.openStart, externalWrapper.openEnd);
      return { text: updatedText, start: externalWrapper.openStart, end: externalWrapper.closeStart - open.length };
    }

    // Cursor sits right before this wrapper's own close marker (e.g. toggling Bold off right
    // after typing the bolded text) - reuse the existing marker instead of inserting a
    // redundant one, which would otherwise leave a broken run of markers behind. Preserve
    // the command's existing serialization policy: trailing spaces move outside a wrapper
    // when the user explicitly ends that format, even though saved rendering accepts them.
    if (start === end && source.startsWith(close, start)) {
      const lineStart = lineStartBefore(source, start);
      const lineBeforeCursor = source.substring(lineStart, start);
      const trimmedLength = lineBeforeCursor.length - trimEndLength(lineBeforeCursor);
      const normalizedSource = removeRange(source, start - trimmedLength, start);
      const wanted = FORMAT_OF_OPEN[open] || (open === "`" ? "INLINE_CODE" : null);
      const closingSpan = formatSpans(normalizedSource).find((span) => span.closeStart === start - trimmedLength && wanted !== null && span.format === wanted);
      if (closingSpan) {
        const contentEnd = start - (lineBeforeCursor.length - trimEndLength(lineBeforeCursor));
        const updatedText = source.substring(0, contentEnd) + close + source.substring(contentEnd, start) + source.substring(start + close.length);
        return { text: updatedText, start: start + close.length, end: start + close.length };
      }
    }

    const selectedText = source.substring(start, end);
    if (hasExactWrapper(selectedText, open, close)) {
      const replacement = selectedText.substring(open.length, selectedText.length - close.length);
      return { text: source.slice(0, start) + replacement + source.slice(end), start, end: start + replacement.length };
    }

    // Emphasis cannot open directly before whitespace. Keep selected leading spaces
    // outside the new markers; a whitespace-only selection primes an empty format.
    let leadingLength = 0;
    if (open !== "<u>") while (leadingLength < selectedText.length && S.isWhitespace(selectedText[leadingLength])) leadingLength++;
    const leadingWhitespace = selectedText.substring(0, leadingLength);
    const content = selectedText.substring(leadingLength);
    const replacement = leadingWhitespace + open + content + close;
    const updatedText = source.slice(0, start) + replacement + source.slice(end);
    const contentStart = start + leadingWhitespace.length + open.length;
    return { text: updatedText, start: contentStart, end: contentStart + content.length };
  }

  function withSelectedEmptyWrappersRemoved(value) {
    if (value.start === value.end) return value;
    const syntax = S.parseDocument(value.text);
    const projection = S.projection(value.text, syntax.spans);
    const removed = new Array(value.text.length).fill(false);
    for (const span of syntax.spans) {
      if (span.openStart >= value.start && span.closeEnd <= value.end && projection.visibleOffsets[span.openEnd] === projection.visibleOffsets[span.closeStart]) {
        for (let i = span.openStart; i < span.closeEnd; i++) removed[i] = true;
      }
    }
    if (!removed.some(Boolean)) return value;
    let start = value.start;
    for (let i = 0; i < value.start; i++) if (removed[i]) start--;
    let end = value.end;
    for (let i = 0; i < value.end; i++) if (removed[i]) end--;
    let text = "";
    for (let i = 0; i < value.text.length; i++) if (!removed[i]) text += value.text[i];
    return { text, start, end };
  }

  /** Splits the run of open/close the cursor sits inside, so the format ends at the cursor. */
  function valueWithActiveFormatSplitAtCursor(source, spans, open, close, cursor) {
    const format = FORMAT_OF_OPEN[open] || "INLINE_CODE";
    const target = spans.find((span) => span.format === format && cursor >= span.openEnd && cursor <= span.closeStart);
    if (!target) return null;
    const seen = new Set();
    const inner = spans
      .filter((span) => span.openStart > target.openStart && span.closeEnd <= target.closeEnd && cursor >= span.openEnd && cursor <= span.closeStart)
      .filter((span) => (seen.has(span.openStart) ? false : seen.add(span.openStart)))
      .sort((a, b) => a.openStart - b.openStart);
    // The existing end-of-run path also moves trailing spaces outside the closing marker.
    if (inner.length === 0 && cursor === target.closeStart) return null;

    const sum = (list, f) => list.reduce((total, item) => total + f(item), 0);
    const leftInner = inner.filter((span) => cursor - span.openEnd > sum(inner.filter((o) => o.openStart > span.openStart), (o) => o.openEnd - o.openStart));
    const rightInner = inner.filter((span) => span.closeStart - cursor > sum(inner.filter((o) => o.openStart > span.openStart), (o) => o.closeEnd - o.closeStart));
    const hasLeft = cursor - target.openEnd > sum(inner, (o) => o.openEnd - o.openStart);
    const hasRight = target.closeStart - cursor > sum(inner, (o) => o.closeEnd - o.closeStart);
    let prefix = source.substring(0, cursor);
    inner
      .filter((span) => !leftInner.includes(span))
      .reverse()
      .forEach((span) => {
        prefix = removeRange(prefix, span.openStart, span.openEnd);
      });
    if (!hasLeft) prefix = removeRange(prefix, target.openEnd - open.length, target.openEnd);
    let suffix = source.substring(cursor);
    const removedClosers = inner.filter((span) => !rightInner.includes(span)).map((span) => [span.closeStart, span.closeEnd]);
    if (!hasRight) removedClosers.push([target.closeStart, target.closeStart + close.length]);
    removedClosers
      .sort((a, b) => b[0] - a[0])
      .forEach(([from, to]) => {
        suffix = removeRange(suffix, from - cursor, to - cursor);
      });
    const leftClose = [...leftInner].reverse().map((span) => source.substring(span.closeStart, span.closeEnd)).join("") + (hasLeft ? close : "");
    const middleOpen = inner.map((span) => source.substring(span.openStart, span.openEnd)).join("");
    const middleClose = [...inner].reverse().map((span) => source.substring(span.closeStart, span.closeEnd)).join("");
    const rightOpen = (hasRight ? open : "") + rightInner.map((span) => source.substring(span.openStart, span.openEnd)).join("");
    const caret = prefix.length + leftClose.length + middleOpen.length;
    return { text: prefix + leftClose + middleOpen + middleClose + rightOpen + suffix, start: caret, end: caret };
  }

  function externalWrapperRange(source, start, end, open, close) {
    const openStart = start - open.length;
    const closeEnd = end + close.length;
    if (openStart < 0 || closeEnd > source.length || source.substring(openStart, start) !== open || source.substring(end, closeEnd) !== close) return null;
    if (!isExactDelimiterBoundary(source, openStart, start, end, closeEnd, open)) return null;
    return { openStart, openEnd: start, closeStart: end, closeEnd };
  }

  function isExactDelimiterBoundary(source, openStart, openEnd, closeStart, closeEnd, marker) {
    if (marker !== "*") return true;
    return (
      source[openStart - 1] !== "*" && (openEnd === closeStart || (source[openEnd] !== "*" && source[closeStart - 1] !== "*")) && source[closeEnd] !== "*"
    );
  }

  function hasExactWrapper(text, open, close) {
    if (text.length < open.length + close.length || !text.startsWith(open) || !text.endsWith(close)) return false;
    if (open !== "*") return true;
    return text[open.length] !== "*" && text[text.length - close.length - 1] !== "*";
  }

  function adjustedSelectionBoundaries(source, spans, start, end) {
    if (start === end) return { start, end: start };
    const markers = new Array(source.length).fill(false);
    for (const span of spans) {
      for (let i = span.openStart; i < span.openEnd; i++) markers[i] = true;
      for (let i = span.closeStart; i < span.closeEnd; i++) markers[i] = true;
    }
    let adjustedStart = start;
    let adjustedEnd = end;
    while (adjustedStart < adjustedEnd && markers[adjustedStart]) adjustedStart++;
    while (adjustedEnd > adjustedStart && markers[adjustedEnd - 1]) adjustedEnd--;
    return { start: adjustedStart, end: Math.max(adjustedStart, adjustedEnd) };
  }

  // -------------------------------------------------------------- MarkdownSelectionFormatting.kt

  function selectionContent(source) {
    const syntax = S.parseDocument(source);
    const projection = S.projection(source, syntax.spans);
    const length = projection.text.length;
    // Four bits per visible character retain overlapping styles: bold=1, italic=2, underline=4, strikethrough=8.
    const formats = new Array(length).fill(0);
    const links = new Array(length).fill(null);
    const code = new Array(length).fill(false);
    const bitOf = { Bold: 1, Italic: 2, BoldItalic: 3, Underline: 4, Strikethrough: 8 };
    for (const span of syntax.spans) {
      const bit = bitOf[span.kind] || 0;
      for (let index = projection.visibleOffsets[span.openEnd]; index < projection.visibleOffsets[span.closeStart]; index++) {
        formats[index] |= bit;
        if (span.kind === "Link" || span.kind === "Date") links[index] = span.url;
        if (span.kind === "Code") code[index] = true;
      }
    }
    return { syntax, projection, formats, links, code };
  }

  /** Rebuild only affected lines when inserting raw delimiters would cross existing wrappers. */
  function preserveSelectionFormatting(before, candidate, marker) {
    const bit = { "**": 1, "*": 2, "<u>": 4, "~~": 8 }[marker];
    if (bit === undefined) return candidate;
    if (before.start === before.end) return candidate;
    const original = selectionContent(before.text);
    const start = original.projection.visibleOffsets[before.start];
    const end = original.projection.visibleOffsets[before.end];
    if (start === end) return candidate;
    let remove = false;
    {
      let any = false;
      let all = true;
      for (let index = start; index < end; index++) {
        if (S.isWhitespace(original.projection.text[index])) continue;
        any = true;
        if ((original.formats[index] & bit) === 0) all = false;
      }
      remove = any && all;
    }
    for (let index = start; index < end; index++) {
      original.formats[index] = remove ? original.formats[index] & ~bit : original.formats[index] | bit;
    }
    const updated = selectionContent(candidate.text);
    if (original.projection.text === updated.projection.text) {
      let same = true;
      for (let it = 0; it < original.formats.length; it++) {
        if (!(S.isWhitespace(original.projection.text[it]) || original.formats[it] === updated.formats[it])) {
          same = false;
          break;
        }
      }
      if (same) return candidate;
    }

    const sourceOffsets = new Array(original.projection.text.length).fill(0);
    let result = "";
    for (const line of original.syntax.lines) {
      const visibleStart = original.projection.visibleOffsets[line.contentStart];
      const visibleEnd = original.projection.visibleOffsets[line.end];
      const affected = start < visibleEnd && end > visibleStart && line.kind !== "Code" && line.kind !== "CodeFence";
      if (!affected) {
        const outputStart = result.length;
        result += before.text.substring(line.start, line.end);
        for (let index = original.projection.visibleOffsets[line.start]; index < visibleEnd; index++) {
          sourceOffsets[index] = outputStart + original.projection.sourceOffsets[index] - line.start;
        }
      } else {
        const outputStart = result.length;
        result += before.text.substring(line.start, line.contentStart);
        for (let index = original.projection.visibleOffsets[line.start]; index < visibleStart; index++) {
          sourceOffsets[index] = outputStart + original.projection.sourceOffsets[index] - line.start;
        }
        // Whitespace at the edge of emphasis must sit outside its delimiters, especially
        // when another unformatted word follows the closing marker without punctuation.
        for (const formatBit of [1, 2, 8]) {
          let index = visibleStart;
          while (index < visibleEnd) {
            if ((original.formats[index] & formatBit) === 0) {
              index++;
              continue;
            }
            const runStart = index;
            while (index < visibleEnd && (original.formats[index] & formatBit) !== 0) index++;
            let contentStart = runStart;
            let contentEnd = index;
            while (contentStart < contentEnd && S.isWhitespace(original.projection.text[contentStart])) contentStart++;
            while (index < visibleEnd && contentEnd > contentStart && S.isWhitespace(original.projection.text[contentEnd - 1])) contentEnd--;
            for (let space = runStart; space < contentStart; space++) original.formats[space] &= ~formatBit;
            for (let space = contentEnd; space < index; space++) original.formats[space] &= ~formatBit;
          }
        }
        const formatEnds = new Map();
        for (const formatBit of [1, 2, 8, 4]) {
          const ends = new Array(visibleEnd - visibleStart + 1).fill(0);
          for (let index = visibleEnd - 1; index >= visibleStart; index--) {
            const offset = index - visibleStart;
            ends[offset] = (original.formats[index] & formatBit) !== 0 ? Math.max(index + 1, ends[offset + 1]) : index;
          }
          formatEnds.set(formatBit, ends);
        }
        let openTokens = [];
        for (let index = visibleStart; index < visibleEnd; index++) {
          const formats = original.formats[index];
          const tokens = [];
          if (original.links[index] !== null) tokens.push(["[", `](${original.links[index]})`]);
          // Keep the longest continuing format outside shorter ones. Otherwise
          // ending bold while italic continues can join closers/openers into ****.
          const order = [...formatEnds.keys()].sort((a, b) => formatEnds.get(b)[index - visibleStart] - formatEnds.get(a)[index - visibleStart]);
          for (const formatBit of order) {
            if ((formats & formatBit) === 0) continue;
            tokens.push(formatBit === 1 ? ["**", "**"] : formatBit === 2 ? ["*", "*"] : formatBit === 8 ? ["~~", "~~"] : ["<u>", "</u>"]);
          }
          if (original.code[index]) tokens.push(["`", "`"]);
          let shared = 0;
          while (shared < Math.min(openTokens.length, tokens.length) && openTokens[shared][0] === tokens[shared][0] && openTokens[shared][1] === tokens[shared][1]) shared++;
          for (let closing = openTokens.length - 1; closing >= shared; closing--) result += openTokens[closing][1];
          for (let opening = shared; opening < tokens.length; opening++) result += tokens[opening][0];
          sourceOffsets[index] = result.length;
          result += original.projection.text[index];
          openTokens = tokens;
        }
        for (const token of [...openTokens].reverse()) result += token[1];
      }
      if (line.end < before.text.length) {
        sourceOffsets[visibleEnd] = result.length;
        result += "\n";
      }
    }
    return { text: result, start: sourceOffsets[start], end: sourceOffsets[end - 1] + 1 };
  }

  // -------------------------------------------------------------------------- MarkdownEditBuffer.kt

  /** Tap a format button: the phone's `surroundSelection`. kind is bold | italic | underline | strike | code. */
  function toggle(kind, value) {
    const [open, close] = FORMAT_MARKERS[kind];
    const surrounded = withSelectionSurrounded(value, open, close);
    return preserveSelectionFormatting(value, surrounded, open);
  }

  function isFormatActiveIn(text, selectionStart, selectionEnd, format, spans) {
    const all = spans || formatSpans(text);
    if (selectionStart === selectionEnd) {
      return all.some((span) => span.format === format && selectionStart >= span.openEnd && selectionStart <= span.closeStart);
    }
    return all.some(
      (span) =>
        span.format === format &&
        ((selectionStart >= span.openEnd && selectionEnd <= span.closeStart) || (selectionStart === span.openStart && selectionEnd === span.closeEnd)),
    );
  }

  function isFormatActive(value, format) {
    const text = value.text;
    const start = clamp(value.start, 0, text.length);
    const end = clamp(value.end, start, text.length);
    const spans = formatSpans(text);
    if (isFormatActiveIn(text, start, end, format, spans)) return true;
    // A collapsed cursor inside a bare run of asterisks is ambiguous from the raw characters alone; probe
    // with a placeholder character inserted at the cursor, mirroring what typing would resolve to.
    if (start === end && text[start - 1] === "*" && text[start] === "*") {
      const probe = text.substring(0, start) + "\u0000" + text.substring(start);
      return isFormatActiveIn(probe, start, start, format);
    }
    return false;
  }

  /** Which inline formats are on at the selection: { bold, italic, underline, strike, code }. */
  function active(value) {
    const flags = {};
    for (const [kind, [, , format]] of Object.entries(FORMAT_MARKERS)) flags[kind] = isFormatActive(value, format);
    return flags;
  }

  const api = { toggle, active, formatSpans, withSelectionSurrounded, preserveSelectionFormatting, withCompleteEmptyWrappersRemoved };
  if (typeof module === "object" && module.exports) module.exports = api;
  else window.MDInline = api;
})();
