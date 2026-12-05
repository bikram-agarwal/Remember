// Answers the buttons and clicks of the reminder notifications the page shows, even when no tab of the page is
// open any more. It shows nothing itself and never touches the network except to tell the phone what the person
// chose, so there is no push service and nothing leaves the local network. Browsers only run service workers over
// HTTPS with a certificate they trust (or on localhost); without one the page falls back to plain notifications.
//
// A notification carries what its buttons need in `data`: { key, noteId, token, snoozeMinutes }.
// The token is the one the page itself holds; it is only ever sent back to this same origin.
// Snooze does what the phone's own first choice would: its Preset type decides (asked when the button is pressed, so
// "Soon" is soon from now). `snoozeMinutes` is the length to use when the phone's choice is a length of time.

self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", (event) => event.waitUntil(self.clients.claim()));

self.addEventListener("notificationclick", (event) => {
  const data = event.notification.data || {};
  event.notification.close();
  event.waitUntil(handleClick(event.action, data));
});

async function post(path, token, body) {
  const response = await fetch(path, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
    body: JSON.stringify(body),
  });
  if (!response.ok) throw new Error(`Request failed (${response.status})`);
}

// What to send to snooze: the phone's first named time when its Preset type is Timing, else a length of time.
async function snoozeBody(token, minutes) {
  try {
    const response = await fetch("/api/presets", { headers: { Authorization: `Bearer ${token}` } });
    if (response.ok) {
      const found = await response.json();
      if (found.type === "TIMING" && Array.isArray(found.presets) && found.presets.length > 0) return { snoozedUntil: found.presets[0].at };
    }
  } catch (_) {}
  return { minutes };
}

async function handleClick(action, data) {
  if (action === "custom" && data.customAction) {
    const custom = data.customAction;
    if (custom.url) {
      try {
        await self.clients.openWindow(custom.url);
        return;
      } catch (_) {}
    }
    await dispatchToPage({ type: "custom-action", customAction: custom, key: data.key, noteId: data.noteId }, data);
    return;
  }
  if (data.noteId && (action === "done" || action === "snooze")) {
    try {
      if (action === "done") {
        await post("/api/notes/batch", data.token, { ids: [data.noteId], action: "done" });
      } else {
        await post(`/api/notes/${data.noteId}/snooze`, data.token, await snoozeBody(data.token, data.snoozeMinutes || 15));
      }
      return; // the phone tells every open page by itself, so there is nothing else to do
    } catch (_) {
      // Signed out, or the phone can't be reached: show the page instead of failing without a word.
    }
  }
  await openPage(data);
}

async function dispatchToPage(message, data) {
  const pages = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
  if (pages.length > 0) {
    const page = pages[0];
    try {
      await page.focus();
    } catch (_) {}
    page.postMessage(message);
    return;
  }
  if (message.customAction && message.customAction.url) {
    try {
      await self.clients.openWindow(message.customAction.url);
      return;
    } catch (_) {}
  }
  await self.clients.openWindow(data.noteId ? `/#note=${data.noteId}` : "/#overdue");
}

async function openPage(data) {
  const pages = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
  if (pages.length > 0) {
    const page = pages[0];
    try {
      await page.focus();
    } catch (_) {}
    page.postMessage({ type: "open", key: data.key, noteId: data.noteId });
    return;
  }
  // The address's fragment is read by the page once it has signed in, and never reaches the server.
  await self.clients.openWindow(data.noteId ? `/#note=${data.noteId}` : "/#overdue");
}
