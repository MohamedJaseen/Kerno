import { useState } from "react";
import type { LibraryApi, Entity } from "@/services/client";
import { Questions } from "./questions";
import { DocumentSearch } from "./document-search";
import { useDocuments } from "@/hooks/use-documents";

export function Library({ base, api }: { base: Entity; api: LibraryApi }) {
  const {docs, loading, error: loadError, reload} = useDocuments(api);
  const ready = docs.filter(doc => doc.status === "COMPLETED").map(doc => doc.id).sort().join(",");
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
    {ready && !loadError && <DocumentSearch key={`${base.id}:${ready}`} search={api.search}/>}
    <div className="columns">
      <section className="panel">
        <div className="row apart"><h3>Documents <small>{docs.length}</small></h3>
          <button className="quiet" onClick={() => {setError(""); reload();}} disabled={busy}>Refresh</button></div>
        <small>PDF, TXT or Markdown · Private by default</small>
        {busy && <p role="status">Working…</p>}
        {docs.length === 0 && <p className="empty">{loading ? "Loading documents…" : "Upload a document to start asking questions."}</p>}
        {docs.map(doc => {
          return <article key={doc.id}>
            <div className="row apart">
              <strong>{doc.filename}</strong><span className={`badge ${doc.status}`}>{doc.status.toLowerCase()}</span>
            </div>
            <small>Version {doc.version} · {Math.ceil(doc.sizeBytes / 1024)} KiB · {doc.shared ? "Shared with members" : "Admins only"}</small>
            <details className="file-details">
              <summary>Document details</summary>
              <dl>
                <dt>Uploaded</dt><dd><time dateTime={doc.createdAt}>{new Date(doc.createdAt).toLocaleString()}</time></dd>
                <dt>File type</dt><dd>{doc.mimeType}</dd>
                <dt>Size</dt><dd>{doc.sizeBytes.toLocaleString()} bytes</dd>
                <dt>SHA-256</dt><dd><code>{doc.checksum}</code></dd>
              </dl>
            </details>
            {doc.status === "FAILED" && <p>Processing failed. Check that the file contains readable text, or retry if the service was unavailable.</p>}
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
