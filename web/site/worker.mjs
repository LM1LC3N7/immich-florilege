// What the page sends while the module loads is kept for it.
self.early = [];
self.onmessage = (message) => self.early.push(message.data);
await import("./florilege-web-worker.mjs");
