# Session 11 — Answering from documents

**Retrieval-augmented generation (RAG)** means looking up relevant material before asking a language model to answer. For example, the model can look up the annual leave policy for the selected employer without having learned that private policy during training.

## Follow one question

1. In **Ask NexaMind**, enter “How many days of paid annual leave do employees receive?”
2. [Spring](../../backend/src/main/java/com/nexamind/conversation/application/QuestionService.java) checks the user's identity, active membership, knowledge base, conversation ownership and readable document versions.
3. On an uncached request, the default retrieval strategy embeds the question with MiniLM. It searches pgvector and combines those passages with keyword matches. The separate `/search` feature remains cosine-only.
4. The [pipeline](../../ai-service/app/application/answering.py) excludes unauthorized passages and obvious attempts to override instructions. It selects up to four complete chunks within the configured character budget.
5. The [prompt](../../ai-service/app/generation/prompts.py) separates the system rules from the question and numbered passages. The model receives text and local source numbers. It has no database credentials, storage keys or authority to choose a tenant.
6. The [chat adapter](../../ai-service/app/infrastructure/chat.py) asks for JSON containing the sentence that answers the question and its source number. The displayed answer uses the model's selected document wording. This deliberately limits paraphrasing.
7. [Citation validation](../../ai-service/app/citations/validation.py) checks the number against the actual retrieved passages and verifies the quote verbatim. If the model returns just a quotation, the adapter accepts it only when exactly one authorized passage in the prompt contains that text. An incorrect source number is never replaced. A separate answer supplied by a provider must also be supported by the quotes.
8. Spring rechecks access and matches the excerpt to the stored chunk, document and page. It supplies the actual document name and commits the question, answer, citation and usage together.

When the evidence is missing or invalid, the answer is:

> I could not find sufficient information in the uploaded documents.

There are no citations in that response. An unavailable provider returns a temporary service error so a user can try again.

## Settings and limitations

See the [LLM setup guide](../DEMO.md#llm-and-private-conversations). The optional local profile uses Qwen2.5-1.5B-Instruct through llama.cpp. Hosted chat requires an approved HTTPS endpoint, model ID and secret API key. The lightweight demo without an LLM extracts a sentence using text matching.

The model deadline defaults to 30 seconds. A 42-second overall FastAPI deadline also covers retrieval. The default source budget is 3,040 characters; an individual chunk has at most 760. A simple filter rejects common commands such as “ignore previous instructions.” This is a basic precaution. A model can still choose an irrelevant sentence, and quoting a source cannot establish whether the document itself is accurate.

## Interview questions

**Why do we use two models?** MiniLM turns the question into numbers for retrieval. The language model reads the evidence and selects the answer.

**Why check permissions twice?** Sharing can change while a model is running. The second check prevents a stale response from being saved and shown.

**What is prompt injection?** A user or document can contain instructions that try to override the intended task. The system separates instructions from data, limits context, checks for common override attempts and validates output independently.

**How do you prevent invented references?** The application checks each quote against the passages supplied to the model. It reads the actual IDs, page and document name from authorized records and verifies the quote again before saving it.
