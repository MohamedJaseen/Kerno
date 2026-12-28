"use client";

import { useCallback, useEffect, useState } from "react";
import { Client, Document, Entity } from "./client";
import { Questions } from "./questions";

export function Library({ base, api }: { base: Entity; api: Client }) {
  const path = `/knowledge-bases/${base.id}`;
  const [docs, setDocs] = useState<Document[]>([]);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const reload = useCallback(async () => {
    const entries = await api.all<Document>(`${path}/documents`);
    setDocs(entries); setLoading(false);
  }, [api, path]);
  const processing = docs.some(doc => ["UPLOADED", "PROCESSING"].includes(doc.status));
  useEffect(() => {
    let live = true;
    const refresh = () => reload().catch(e => {if (live) {setError(e.message); setLoading(false);}});
    const start = setTimeout(refresh, 0);
    const interval = setInterval(refresh, processing ? 2500 : 30000);
    return () => {live = false; clearTimeout(start); clearInterval(interval);};
  }, [reload, processing]);

  async function action(fn: () => Promise<unknown>) {
    setError(""); setBusy(true);
    try { await fn(); await reload(); }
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
          const body = new FormData(); body.set("file", file);
          e.target.value = "";
          action(() => api.request(`${path}/documents`, "POST", body));
        }}/>
      </label>
    </div>
    {error && <p className="error" role="alert">{error}</p>}
    <div className="columns">
      <section className="panel">
        <div className="row apart"><h3>Documents <small>{docs.length}</small></h3>
          <button className="quiet" onClick={() => reload().catch(e => setError(e.message))} disabled={busy}>Refresh</button></div>
        <small>PDF, TXT or Markdown · 8 MiB max · Private by default</small>
        {busy && <p role="status">Working…</p>}
        {docs.length === 0 && <p className="empty">{loading ? "Loading documents…" : "Upload a document to start asking questions."}</p>}
        {docs.map(doc => {
          const url = `/documents/${doc.id}`;
          return <article key={doc.id}>
            <div className="row apart">
              <strong>{doc.filename}</strong><span className={`badge ${doc.status}`}>{doc.status.toLowerCase()}</span>
            </div>
            <small>Version {doc.version} · {Math.ceil(doc.sizeBytes / 1024)} KB · {doc.shared ? "Shared with members" : "Admins only"}</small>
            <div className="row actions">
              <button className="quiet" onClick={() => action(() => api.download(doc))}>Download</button>
              <button className="quiet" disabled={busy} onClick={() => action(() =>
                api.request(`${url}/permissions`, "PATCH", {shared: !doc.shared}))}>{doc.shared ? "Restrict" : "Share"}</button>
              {doc.status === "FAILED" && <button className="quiet" disabled={busy}
                onClick={() => action(() => api.request(url+"/retry","POST"))}>Retry</button>}
              <button className="quiet danger" disabled={busy} onClick={() => {
                if (confirm(`Permanently delete ${doc.filename} v${doc.version}?`)) action(() => api.send(url, "DELETE"));
              }}>Delete</button>
            </div>
          </article>;
        })}
      </section>
      <Questions key={docs.filter(d=>d.status==="READY").map(d=>d.id).join(",")} api={api} path={path} docs={docs}/>
    </div>
  </div>;
}
