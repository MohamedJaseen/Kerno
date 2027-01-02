import { useEffect, useRef, useState } from "react";
import type { QuestionsApi, Document, Message, Usage } from "@/services/client";
import type { Conversation } from "@/types/api";

export function Questions({api, docs}: {api: QuestionsApi; docs: Document[]}) {
  const [threads, setThreads] = useState<Conversation[]>([]);
  const [thread, setThread] = useState("");
  const [question, setQuestion] = useState("");
  const [revision, setRevision] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [usage, setUsage] = useState<Usage>();
  const active = useRef<AbortController | null>(null);
  const scope = docs.filter(d => d.status === "COMPLETED").map(d => d.id).sort().join(",");

  useEffect(() => {
    const controller = new AbortController();
    const {signal} = controller;
    Promise.all([api.conversations(signal), api.usage()]).then(([rows, totals]) => {
      if (signal.aborted) return;
      setThreads(rows);
      setUsage(totals);
    }).catch(e => { if (!signal.aborted) setError(e.message); });
    return () => controller.abort();
  }, [api, revision]);

  useEffect(() => () => active.current?.abort(), [scope]);

  function select(id: string) {
    setThread(id);
    setQuestion("");
    setError("");
  }

  async function save(send: boolean) {
    if (busy) return;
    const controller = new AbortController();
    active.current = controller;
    setBusy(true);
    setError("");
    try {
      let id = thread;
      if (!id || !send) {
        const created = await api.create(controller.signal);
        if (controller.signal.aborted) return;
        id = created.id;
        setThreads(rows => [created, ...rows]);
        setThread(id);
      }
      if (send) await api.ask(id, question.trim(), controller.signal);
      if (!controller.signal.aborted) setQuestion("");
    } catch (e) {
      if (!controller.signal.aborted) setError((e as Error).message);
    } finally {
      setRevision(value => value + 1);
      setBusy(false);
      active.current = null;
    }
  }

  async function remove() {
    if (!thread || !confirm("Delete this conversation and its messages?")) return;
    setBusy(true);
    try {
      await api.remove(thread);
      select("");
      setThreads(rows => rows.filter(row => row.id !== thread));
      setRevision(value => value + 1);
    } catch (e) { setError((e as Error).message); }
    finally { setBusy(false); }
  }

  return <section className="panel ask" aria-label="Document conversations">
    <div className="row apart">
      <h3>Ask NexaMind</h3>
      <button className="quiet" disabled={busy} onClick={() => save(false)}>＋ New chat</button>
    </div>
    <div className="row chat-tools">
      <select aria-label="Conversation" value={thread} disabled={busy} onChange={e => select(e.target.value)}>
        <option value="">Start a conversation</option>
        {threads.map(row => <option key={row.id} value={row.id}>
          {row.title} · {new Date(row.updatedAt).toLocaleString()}
        </option>)}
      </select>
      {thread && <button className="quiet danger" disabled={busy} onClick={remove}>Delete chat</button>}
    </div>
    <small>{scope ? "Answers use the latest readable version of each ready file." : "Waiting for a ready document."}</small>
    {thread && <Transcript key={`${thread}:${scope}:${revision}`} api={api} thread={thread}/>}
    <form onSubmit={e => { e.preventDefault(); void save(true); }}>
      <textarea rows={3} placeholder="Ask a question about these documents…" aria-label="Question"
        value={question} disabled={busy} onChange={e => setQuestion(e.target.value)} maxLength={1500}/>
      <button disabled={busy || !scope || !question.trim()}>{busy ? "Working…" : "Ask a question  →"}</button>
    </form>
    {error && <p role="alert" className="error">{error}</p>}
    {usage && <small>My organization usage · {usage.questions} questions · {usage.inputTokens+usage.outputTokens} tokens · ${usage.estimatedCost.toFixed(4)} estimated</small>}
  </section>;
}

function Transcript({api, thread}: {api: QuestionsApi; thread: string}) {
  const [messages, setMessages] = useState<Message[]>([]);
  const [page, setPage] = useState(0);
  const [more, setMore] = useState(false);
  const [error, setError] = useState("");
  const log = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const controller = new AbortController();
    api.history(thread, page, controller.signal).then(result => {
      if (controller.signal.aborted) return;
      setMessages(rows => [...result.items.slice().reverse(), ...rows]);
      setMore(result.hasNext);
    }).catch(e => { if (!controller.signal.aborted) setError(e.message); });
    return () => controller.abort();
  }, [api, thread, page]);
  useEffect(() => {
    if (page === 0 && log.current) log.current.scrollTop = log.current.scrollHeight;
  }, [messages.length, page]);

  async function rate(id: string, helpful: boolean) {
    try {
      await api.feedback(id, helpful);
      setMessages(rows => rows.map(m => m.id === id ? {...m, helpful} : m));
    } catch (e) { setError((e as Error).message); }
  }

  return <div className="transcript" ref={log} role="log" aria-label="Conversation history">
    {more && <button className="quiet" onClick={() => {setMore(false); setPage(page + 1);}}>Earlier messages</button>}
    {messages.map(m => <article key={m.id}>
      <div className="eyebrow">{m.role === "USER" ? "You" : "NexaMind"}</div>
      <p className={m.role === "ASSISTANT" ? "answer" : ""}>{m.content}</p>
      {m.citations.map(c => <details key={c.chunkId} open={m === messages.at(-1)}>
        <summary>{c.documentName} · Page {c.page}</summary>
        <blockquote><mark>{c.quote}</mark></blockquote>
      </details>)}
      {m.role === "ASSISTANT" && <div className="row"><small>Helpful?</small>
        {[true,false].map(flag => <button key={String(flag)} aria-pressed={m.helpful === flag}
          className={m.helpful === flag ? "selected" : "quiet"} onClick={() => rate(m.id, flag)}>
          {flag ? "Yes" : "No"}
        </button>)}
      </div>}
    </article>)}
    {error && <p role="alert" className="error">{error}</p>}
  </div>;
}
