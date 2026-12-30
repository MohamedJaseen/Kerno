import { useEffect, useRef, useState } from "react";
import type { LibraryApi } from "@/services/client";
import type { SearchHit } from "@/types/api";

export function DocumentSearch({search}: Pick<LibraryApi, "search">) {
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<SearchHit[]>();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const active = useRef<AbortController | null>(null);
  useEffect(() => () => active.current?.abort(), []);

  return <section className="panel document-search" aria-label="Semantic search">
    <form role="search" onSubmit={async event => {
      event.preventDefault();
      if (busy || !query.trim()) return;
      const controller = new AbortController();
      active.current = controller;
      setBusy(true);
      setError("");
      setResults(undefined);
      try {
        const response = await search(query.trim(), controller.signal);
        if (!controller.signal.aborted) setResults(response.results);
      } catch (e) {
        if (!controller.signal.aborted) setError((e as Error).message);
      } finally {
        setBusy(false);
        active.current = null;
      }
    }}>
      <label htmlFor="passage-query">Search documents by meaning</label>
      <div className="row">
        <input id="passage-query" type="search" maxLength={512} placeholder="Describe what you’re looking for…"
          value={query} disabled={busy} onChange={e => {
            setQuery(e.target.value);
            setResults(undefined);
            setError("");
          }}/>
        <button disabled={busy || !query.trim()}>{busy ? "Searching…" : "Search"}</button>
      </div>
    </form>
    {error && <p role="alert" className="error">{error}</p>}
    {results && <div aria-live="polite">
      <p role="status">{results.length
        ? `${results.length} matching passage${results.length === 1 ? "" : "s"}`
        : "No close matches. Try describing the topic another way."}</p>
      {results.map(hit => <article key={hit.chunkId}>
        <div className="row apart">
          <strong>{hit.documentName}{hit.page != null && ` · Page ${hit.page}`}</strong>
          <small>Cosine similarity: {hit.similarity.toFixed(3)}</small>
        </div>
        <p>{hit.text}</p>
      </article>)}
    </div>}
  </section>;
}
