# NexaMind workspace

Start the [demo services](../docs/DEMO.md) first. From this directory run `npm ci`, `npm run lint`, `npm run build`, then `npm run start -- --hostname 127.0.0.1`. The workspace is available at `http://127.0.0.1:3000`.

After a readable file completes indexing, **Search documents by meaning** displays up to five passages with page numbers and cosine similarity. In **Ask NexaMind**, start a chat by asking a question or using **New chat**. Select a conversation to resume it. Expand any citation to see the supporting text. The browser reloads visible messages when the readable documents change. **Delete chat** removes the conversation after confirmation.

Set `NEXAMIND_API_ORIGIN` before building to select another Spring API. HTTPS is required outside loopback. The client stores credentials in tab memory and accesses `/api/v1` through the same-origin rewrite. Never put an internal service token in a frontend variable.

`src/app` contains the route and layout. Features use scoped operations from `src/services`; HTTP transport and pagination live in `src/lib`. Run `node tests/browser-smoke.mjs` with Playwright and Chromium available after seeding a demo organization.
