/*
 * Markdown for the web companion's viewer and cards. What a line IS and where every inline span starts and
 * ends comes from mdsyntax.js, the phone's own parser ported line for line, so a note reads the same in the
 * browser as on the phone: headings 1-3, `- [ ]` tasks, bullets, numbered lists, quotes, `---` rules, ``` fences,
 * and inline code / underline / strikethrough / bold / italic (nested the way the phone nests them) / links /
 * `[text](date:YYYY-MM-DD)` date chips.
 *
 * Everything is HTML-escaped before any tag is produced, and only http(s)/mailto links are emitted,
 * so note text can never inject markup.
 */
(() => {
  const S = window.MDSyntax;
  const HAS_SCHEME = /^[a-z][a-z0-9+.-]*:/i;

  function escapeHtml(raw) {
    return String(raw)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  // "2026-12-05" -> local numeric date with a 4-digit year (matching the phone's chips), or null when invalid.
  function formatDateChip(iso) {
    const [year, month, day] = iso.split("-").map(Number);
    const date = new Date(year, month - 1, day);
    if (Number.isNaN(date.getTime())) return null;
    return date.toLocaleDateString(undefined, { year: "numeric", month: "numeric", day: "numeric" });
  }

  const dateOf = (span) => span.url.trim().slice(S.DATE_SCHEME.length);

  function renderDateChip(span, inner) {
    const label = formatDateChip(dateOf(span));
    return `<span class="date-chip"><span class="sym outlined" aria-hidden="true">calendar_month</span>${label ? escapeHtml(label) : inner}</span>`;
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
    const spans = S.parseInline(text);
    if (!spans.length) return escapeHtml(text);
    return S.renderInline(text, spans, {
      text: escapeHtml,
      code: (_span, content) => `<code>${escapeHtml(content)}</code>`,
      wrap: (span, inner) => {
        switch (span.kind) {
          case "Bold":
            return `<strong>${inner}</strong>`;
          case "Italic":
            return `<em>${inner}</em>`;
          case "BoldItalic":
            return `<strong><em>${inner}</em></strong>`;
          case "Underline":
            return `<u>${inner}</u>`;
          case "Strikethrough":
            return `<del>${inner}</del>`;
          case "Date":
            return renderDateChip(span, inner);
          default: {
            // Link
            const href = safeHref(span.url);
            return href ? `<a href="${escapeHtml(href)}" target="_blank" rel="noopener noreferrer">${inner}</a>` : inner;
          }
        }
      },
    });
  }

  function indentClass(whitespace) {
    const width = whitespace.replace(/\t/g, "  ").length;
    return ` md-indent-${Math.min(2, Math.floor(width / 2))}`;
  }

  const normalize = (source) => String(source || "").replace(/\r\n?/g, "\n");

  /**
   * @param {string} source
   * @param {{interactiveTasks?: boolean}} [options] tasks get live checkboxes (tagged with their
   *   source line so the caller can flip them with toggleTaskLine) instead of disabled ones.
   */
  function render(source, options = {}) {
    const text = normalize(source);
    const html = [];
    let fence = null; // array of raw lines while inside ```
    let quote = null; // array of raw lines while inside a > block
    let lastWasGap = false;

    const flushQuote = () => {
      if (!quote) return;
      html.push(`<blockquote class="md-quote">${quote.map(renderInline).join("<br>")}</blockquote>`);
      quote = null;
    };

    S.parseLines(text).forEach((line, lineIndex) => {
      const raw = text.slice(line.start, line.end);
      const content = text.slice(line.contentStart, line.end);

      if (line.kind === "CodeFence") {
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
      if (line.kind === "Code") {
        if (fence) fence.push(raw);
        return;
      }
      if (line.kind === "Quote") {
        quote = quote || [];
        quote.push(content);
        lastWasGap = false;
        return;
      }
      flushQuote();

      if (!raw.trim()) {
        if (!lastWasGap) html.push('<div class="md-gap"></div>');
        lastWasGap = true;
        return;
      }
      lastWasGap = false;

      switch (line.kind) {
        case "Rule":
          html.push('<hr class="md-rule">');
          break;
        case "Heading":
          html.push(`<h${line.headingLevel}>${renderInline(content)}</h${line.headingLevel}>`);
          break;
        case "Checklist": {
          const disabled = options.interactiveTasks ? "" : " disabled";
          html.push(
            `<div class="md-li md-task${line.checked ? " md-done" : ""}${indentClass(line.indent)}">` +
              `<input type="checkbox" data-md-line="${lineIndex}"${line.checked ? " checked" : ""}${disabled}>` +
              `<span>${renderInline(content)}</span></div>`,
          );
          break;
        }
        case "Bullet":
          html.push(`<div class="md-li${indentClass(line.indent)}"><span class="md-marker">&bull;</span><span>${renderInline(content)}</span></div>`);
          break;
        case "Numbered":
          html.push(`<div class="md-li${indentClass(line.indent)}"><span class="md-marker">${escapeHtml(line.number)}.</span><span>${renderInline(content)}</span></div>`);
          break;
        default:
          html.push(`<div class="md-p">${renderInline(raw)}</div>`);
      }
    });

    flushQuote();
    // An unclosed fence still shows its code, like the phone's editor does while typing.
    if (fence) html.push(`<pre class="md-code"><code>${escapeHtml(fence.join("\n"))}</code></pre>`);
    return html.join("");
  }

  // Flips the `- [ ]` / `- [x]` marker on one source line; returns the new source.
  function toggleTaskLine(source, lineIndex) {
    const lines = normalize(source).split("\n");
    const line = lines[lineIndex];
    if (line === undefined) return source;
    lines[lineIndex] = line.replace(/^(\s*- \[)([ xX])(\])/, (_m, open, mark, close) => `${open}${mark === " " ? "x" : " "}${close}`);
    return lines.join("\n");
  }

  // One line's text with every marker removed (a date chip shows as its short date, like the viewer).
  function stripInline(text) {
    const spans = S.parseInline(text);
    if (!spans.length) return text;
    return S.renderInline(text, spans, {
      text: (raw) => raw,
      code: (_span, content) => content,
      wrap: (span, inner) => (span.kind === "Date" ? formatDateChip(dateOf(span)) || inner : inner),
    });
  }

  // Plain-text preview for cards: the same blocks as render(), minus the syntax characters.
  function plainSnippet(source, maxChars = 320) {
    const text = normalize(source);
    const out = [];
    for (const line of S.parseLines(text)) {
      const raw = text.slice(line.start, line.end);
      const content = text.slice(line.contentStart, line.end);
      if (line.kind === "CodeFence") continue;
      if (line.kind === "Code") {
        out.push(raw);
      } else if (line.kind === "Rule" || !raw.trim()) {
        if (out.length && out[out.length - 1] !== "") out.push("");
      } else if (line.kind === "Heading" || line.kind === "Quote") {
        out.push(stripInline(content));
      } else if (line.kind === "Checklist") {
        out.push(`${line.checked ? "☑" : "☐"} ${stripInline(content)}`);
      } else if (line.kind === "Bullet") {
        out.push(`• ${stripInline(content)}`);
      } else if (line.kind === "Numbered") {
        out.push(`${line.number}. ${stripInline(content)}`);
      } else {
        out.push(stripInline(raw));
      }
      if (out.join("\n").length > maxChars * 2) break;
    }
    const snippet = out.join("\n").trim();
    return snippet.length > maxChars ? `${snippet.slice(0, maxChars).trimEnd()}…` : snippet;
  }

  function takeText(raw, budget) {
    if (budget.truncated || !raw) return "";
    if (raw.length <= budget.remaining) {
      budget.remaining -= raw.length;
      return escapeHtml(raw);
    }
    const part = raw.slice(0, budget.remaining).trimEnd();
    budget.remaining = 0;
    budget.truncated = true;
    return escapeHtml(part);
  }

  function renderSnippetInline(text, budget) {
    if (budget.truncated) return "";
    const spans = S.parseInline(text);
    if (!spans.length) return takeText(text, budget);
    return S.renderInline(text, spans, {
      text: (raw) => takeText(raw, budget),
      code: (_span, content) => {
        const part = takeText(content, budget);
        return part ? `<code>${part}</code>` : "";
      },
      wrap: (span, inner) => {
        if (!inner) return "";
        switch (span.kind) {
          case "Bold":
            return `<strong>${inner}</strong>`;
          case "Italic":
            return `<em>${inner}</em>`;
          case "BoldItalic":
            return `<strong><em>${inner}</em></strong>`;
          case "Underline":
            return `<u>${inner}</u>`;
          case "Strikethrough":
            return `<del>${inner}</del>`;
          case "Date":
            return renderDateChip(span, inner);
          default:
            // Links stay non-interactive on cards so clicking the card opens the viewer cleanly.
            return inner;
        }
      },
    });
  }

  // Safe HTML preview for note cards: mirrors the phone's card preview (compact block layout with inline formatting and date chips).
  function cardSnippet(source, maxChars = 320) {
    const text = normalize(source);
    const out = [];
    const budget = { remaining: maxChars, truncated: false };
    for (const line of S.parseLines(text)) {
      if (budget.truncated) break;
      const raw = text.slice(line.start, line.end);
      const content = text.slice(line.contentStart, line.end);
      if (line.kind === "CodeFence") continue;
      if (line.kind === "Rule" || !raw.trim()) {
        if (out.length && out[out.length - 1] !== "") {
          if (budget.remaining > 0) {
            budget.remaining -= 1;
            out.push("");
          } else {
            budget.truncated = true;
          }
        }
        continue;
      }
      if (out.length > 0) {
        if (budget.remaining <= 0) {
          budget.truncated = true;
          break;
        }
        budget.remaining -= 1;
      }
      if (line.kind === "Code") {
        out.push(takeText(raw, budget));
      } else if (line.kind === "Heading" || line.kind === "Quote") {
        out.push(renderSnippetInline(content, budget));
      } else if (line.kind === "Checklist") {
        const prefix = takeText(line.checked ? "☑ " : "☐ ", budget);
        const body = renderSnippetInline(content, budget);
        out.push(line.checked && body ? `${prefix}<del>${body}</del>` : `${prefix}${body}`);
      } else if (line.kind === "Bullet") {
        const prefix = takeText("• ", budget);
        out.push(`${prefix}${renderSnippetInline(content, budget)}`);
      } else if (line.kind === "Numbered") {
        const prefix = takeText(`${line.number}. `, budget);
        out.push(`${prefix}${renderSnippetInline(content, budget)}`);
      } else {
        out.push(renderSnippetInline(raw, budget));
      }
    }
    while (out.length && out[out.length - 1] === "") out.pop();
    const snippet = out.join("\n").replace(/^\s+/, "").replace(/\s+$/, "");
    return budget.truncated && snippet ? `${snippet}…` : snippet;
  }

  window.RememberMarkdown = { render, cardSnippet, plainSnippet, toggleTaskLine };
})();
