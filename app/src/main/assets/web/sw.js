// Answers the buttons and clicks of the reminder notifications the page shows, even when no tab of the page is
// open any more. It shows nothing itself and never touches the network except to tell the phone what the person
// chose, so there is no push service and nothing leaves the local network. Browsers only run service workers over
// HTTPS with a certificate they trust (or on localhost); without one the page falls back to plain notifications.
//
// A notification carries what its buttons need in `data`: { key, noteId, token, snoozeMinutes }.
// The token is the one the page itself holds; it is only ever sent back to this same origin.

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

async function handleClick(action, data) {
  if (data.noteId && (action === "done" || action === "snooze")) {
    try {
      if (action === "done") {
        await post("/api/notes/batch", data.token, { ids: [data.noteId], action: "done" });
      } else {
        await post(`/api/notes/${data.noteId}/snooze`, data.token, { minutes: data.snoozeMinutes || 15 });
      }
      return; // the phone tells every open page by itself, so there is nothing else to do
    } catch (_) {
      // Signed out, or the phone can't be reached: show the page instead of failing without a word.
    }
  }
  await openPage(data);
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
