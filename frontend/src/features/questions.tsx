import { useEffect, useRef, useState } from "react";
import type { QuestionsApi, Document, Message, Reply, Usage } from "@/services/client";

export function Questions({api, docs}: {api: QuestionsApi; docs: Document[]}) {
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState<{scope: string; reply: Reply}>();
  const active = useRef<AbortController | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const scope = docs.filter(d => d.status === "COMPLETED").map(d => d.id).sort().join(",");
  // Never show an old reply again if a previously removed version becomes readable.
  if (answer && answer.scope !== scope) setAnswer(undefined);
  useEffect(() => {
    return () => active.current?.abort();
  }, [scope]);
  return <section className="panel ask">
    <h3>Ask NexaMind</h3>
    <small>{scope ? "Using the latest readable version of each ready file." : "Waiting for a ready document."}</small>
    <form onSubmit={async e => {
      e.preventDefault(); setBusy(true); setError("");
      const controller = new AbortController();
      active.current = controller;
      try {
        const reply = await api.ask(question, controller.signal);
        if (!controller.signal.aborted) {
          setAnswer({scope, reply});
          setQuestion(draft => draft === question ? "" : draft);
        }
      } catch (e) {
        if (!controller.signal.aborted) setError((e as Error).message);
      } finally {
        active.current = null;
        setBusy(false);
      }
    }}>
      <textarea rows={3} placeholder="Ask a question about these documents…" aria-label="Question"
        value={question} onChange={e => setQuestion(e.target.value)} maxLength={1500}/>
      <button disabled={busy || !scope || !question.trim()}>{busy ? "Finding evidence…" : "Ask a question  →"}</button>
    </form>
    {error && <p role="alert" className="error">{error}</p>}
    <Conversation key={scope} api={api} docs={docs} reply={answer?.reply}/>
  </section>;
}

function Conversation({api, docs, reply}: {
  api: Pick<QuestionsApi, "history" | "usage" | "feedback">; docs: Document[]; reply?: Reply;
}) {
  const [history, setHistory] = useState<Message[]>([]);
  const [usage, setUsage] = useState<Usage>();
  const [error, setError] = useState("");
  useEffect(() => {
    let live = true;
    Promise.all([api.history(), api.usage()])
      .then(([messages, totals]) => {if (live) {setHistory(messages); setUsage(totals); setError("");}})
      .catch(e => {if (live) setError(e.message);});
    return () => {live = false;};
  }, [api, reply]);
  const latest = history.find(m => m.id === reply?.messageId);
  return <>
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
              await api.feedback(reply.messageId, flag);
              setHistory(rows => rows.map(m => m.id === reply.messageId ? {...m, helpful:flag} : m));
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
  </>;
}
