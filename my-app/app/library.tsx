import { useEffect, useState } from "react";
import type { LibraryApi, Document, Entity } from "./client";
import { Questions } from "./questions";

function useDocuments(api: Pick<LibraryApi, "list">) {
  const [docs, setDocs] = useState<Document[]>([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    const {signal} = controller;
    let timer: ReturnType<typeof setTimeout>;
    async function refresh() {
      let delay = 30000;
      try {
        const rows = await api.list(signal);
        if (signal.aborted) return;
        setDocs(rows);
        setError("");
        if (rows.some(d => ["UPLOADED", "PROCESSING"].includes(d.status))) delay = 2500;
      } catch (e) {
        if (signal.aborted) return;
        setDocs([]);
        setError((e as Error).message);
      }
      setLoading(false);
      timer = setTimeout(refresh, delay);
    }
    void refresh();
    return () => {controller.abort(); clearTimeout(timer);};
  }, [api, revision]);
  return {docs, loading, error, reload: () => setRevision(value => value + 1)};
}

export function Library({ base, api }: { base: Entity; api: LibraryApi }) {
  const {docs, loading, error: loadError, reload} = useDocuments(api);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  async function action(fn: () => Promise<unknown>) {
    setError(""); setBusy(true);
    try { await fn(); reload(); }
    catch (e) { setError((e as Error).message); }
    finally {setBusy(false);}
  }
  return <div className="content">
    <div className="row apart heading">
      <div><span className="eyebrow">Knowledge base</span><h2>{base.name}</h2></div>
      <label className="upload">＋ Upload file
        <input aria-label="Upload file" type="file" disabled={busy} accept=".pdf,.txt,.md" onChange={e => {
          const file = e.target.files?.[0];
          if (!file) return;
          e.target.value = "";
          action(() => api.upload(file));
        }}/>
      </label>
    </div>
    {(error || loadError) && <p className="error" role="alert">{error || loadError}</p>}
    <div className="columns">
      <section className="panel">
        <div className="row apart"><h3>Documents <small>{docs.length}</small></h3>
          <button className="quiet" onClick={() => {setError(""); reload();}} disabled={busy}>Refresh</button></div>
        <small>PDF, TXT or Markdown · 8 MiB max · Private by default</small>
        {busy && <p role="status">Working…</p>}
        {docs.length === 0 && <p className="empty">{loading ? "Loading documents…" : "Upload a document to start asking questions."}</p>}
        {docs.map(doc => {
          return <article key={doc.id}>
            <div className="row apart">
              <strong>{doc.filename}</strong><span className={`badge ${doc.status}`}>{doc.status.toLowerCase()}</span>
            </div>
            <small>Version {doc.version} · {Math.ceil(doc.sizeBytes / 1024)} KB · {doc.shared ? "Shared with members" : "Admins only"}</small>
            <div className="row actions">
              <button className="quiet" onClick={() => action(() => api.download(doc))}>Download</button>
              <button className="quiet" disabled={busy} onClick={() => action(() =>
                api.share(doc.id, !doc.shared))}>{doc.shared ? "Restrict" : "Share"}</button>
              {doc.status === "FAILED" && <button className="quiet" disabled={busy}
                onClick={() => action(() => api.retry(doc.id))}>Retry</button>}
              <button className="quiet danger" disabled={busy} onClick={() => {
                if (confirm(`Permanently delete ${doc.filename} v${doc.version}?`)) action(() => api.remove(doc.id));
              }}>Delete</button>
            </div>
          </article>;
        })}
      </section>
      {!loadError && <Questions api={api.questions} docs={docs}/>}
    </div>
  </div>;
}
