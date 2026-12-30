# Session 10 — Semantic search

**Semantic search** finds passages with similar meaning. In the [demo](../DEMO.md), open **People handbook** and enter `How much vacation time do staff get?` under **Search documents by meaning**. The matching passage uses “paid annual leave” and says employees receive 27 days. Try `How do I repair a motorcycle engine?` as an unrelated query.

## Search API

With `TOKEN`, `ORG_ID` and `BASE_ID` set for a readable knowledge base:

```sh
curl -X POST "http://127.0.0.1:8080/api/v1/knowledge-bases/$BASE_ID/search" \
  -H "Authorization: Bearer $TOKEN" \
  -H "X-Organization-Id: $ORG_ID" \
  -H "Content-Type: application/json" \
  -d '{"query":"How much vacation time do staff get?"}'
```

Example response with illustrative IDs and a rounded score:

```json
{
  "results": [{
    "chunkId": "cf466d1b-e27a-46f6-b9fc-e2fd319e8fa5",
    "documentId": "a99df128-77ca-42a4-86f9-b11ab31f8706",
    "documentName": "Guide.txt",
    "page": 2,
    "text": "Employees receive 27 days of paid annual leave per year. Unused leave expires in December.",
    "similarity": 0.555
  }]
}
```

`page` starts at 1 and can be null. A successful search with no close match returns `{"results":[]}`. The [wire contract](../../contracts/README.md#semantic-search) lists input limits and errors.

## How cosine similarity works

Imagine the query is an arrow pointing right: `[1, 0]`. A passage pointing mostly right, `[0.8, 0.6]`, has cosine similarity `0.8`. Another pointing straight up, `[0, 1]`, scores `0`. The first is a closer match. Real MiniLM vectors use 384 coordinates, but the comparison works the same way.

Cosine similarity is the dot product divided by the product of the two vector lengths. For unit vectors, it equals the dot product. It ranges from −1 to 1. A score of 0.8 describes alignment; it does not mean an answer has an 80% chance of being correct.

## What happens after Search?

1. [Spring](../../backend/src/main/java/com/nexamind/retrieval/application/DocumentSearchService.java) verifies active membership, checks the knowledge base and selects the latest readable completed version of each filename. With no readable versions it returns an empty list.
2. [FastAPI](../../ai-service/app/application/search.py) embeds the query with the same model used for document chunks. It receives the authorized IDs from Spring.
3. [PostgreSQL](../../ai-service/app/infrastructure/search_postgres.py) filters by organization, base, permitted documents and ready status. pgvector's `<=>` operator returns cosine **distance**. `1 - (embedding <=> query_vector)` converts that distance to similarity. The query orders by highest similarity, breaks ties by chunk ID and keeps five.
4. FastAPI drops scores below `SEARCH_MIN_SIMILARITY` (default `0.40`) and returns IDs and scores. Spring checks current access again and reads the matching text, document name and page under row-level security.
5. The workspace displays the passages in score order. Search does not call a chat model, mix in keyword results, rerank passages or record a conversation.

## Interview questions

**Why might I see fewer than five results?** Five is the maximum. Some passages can be inaccessible or below the relevance threshold. Multiple relevant passages may come from one document.

**How do you handle irrelevant queries?** A nearest-neighbor query can find a closest passage even when all matches are weak. A minimum score lets the service return an empty list. A fixed threshold can still miss useful passages or admit weak matches. Tune it against examples from your users.

**Why check access twice?** An administrator could revoke sharing while a query is running. The second check prevents the service from returning text that has just become private.

**Why use exact cosine scoring initially?** It finds the best five within the allowed scope. A global approximate search may miss a small tenant's passages after filtering. Exact scoring costs more as the readable collection grows.
