/*
 * Markdown for the web companion. Mirrors the phone's syntax (ui/common/MarkdownSyntax.kt) so a
 * note reads the same in the browser: headings 1-3, `- [ ]` tasks, bullets, numbered lists,
 * quotes, `---` rules, ``` fences, and inline code / underline / strikethrough / bold / italic /
 * links / `[text](date:YYYY-MM-DD)` date chips.
 *
 * Everything is HTML-escaped before any tag is produced, and only http(s)/mailto links are emitted,
 * so note text can never inject markup.
 */
(() => {
  const HEADING = /^(#{1,3})\s+(.*)$/;
  const CHECKLIST = /^(\s*)- \[([ xX])\]\s+(.*)$/;
  const BULLET = /^(\s*)[-*+]\s+(.*)$/;
  const NUMBERED = /^(\s*)(\d+)[.)]\s+(.*)$/;
  const QUOTE = /^\s*>\s?(.*)$/;
  const RULE = /^ {0,3}-{3,}[ \t]*$/;
  const FENCE = /^\s*```\s*$/;
  const LINK = /\[([^\]\r\n]+)\]\(([^)\r\n]+)\)/g;
  const DATE_TARGET = /^date:(\d{4})-(\d{2})-(\d{2})$/;
  const HAS_SCHEME = /^[a-z][a-z0-9+.-]*:/i;
  const STASH = /\u0000(\d+)\u0000/g;

  function escapeHtml(raw) {
    return String(raw)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function formatDateChip(year, month, day) {
    const date = new Date(Number(year), Number(month) - 1, Number(day));
    if (Number.isNaN(date.getTime())) return null;
    return date.toLocaleDateString(undefined, { dateStyle: "short" });
  }

  // Returns a safe href for a link target, or null when it must not become a link.
  // Like the phone, a scheme-less target gets https://; anything else (javascript:, data:, ...) is dropped.
  function safeHref(rawUrl) {
    const url = rawUrl.trim();
    if (/^(https?:|mailto:)/i.test(url)) return url;
    if (!HAS_SCHEME.test(url)) return `https://${url}`;
    return null;
  }

  function renderInline(text) {
    const stash = [];
    const keep = (html) => `\u0000${stash.push(html) - 1}\u0000`;

    // Code spans first, so nothing inside them is treated as markup.
    let working = String(text).replace(/`([^`]+)`/g, (_m, code) => keep(`<code>${escapeHtml(code)}</code>`));
    working = escapeHtml(working);

    working = working.replace(LINK, (_m, label, target) => {
      const dateMatch = DATE_TARGET.exec(target);
      if (dateMatch) {
        const chip = formatDateChip(dateMatch[1], dateMatch[2], dateMatch[3]);
        return keep(`<span class="date-chip">${chip || label}</span>`);
      }
      // `target` is already escaped; &amp; etc. are valid inside an href attribute.
      const href = safeHref(target.replace(/&amp;/g, "&"));
      if (!href) return label;
      return keep(`<a href="${escapeHtml(href)}" target="_blank" rel="noopener noreferrer">${label}</a>`);
    });

    working = working
      .replace(/&lt;u&gt;([\s\S]*?)&lt;\/u&gt;/g, "<u>$1</u>")
      .replace(/~~(?=\S)([^~\n]*?\S)~~/g, "<del>$1</del>")
      .replace(/\*\*\*(?=\S)([^*\n]*?\S)\*\*\*/g, "<strong><em>$1</em></strong>")
      .replace(/\*\*(?=\S)([^*\n]*?\S)\*\*/g, "<strong>$1</strong>")
      .replace(/\*(?=\S)([^*\n]*?\S)\*/g, "<em>$1</em>");

    return working.replace(STASH, (_m, index) => stash[Number(index)]);
  }

  function indentClass(whitespace) {
    const width = whitespace.replace(/\t/g, "  ").length;
    return ` md-indent-${Math.min(2, Math.floor(width / 2))}`;
  }

  /**
   * @param {string} source
   * @param {{interactiveTasks?: boolean}} [options] tasks get live checkboxes (tagged with their
   *   source line so the caller can flip them with toggleTaskLine) instead of disabled ones.
   */
  function render(source, options = {}) {
    const lines = String(source || "").replace(/\r\n?/g, "\n").split("\n");
    const html = [];
    let fence = null; // array of raw lines while inside ```
    let quote = null; // array of raw lines while inside a > block
    let lastWasGap = false;

    const flushQuote = () => {
      if (!quote) return;
      html.push(`<blockquote class="md-quote">${quote.map(renderInline).join("<br>")}</blockquote>`);
      quote = null;
    };

    lines.forEach((line, lineIndex) => {
      if (FENCE.test(line)) {
        flushQuote();
        if (fence) {
          html.push(`<pre class="md-code"><code>${escapeHtml(fence.join("\n"))}</code></pre>`);
          fence = null;
        } else {
          fence = [];
        }
        lastWasGap = false;
        return;
      }
      if (fence) {
        fence.push(line);
        return;
      }

      const quoteMatch = QUOTE.exec(line);
      if (quoteMatch) {
        quote = quote || [];
        quote.push(quoteMatch[1]);
        lastWasGap = false;
        return;
      }
      flushQuote();

      let match;
      if (!line.trim()) {
        if (!lastWasGap) html.push('<div class="md-gap"></div>');
        lastWasGap = true;
        return;
      }
      lastWasGap = false;

      if (RULE.test(line)) {
        html.push('<hr class="md-rule">');
      } else if ((match = HEADING.exec(line))) {
        const level = match[1].length;
        html.push(`<h${level}>${renderInline(match[2])}</h${level}>`);
      } else if ((match = CHECKLIST.exec(line))) {
        const checked = match[2].toLowerCase() === "x";
        const disabled = options.interactiveTasks ? "" : " disabled";
        html.push(
          `<div class="md-li md-task${checked ? " md-done" : ""}${indentClass(match[1])}">` +
            `<input type="checkbox" data-md-line="${lineIndex}"${checked ? " checked" : ""}${disabled}>` +
            `<span>${renderInline(match[3])}</span></div>`,
        );
      } else if ((match = BULLET.exec(line))) {
        html.push(
          `<div class="md-li${indentClass(match[1])}"><span class="md-marker">&bull;</span><span>${renderInline(match[2])}</span></div>`,
        );
      } else if ((match = NUMBERED.exec(line))) {
        html.push(
          `<div class="md-li${indentClass(match[1])}"><span class="md-marker">${escapeHtml(match[2])}.</span><span>${renderInline(match[3])}</span></div>`,
        );
      } else {
        html.push(`<div class="md-p">${renderInline(line)}</div>`);
      }
    });

    flushQuote();
    // An unclosed fence still shows its code, like the phone's editor does while typing.
    if (fence) html.push(`<pre class="md-code"><code>${escapeHtml(fence.join("\n"))}</code></pre>`);
    return html.join("");
  }

  // Flips the `- [ ]` / `- [x]` marker on one source line; returns the new source.
  function toggleTaskLine(source, lineIndex) {
    const lines = String(source || "").replace(/\r\n?/g, "\n").split("\n");
    const line = lines[lineIndex];
    if (line === undefined) return source;
    lines[lineIndex] = line.replace(/^(\s*- \[)([ xX])(\])/, (_m, open, mark, close) => `${open}${mark === " " ? "x" : " "}${close}`);
    return lines.join("\n");
  }

  function stripInline(text) {
    return text
      .replace(LINK, (_m, label, target) => {
        const dateMatch = DATE_TARGET.exec(target);
        return (dateMatch && formatDateChip(dateMatch[1], dateMatch[2], dateMatch[3])) || label;
      })
      .replace(/`([^`]+)`/g, "$1")
      .replace(/<\/?u>/g, "")
      .replace(/~~(?=\S)([^~\n]*?\S)~~/g, "$1")
      .replace(/\*{1,3}(?=\S)([^*\n]*?\S)\*{1,3}/g, "$1");
  }

  // Plain-text preview for cards: the same blocks as render(), minus the syntax characters.
  function plainSnippet(source, maxChars = 320) {
    const lines = String(source || "").replace(/\r\n?/g, "\n").split("\n");
    const out = [];
    let inFence = false;
    for (const line of lines) {
      if (FENCE.test(line)) {
        inFence = !inFence;
        continue;
      }
      if (inFence) {
        out.push(line);
      } else if (RULE.test(line) || !line.trim()) {
        if (out.length && out[out.length - 1] !== "") out.push("");
      } else {
        let match;
        if ((match = HEADING.exec(line))) out.push(stripInline(match[2]));
        else if ((match = CHECKLIST.exec(line))) out.push(`${match[2].toLowerCase() === "x" ? "☑" : "☐"} ${stripInline(match[3])}`);
        else if ((match = BULLET.exec(line))) out.push(`• ${stripInline(match[2])}`);
        else if ((match = NUMBERED.exec(line))) out.push(`${match[2]}. ${stripInline(match[3])}`);
        else if ((match = QUOTE.exec(line))) out.push(stripInline(match[1]));
        else out.push(stripInline(line));
      }
      if (out.join("\n").length > maxChars * 2) break;
    }
    const text = out.join("\n").trim();
    return text.length > maxChars ? `${text.slice(0, maxChars).trimEnd()}…` : text;
  }

  window.RememberMarkdown = { render, plainSnippet, toggleTaskLine };
})();
