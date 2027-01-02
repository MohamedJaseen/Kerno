# Session 12 — Private chat history and citations

## Try it

Open **People handbook** in the [demo](../DEMO.md). Ask about annual leave. Expand **Guide.txt · Page 2** to read the exact passage. Start another chat, then select the first conversation again. Ask “When does unused leave expire?” The saved messages and their supporting excerpts remain available after reopening the chat, subject to current permissions.

## What is stored?

[Flyway V13](../../backend/src/main/resources/db/migration/V13__conversation_threads.sql) preserves the previous default thread for each user and base and permits additional conversations.

| Table | Purpose |
| --- | --- |
| `conversations` | Owner, organization, knowledge base, title, creation and update times, default flag and revision. |
| `messages` | One row for the question and one for the answer. The answer records which document versions were available. |
| `message_citations` | Links a reply to a real chunk and document. Stores the page, score and verified quote. Older citations can display the full referenced passage. |

The [conversation store](../../backend/src/main/java/com/nexamind/conversation/infrastructure/JdbcConversationStore.java) and PostgreSQL row-level security check the owner. Even an organization administrator cannot open another member's chats. When someone loses access to a source, affected answers and their citations are withheld. The user's own questions remain visible. Deleting a conversation removes its messages and citations. It leaves uploaded documents and usage totals intact. The separate answer cache expires after 120 seconds.

## API walkthrough

Use the authentication and organization headers in the [API reference](../DEMO.md#api-and-behavior). All paths here start with `/api/v1/knowledge-bases/{base}`.

1. `POST /conversations` with `{"title":"Leave policy"}` returns the conversation ID. An empty title is filled from the first question.
2. `POST /conversations/{id}/questions` with `{"question":"When does unused leave expire?"}` returns a reply with `result.answer` and `result.citations`.
3. `GET /conversations` lists the user's threads. `GET /conversations/{id}/messages?page=0&size=30` retrieves the latest messages. The workspace displays each page in reading order.
4. `DELETE /conversations/{id}` returns `204`. Trying to reopen a deleted or inaccessible thread returns `404`.

## Interview questions

**How does a follow-up work?** For a short question such as “When does it expire?”, the retrieval query can include up to 400 characters of the previous question in that chat. The previous answer must still have accessible evidence. The model gets fresh document excerpts and the current question. This keeps context small and avoids treating earlier AI output as fact.

**What if two tabs ask at once?** Each reads the current thread revision before inference. Saving increments it. A second reply based on the old revision fails with `409` so it cannot silently overwrite the conversation order.

**Why store the quote?** It lets the reader check which words support a specific answer. The filename and page come from database records, and access is checked again when loading history.

**What if saving a citation fails?** The database transaction rolls back the message pair, citation and usage update together.
