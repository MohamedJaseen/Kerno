"use client";

import { useEffect, useState } from "react";
import { Client, Document, Message, Reply } from "./client";

type Usage = { questions: number; estimatedCost: number; inputTokens: number; outputTokens: number };
export function Questions({api, path, docs}: {api: Client; path: string; docs: Document[]}) {
  const [question, setQuestion] = useState("");
  const [reply, setReply] = useState<Reply>();
  const [history, setHistory] = useState<Message[]>([]);
  const [usage, setUsage] = useState<Usage>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const ready = docs.filter(doc => doc.status === "READY").length;
  useEffect(() => {
    let live = true;
    Promise.all([api.request<Message[]>(path+"/messages"), api.request<Usage>(path+"/usage")])
      .then(([messages, totals]) => {if (live) {setHistory(messages); setUsage(totals);}})
      .catch(e => {if (live) setError(e.message);});
    return () => {live = false;};
  }, [api, path, reply]);
  const latest = history.find(m => m.id === reply?.messageId);
  return <section className="panel ask">
    <h3>Ask NexaMind</h3>
    <small>{ready ? "Using the latest readable version of each ready file." : "Waiting for a ready document."}</small>
    <form onSubmit={async e => {
      e.preventDefault(); setBusy(true); setError("");
      try {setReply(await api.request<Reply>(path+"/questions","POST",{question})); setQuestion("");}
      catch (e) {setError((e as Error).message);}
      finally {setBusy(false);}
    }}>
      <textarea rows={3} placeholder="Ask a question about these documents…" aria-label="Question"
        value={question} onChange={e => setQuestion(e.target.value)} maxLength={1500}/>
      <button disabled={busy || !ready || !question.trim()}>{busy ? "Finding evidence…" : "Ask a question  →"}</button>
    </form>
    {error && <p role="alert" className="error">{error}</p>}
    {reply && <div aria-live="polite">
      <div className="eyebrow">{reply.result.model === "extractive" ? "Extracted passage" : "Answer"}</div>
      <p className="answer">{reply.result.answer}</p>
      {reply.result.citations.map(c => <details key={c.chunkId} open>
        <summary>{docs.find(d => d.id === c.documentId)?.filename} · Page {c.page}</summary>
        <blockquote><mark>{c.quote}</mark></blockquote>
      </details>)}
      <div className="row"><small>Helpful?</small>
        {[true,false].map(flag => <button key={String(flag)} className={latest?.helpful === flag ? "selected" : "quiet"}
          onClick={async () => {
            try {
              await api.send(`${path}/messages/${reply.messageId}/feedback`, "POST", { helpful: flag });
              setHistory(history.map(m => m.id === reply.messageId ? {...m, helpful:flag} : m));
            } catch(e) {setError((e as Error).message);}
          }}>{flag ? "Yes" : "No"}</button>)}
      </div>
    </div>}
    <details><summary>My history · {history.length} messages</summary>
      {history.slice().reverse().map(m => <article key={m.id}>
        <small>{m.role === "USER" ? "You" : "NexaMind"}</small><p>{m.content}</p>
      </article>)}
    </details>
    {usage && <small>My organization usage · {usage.questions} questions · {usage.inputTokens+usage.outputTokens} tokens · ${usage.estimatedCost.toFixed(4)} estimated</small>}
  </section>;
}
