# Issues to fix before Go-Live

* Add a User Management (maybe with Single Sign On integration?)#
* Auto update elements when multiple users open the app
* Design of Buttons should be concise
* Move Edit View to top right corner with a Cog Wheel
* Use appropriate Logging in the Java App to see what is going on
* setup a light browser-only demo version of the app without a real database and without a java backend
* Add functionality to see History of changes in a document
* Add support for Attachments

## Hints for implementing SSE yourself

Think of it as two separate pieces:

1. Backend side: “keep a list of open browser connections”
2. Frontend side: “open a long-lived HTTP stream and listen for updates”

### Backend hints

- Use Spring’s `SseEmitter`
- Add a new endpoint like `/tasks/stream`
- Return `SseEmitter` from the controller instead of a normal JSON response
- Keep a `List<SseEmitter>` or `Set<SseEmitter>` in a service
- When a task is created/updated/deleted, loop through the emitters and call:
  - `emitter.send(...)`
- Use event name like `"tasks-updated"`
- Add cleanup:
  - `onCompletion`
  - `onTimeout`
  - `onError`

Minimal idea:

```java
@GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
public SseEmitter stream() {
    SseEmitter emitter = new SseEmitter(30_000L);
    emitters.add(emitter);
    emitter.onCompletion(() -> emitters.remove(emitter));
    return emitter;
}
```

And after mutating a task:

```java
for (SseEmitter emitter : emitters) {
    emitter.send("event: tasks-updated\ndata: updated\n\n");
}
```

---

### Frontend hints

- Use the browser `EventSource`
- Open the connection to your backend stream endpoint

```ts
const source = new EventSource(`${serverUrl}/tasks/stream`);
```

- Listen for events:

```ts
source.addEventListener("tasks-updated", () => {
  void loadTasks();
});
```

- Also handle reconnects or disconnects:

```ts
source.onerror = () => {
  console.warn("SSE disconnected");
};
```

---

### Important architecture hint

Your current board reload flow is in +page.svelte. The cleanest pattern is:

- keep `loadTasks()` as your normal refresh function
- call it:
  - on mount
  - after a task change
  - when an SSE event arrives

That way, you aren’t writing separate logic for “reload” vs “event update”; you’re just reusing the same fetch logic.

---

### Good next steps for you

1. Add an SSE endpoint in the backend controller
2. Add a service to hold active emitters
3. Call that service after task writes
4. Add `EventSource` to the frontend
5. Reuse `loadTasks()` inside the event callback

This is a great exercise because it teaches:
- long-lived HTTP connections
- browser event listeners
- server push patterns
- service/controller separation

If you want, I can give you the exact skeleton for:
- the backend service
- the controller method
- the frontend listener

without fully writing it for you.