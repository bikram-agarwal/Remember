/*
 * The phone's Markdown parser, ported to JavaScript line for line (ui/common/MarkdownSyntax.kt and
 * MarkdownInlineParsing.kt), so the browser reads a note EXACTLY as the phone does: the same line kinds,
 * the same inline spans, nested emphasis resolved by the same delimiter-run matching. The viewer, the
 * live editor and the toolbar all share this one parser, and it is checked against the real Kotlin one
 * on thousands of generated inputs (see the project notes), so keep the two in step.
 *
 * Source ranges are half-open and always refer to the unchanged Markdown string. A span is
 *   { kind, openStart, openEnd, closeStart, closeEnd, url }
 * where [openStart, openEnd) and [closeStart, closeEnd) are the hidden marker characters and
 * [openEnd, closeStart) is the formatted content. kind is one of
 *   Code | Underline | Strikethrough | BoldItalic | Bold | Italic | Link | Date.
 * A line is { start, end, contentStart, kind, indent, number, checked, headingLevel } with kind one of
 *   Plain | Heading | Checklist | Bullet | Numbered | Quote | Rule | CodeFence | Code.
 */
(() => {
  "use strict";

  const DATE_SCHEME = "date:";

  // Java's \s (without the Unicode flag) is exactly these six characters.
  const JWS = "[ \\t\\n\\x0B\\f\\r]";
  const HEADING_RE = new RegExp(`^(#{1,3})${JWS}+(.*)$`);
  const CHECKLIST_RE = new RegExp(`^(${JWS}*)- \\[([ xX])\\]${JWS}+(.*)$`);
  const BULLET_RE = new RegExp(`^(${JWS}*)[-*+]${JWS}+(.*)$`);
  const NUMBERED_RE = new RegExp(`^(${JWS}*)(\\d+)[.)]${JWS}+(.*)$`);
  const QUOTE_RE = new RegExp(`^${JWS}*>${JWS}?(.*)$`);
  // Only dash rules are supported: star runs remain available for in-progress emphasis.
  const RULE_RE = /^ {0,3}-{3,}[ \t]*$/;
  const FENCE_RE = new RegExp(`^${JWS}*\`\`\`${JWS}*$`);
  const LINK_SOURCE = "\\[([^\\]\\r\\n]+)]\\(([^)\\r\\n]+)\\)";
  const DATE_TARGET_RE = /^date:(\d{4}-\d{2}-\d{2})$/;

  // Kotlin's Char.isWhitespace(): Unicode whitespace plus separators, plus the four ASCII separators.
  const WHITESPACE_CODES = new Set([9, 10, 11, 12, 13, 32, 0x1c, 0x1d, 0x1e, 0x1f, 0xa0, 0x1680, 0x2028, 0x2029, 0x202f, 0x205f, 0x3000]);
  for (let code = 0x2000; code <= 0x200a; code++) WHITESPACE_CODES.add(code);
  const isWhitespace = (ch) => ch !== undefined && ch.length === 1 && WHITESPACE_CODES.has(ch.charCodeAt(0));
  // CharCategory punctuation or symbol (P* and S*).
  const PUNCT_CHAR = /^[\p{P}\p{S}]$/u;
  const isPunctuation = (ch) => ch !== undefined && PUNCT_CHAR.test(ch);

  const startsWithAt = (source, marker, index, ignoreCase = false) => {
    if (index < 0 || index + marker.length > source.length) return false;
    const part = source.substr(index, marker.length);
    return ignoreCase ? part.toLowerCase() === marker.toLowerCase() : part === marker;
  };

  // ---------------------------------------------------------------------------------------- lines

  function parseLine(line, start = 0, inCodeBlock = false) {
    const end = start + line.length;
    const make = (kind, contentStart, extra = {}) => ({
      start,
      end,
      contentStart,
      kind,
      indent: "",
      number: "",
      checked: false,
      headingLevel: 0,
      ...extra,
    });
    if (FENCE_RE.test(line)) return make("CodeFence", end);
    if (inCodeBlock) return make("Code", start);
    if (RULE_RE.test(line)) return make("Rule", end);
    let m = HEADING_RE.exec(line);
    if (m) return make("Heading", start + line.length - m[2].length, { headingLevel: m[1].length });
    m = CHECKLIST_RE.exec(line);
    if (m) return make("Checklist", start + line.length - m[3].length, { indent: m[1], checked: m[2].toLowerCase() === "x" });
    m = BULLET_RE.exec(line);
    if (m) return make("Bullet", start + line.length - m[2].length, { indent: m[1] });
    m = NUMBERED_RE.exec(line);
    if (m) return make("Numbered", start + line.length - m[3].length, { indent: m[1], number: m[2] });
    m = QUOTE_RE.exec(line);
    if (m) return make("Quote", start + line.length - m[1].length);
    return make("Plain", start);
  }

  // Lines split on \r, \n or \r\n, like the phone; the last line is always reported, even when empty.
  function forEachLine(source, action) {
    let lineStart = 0;
    let index = 0;
    while (index < source.length) {
      const ch = source[index];
      if (ch === "\r" || ch === "\n") {
        action(source.substring(lineStart, index), lineStart);
        index += ch === "\r" && index + 1 < source.length && source[index + 1] === "\n" ? 2 : 1;
        lineStart = index;
      } else {
        index++;
      }
    }
    action(source.substring(lineStart), lineStart);
  }

  function parseLines(source) {
    const lines = [];
    let inCodeBlock = false;
    forEachLine(source, (text, start) => {
      const line = parseLine(text, start, inCodeBlock);
      lines.push(line);
      if (line.kind === "CodeFence") inCodeBlock = !inCodeBlock;
    });
    return lines;
  }

  function parseDocument(source) {
    const lines = parseLines(source);
    const spans = [];
    for (const line of lines) {
      if (line.kind === "Code" || line.kind === "CodeFence" || line.kind === "Rule") continue;
      collectInlineSpans(source.substring(line.contentStart, line.end), line.contentStart, spans);
    }
    return { source, lines, spans };
  }

  /** Inline fragments obey the same line boundaries as the editor, even in compact card text. */
  function parseInline(source) {
    const spans = [];
    forEachLine(source, (line, start) => collectInlineSpans(line, start, spans));
    return spans;
  }

  // ---------------------------------------------------------------------------------------- inline

  const INLINE_MARKERS = [
    ["`", "Code"],
    ["<u>", "Underline"],
    ["~~", "Strikethrough"],
    ["***", "BoldItalic"],
    ["**", "Bold"],
    ["*", "Italic"],
  ];

  function findLinks(source) {
    const links = [];
    const re = new RegExp(LINK_SOURCE, "g");
    let m;
    while ((m = re.exec(source))) {
      links.push({ first: m.index, last: m.index + m[0].length - 1, labelLength: m[1].length, target: m[2] });
    }
    return links;
  }

  function collectInlineSpans(source, sourceOffset, spans) {
    const matcher = new InlineMatcher(source);
    const links = findLinks(source);
    let linkIndex = 0;
    // Explicit frames keep deeply nested pasted markup off the call stack.
    const frames = [{ index: 0, end: source.length }];
    while (frames.length) {
      const frame = frames[frames.length - 1];
      if (frame.index >= frame.end) {
        frames.pop();
        continue;
      }
      const index = frame.index;
      while (linkIndex < links.length && links[linkIndex].first < index) linkIndex++;
      const link = linkIndex < links.length && links[linkIndex].first === index && links[linkIndex].last < frame.end ? links[linkIndex] : null;
      let span;
      if (link) {
        const kind = DATE_TARGET_RE.test(link.target.trim()) && isRealDate(link.target.trim().slice(DATE_SCHEME.length)) ? "Date" : "Link";
        span = { kind, openStart: index, openEnd: index + 1, closeStart: index + 1 + link.labelLength, closeEnd: link.last + 1, url: link.target };
      } else {
        span = findInlineSpan(source, index, frame.end, matcher);
      }
      if (!span) {
        frame.index++;
        continue;
      }
      spans.push({
        kind: span.kind,
        openStart: span.openStart + sourceOffset,
        openEnd: span.openEnd + sourceOffset,
        closeStart: span.closeStart + sourceOffset,
        closeEnd: span.closeEnd + sourceOffset,
        url: span.url === undefined ? null : span.url,
      });
      frame.index = span.closeEnd;
      if (span.kind !== "Code") frames.push({ index: span.openEnd, end: span.closeStart });
    }
  }

  // LocalDate.parse accepts only real calendar dates.
  function isRealDate(iso) {
    const [y, m, d] = iso.split("-").map(Number);
    const date = new Date(0);
    date.setUTCFullYear(y, m - 1, d); // setUTCFullYear, unlike Date.UTC, doesn't map years 0-99 to 19xx
    return date.getUTCFullYear() === y && date.getUTCMonth() === m - 1 && date.getUTCDate() === d;
  }

  function findInlineSpan(source, index, end, matcher) {
    if (source.startsWith("****", index) && source[index + 4] !== "*" && index + 4 <= end) {
      return { kind: "Bold", openStart: index, openEnd: index + 2, closeStart: index + 2, closeEnd: index + 4 };
    }
    for (const [marker, kind] of INLINE_MARKERS) {
      // Never search for closers at ordinary characters: that previously caused large-paste ANRs.
      if (!startsWithAt(source, marker, index, kind === "Underline")) continue;
      if (kind !== "Underline" && !isValidOpening(source, index, marker.length)) continue;
      const close = matcher.closingMarker(marker, index + marker.length, end);
      const closingLength = kind === "Underline" ? 4 : marker.length;
      if (close >= index + marker.length && close + closingLength <= end) {
        return { kind, openStart: index, openEnd: index + marker.length, closeStart: close, closeEnd: close + closingLength };
      }
    }
    return null;
  }

  function isValidOpening(source, index, markerLength) {
    const next = source[index + markerLength];
    return next !== undefined && !isWhitespace(next);
  }

  // A note can be saved with spaces still inside its active formatting wrappers. Preview, saved
  // rendering and interaction mapping opt into the same bounded whitespace rule. Do not accept a
  // later word's opening marker as a whitespace close, or a newline immediately before the close.
  function isEditingWhitespaceClose(source, markerStart, markerEnd) {
    const preceding = source[markerStart - 1];
    const following = source[markerEnd];
    return (
      (preceding === " " || preceding === "\t") &&
      (following === undefined || isWhitespace(following) || "*~`".includes(following) || startsWithAt(source, "</u>", markerEnd, true))
    );
  }

  /** Per-line matching state is discarded after parsing; it never caches an edited document. */
  class InlineMatcher {
    constructor(source, allowTrailingWhitespace = true) {
      this.source = source;
      this.allowTrailingWhitespace = allowTrailingWhitespace;
      this.underlineClosers = new Map();
      this.strikeClosers = new Map();
      this.codeClosers = new Map();
    }

    closingMarker(marker, startIndex, endIndex = this.source.length) {
      switch (marker) {
        case "<u>": {
          const close = this.underlineClosingMarker(startIndex - 3);
          return close >= 0 && close + 4 <= endIndex ? close : -1;
        }
        case "~~": {
          const key = `${startIndex},${endIndex}`;
          if (!this.strikeClosers.has(key)) {
            this.strikeClosers.set(key, indexOfRunClosingMarker(this.source, "~", 2, startIndex, endIndex, this.allowTrailingWhitespace, this, true));
          }
          return this.strikeClosers.get(key);
        }
        case "`": {
          const key = `${startIndex},${endIndex}`;
          if (!this.codeClosers.has(key)) {
            this.codeClosers.set(key, indexOfNonAsteriskClosingMarker(this.source, marker, startIndex, endIndex, this.allowTrailingWhitespace));
          }
          return this.codeClosers.get(key);
        }
        default:
          return indexOfRunClosingMarker(this.source, "*", marker.length, startIndex, endIndex, this.allowTrailingWhitespace, this, true);
      }
    }

    protectedWrapperEnd(index, includeStrike, endIndex, includeEmphasis = false) {
      const source = this.source;
      const literalEnd = this.literalWrapperEnd(index, endIndex);
      if (literalEnd > index) return literalEnd;
      if (startsWithAt(source, "<u>", index, true)) {
        const close = this.underlineClosingMarker(index);
        if (close >= 0 && close + 4 <= endIndex) return close + 4;
      }
      if (includeStrike && startsWithAt(source, "~~", index) && isValidOpening(source, index, 2)) {
        const close = this.closingMarker("~~", index + 2, endIndex);
        if (close >= 0) return close + 2;
      }
      if (includeEmphasis && source[index] === "*") {
        if (source.startsWith("****", index) && source[index + 4] !== "*" && index + 4 <= endIndex) return index + 4;
        for (let width = 3; width >= 1; width--) {
          if (!source.startsWith("*".repeat(width), index) || !isValidOpening(source, index, width)) continue;
          // This search treats strike as content, keeping matching iterative even when
          // emphasis and strike are nested repeatedly in alternating order.
          const close = indexOfRunClosingMarker(source, "*", width, index + width, endIndex, this.allowTrailingWhitespace, this, false);
          if (close >= 0) return close + width;
        }
      }
      return -1;
    }

    literalWrapperEnd(index, endIndex = this.source.length) {
      const source = this.source;
      if (source[index] === "[") {
        const sticky = new RegExp(LINK_SOURCE, "y");
        sticky.lastIndex = index;
        const m = sticky.exec(source);
        if (m && index + m[0].length - 1 < endIndex) return index + m[0].length;
      }
      if (source[index] === "`" && isValidOpening(source, index, 1)) {
        const close = this.closingMarker("`", index + 1, endIndex);
        if (close >= 0) return close + 1;
      }
      return -1;
    }

    underlineClosingMarker(opener) {
      const source = this.source;
      if (this.underlineClosers.has(opener)) return this.underlineClosers.get(opener);
      const openers = [opener];
      let index = opener + 3;
      while (index < source.length) {
        const literalEnd = this.literalWrapperEnd(index);
        if (literalEnd > index) {
          index = literalEnd;
        } else if (startsWithAt(source, "<u>", index, true)) {
          openers.push(index);
          index += 3;
        } else if (startsWithAt(source, "</u>", index, true)) {
          const matched = openers.pop();
          this.underlineClosers.set(matched, index);
          if (openers.length === 0) return index;
          index += 4;
        } else {
          index++;
        }
      }
      // Record unmatched nested tags too, avoiding another full scan for each inner tag.
      for (const unmatched of openers) this.underlineClosers.set(unmatched, -1);
      return -1;
    }
  }

  function indexOfNonAsteriskClosingMarker(source, marker, startIndex, endIndex, allowTrailingWhitespace) {
    const markerChar = marker[0];
    let index = source.indexOf(marker, startIndex);
    let gluedFallbackIndex = -1;
    while (index !== -1 && index + marker.length <= endIndex) {
      const hasPrecedingMarkerChar = index > 0 && source[index - 1] === markerChar;
      const hasFollowingMarkerChar = index + marker.length < source.length && source[index + marker.length] === markerChar;
      const prevChar = source[index - 1];
      const editingClose = allowTrailingWhitespace && isEditingWhitespaceClose(source, index, index + marker.length);
      if ((prevChar !== undefined && !isWhitespace(prevChar)) || editingClose) {
        if (!hasPrecedingMarkerChar && !hasFollowingMarkerChar) return index;
        if (gluedFallbackIndex === -1) gluedFallbackIndex = index;
      }
      index = source.indexOf(marker, index + 1);
    }
    return gluedFallbackIndex;
  }

  // Single forward pass over delimiter runs, maintaining a stack of not-yet-closed opener run
  // lengths seen after startIndex (CommonMark-style delimiter matching: an opener is closed by the
  // most recently seen still-open run first).
  function indexOfRunClosingMarker(source, markerChar, markerLength, startIndex, endIndex, allowTrailingWhitespace, matcher, protectStrike) {
    const openStack = [];
    let gluedFallbackIndex = -1;
    let openingFallbackIndex = -1;
    let currentIndex = startIndex;
    let protectedEnd = -1;
    while (currentIndex < endIndex) {
      if (source[currentIndex] !== markerChar) {
        // Balanced wrappers own their contents. Literal code/link markers and nested
        // underline tags cannot close a formatting wrapper outside them.
        const nestedEnd = matcher.protectedWrapperEnd(currentIndex, markerChar === "*" && protectStrike, endIndex, markerChar === "~");
        if (nestedEnd > currentIndex) {
          currentIndex = nestedEnd;
          protectedEnd = nestedEnd;
          continue;
        }
        currentIndex++;
        continue;
      }

      const runStart = currentIndex;
      while (currentIndex < endIndex && source[currentIndex] === markerChar) currentIndex++;
      const runEnd = currentIndex;
      const runLength = runEnd - runStart;
      const prevChar = source[runStart - 1];
      const nextChar = source[runEnd];
      const editingClose = allowTrailingWhitespace && isEditingWhitespaceClose(source, runStart, runEnd);
      const previousPunctuation = isPunctuation(prevChar);
      const nextPunctuation = isPunctuation(nextChar);
      const betweenPunctuation = previousPunctuation && nextPunctuation;
      const emptyWrapperClose = runStart === startIndex && source[startIndex - 1] === markerChar && runLength === markerLength;
      // An exact adjacent pair is editor scaffolding, not an opener for a later span.
      // Closing it here prevents empty formatting from consuming another wrapper's opener.
      if (emptyWrapperClose) return runStart;
      const canClose =
        (prevChar !== undefined && !isWhitespace(prevChar) && (!previousPunctuation || nextChar === undefined || isWhitespace(nextChar) || nextPunctuation)) ||
        editingClose ||
        (markerChar === "~" && runStart === protectedEnd);
      const canOpen = nextChar !== undefined && !isWhitespace(nextChar) && (!nextPunctuation || prevChar === undefined || isWhitespace(prevChar) || previousPunctuation);

      // The remainder of a leading run belongs to nested emphasis. For example, when
      // trying bold at the start of ***one**two*, the third star opens italic and must
      // consume a closer before bold can close. Empty symmetric wrappers stay eligible
      // for the fallback below so toolbar scaffolding can still be rendered.
      if (runStart === startIndex && source[startIndex - 1] === markerChar && canOpen && runLength !== markerLength) {
        openStack.push(runLength);
        continue;
      }

      if (canOpen && canClose && openStack.length === 0 && runLength > markerLength && betweenPunctuation) {
        // Between tags, a longer run can either end this span or open a nested one. Prefer
        // the nested match when it has its own closer; retain the split-run alternative.
        if (openingFallbackIndex === -1) openingFallbackIndex = runStart;
        openStack.push(runLength);
        continue;
      }

      if (canClose) {
        let remaining = runLength;
        while (remaining > 0 && openStack.length) {
          const lastOpener = openStack[openStack.length - 1];
          if (lastOpener <= remaining) {
            openStack.pop();
            remaining -= lastOpener;
          } else {
            openStack[openStack.length - 1] = lastOpener - remaining;
            remaining = 0;
          }
        }
        if (remaining >= markerLength) {
          const matchedIndex = runEnd - remaining;
          const consumedBeforeMatch = runLength - remaining;
          // A run starting exactly at startIndex that's immediately preceded by another
          // asterisk is a direct continuation of the opener's own run (e.g. the "**" in an
          // empty "****" wrapper) - glued, same as leftover consumed by a nested opener.
          const hasPreceding = consumedBeforeMatch > 0 || (runStart === startIndex && source[startIndex - 1] === markerChar);
          const hasFollowing = remaining > markerLength;
          if (!hasPreceding && !hasFollowing) return matchedIndex;
          if (gluedFallbackIndex === -1) gluedFallbackIndex = matchedIndex;
        } else if (remaining > 0 && canOpen) {
          // A shorter run cannot close this wrapper, but can open nested emphasis after
          // another closing tag: **<u>*Word *</u>*next *** must leave the final two stars
          // for bold after the new italic span has consumed its own closing star.
          openStack.push(remaining);
        }
      } else if (canOpen) {
        openStack.push(runLength);
      }
    }
    return gluedFallbackIndex >= 0 ? gluedFallbackIndex : openingFallbackIndex;
  }

  // ------------------------------------------------------------------------------------ projection

  /** The visible text (every span's markers removed) and the maps between source and visible offsets. */
  function projection(source, spans = parseInline(source)) {
    const markers = [];
    for (const s of spans) {
      markers.push([s.openStart, s.openEnd - 1], [s.closeStart, s.closeEnd - 1]);
    }
    markers.sort((a, b) => a[0] - b[0]);
    const visibleOffsets = new Array(source.length + 1).fill(0);
    const offsets = [];
    let text = "";
    let markerIndex = 0;
    for (let index = 0; index < source.length; index++) {
      while (markerIndex < markers.length && markers[markerIndex][1] < index) markerIndex++;
      visibleOffsets[index] = text.length;
      if (markerIndex >= markers.length || index < markers[markerIndex][0]) {
        offsets[text.length] = index;
        text += source[index];
      }
    }
    visibleOffsets[source.length] = text.length;
    offsets[text.length] = source.length;
    return { source, spans, text, sourceOffsets: offsets.slice(0, text.length + 1), visibleOffsets };
  }

  /**
   * Builds a string for one line of text from its spans (as parseInline returns them: a parent before its
   * children, in order), so every output - the viewer's HTML, the live editor's HTML, a plain card snippet -
   * nests formatting exactly as the parser found it. `fmt` supplies the pieces:
   *   fmt.text(raw)                              text between spans
   *   fmt.code(span, rawContent, open, close)    a Code span (never has children)
   *   fmt.wrap(span, innerOutput, open, close)   every other span; open / close are its raw marker texts
   */
  function renderInline(text, spans, fmt) {
    const state = { i: 0 };
    const range = (from, to) => {
      let out = "";
      let pos = from;
      while (state.i < spans.length && spans[state.i].openStart < to) {
        const span = spans[state.i];
        state.i++;
        if (span.openStart < pos) continue;
        out += fmt.text(text.slice(pos, span.openStart));
        const open = text.slice(span.openStart, span.openEnd);
        const close = text.slice(span.closeStart, span.closeEnd);
        out += span.kind === "Code" ? fmt.code(span, text.slice(span.openEnd, span.closeStart), open, close) : fmt.wrap(span, range(span.openEnd, span.closeStart), open, close);
        pos = span.closeEnd;
      }
      return out + fmt.text(text.slice(pos, to));
    };
    return range(0, text.length);
  }

  function markdownLinkUrl(raw) {
    return raw.startsWith("http://") || raw.startsWith("https://") ? raw : `https://${raw}`;
  }

  const api = {
    DATE_SCHEME,
    parseLine,
    parseLines,
    parseDocument,
    parseInline,
    projection,
    renderInline,
    markdownLinkUrl,
    isWhitespace,
    isPunctuation,
  };
  if (typeof module === "object" && module.exports) module.exports = api;
  else window.MDSyntax = api;
})();
