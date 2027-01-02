# NexaMind handoff

The last requested work covers [Session 11](docs/sessions/11-rag.md) and [Session 12](docs/sessions/12-conversations.md). See the [tracker](SESSION_TRACKER.md) for verification. Session 13 has not started. Its requirements from the simplified 16-session roadmap have not been supplied.

Before continuing, read `AGENTS.md`, the tracker, the two reports and the next agreed session brief. Check existing features before adding new code. The archived seven-phase proposal uses different numbering.

V13 preserves existing default conversations and adds multiple owned threads per knowledge base. Start the [local LLM demo](docs/DEMO.md#llm-and-private-conversations) with `node scripts/demo.mjs --up --local-llm` after fetching the pinned model. Use `--llm` with the smoke test to verify real generation. Do not commit weights or credentials.
