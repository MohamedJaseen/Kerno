"use client";

import { useEffect, useMemo, useState } from "react";
import { Client, Entity } from "./client";
import { Library } from "./library";

export function Workspace({ token, org }: { token: string; org: string }) {
  const api = useMemo(() => new Client(token, org), [token, org]);
  const [bases, setBases] = useState<Entity[]>([]);
  const [selected, select] = useState<Entity>();
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState("");
  const [status, setStatus] = useState("");
  useEffect(() => {
    let live = true;
    api.all<Entity>("/knowledge-bases").then(rows => {
      if (live) {setBases(rows); select(rows[0]); setCreating(!rows.length);}
    }).catch(e => { if (live) setError(e.message); });
    return () => {live = false;};
  }, [api]);

  return <main className="workspace">
    <aside>
      <div className="row apart"><span className="eyebrow">Knowledge bases</span>
        <button className="mini" aria-label="Create knowledge base" onClick={() => setCreating(true)}>+</button>
      </div>
      {creating && <form onSubmit={async e => {
        e.preventDefault();
        try {
          const name = new FormData(e.currentTarget).get("name");
          const kb = await api.request<Entity>("/knowledge-bases", "POST", {name});
          setBases([...bases, kb]); select(kb); setCreating(false); setError("");
        } catch(e) {setError((e as Error).message);}
      }}>
        <input aria-label="Knowledge base name" name="name" placeholder="Knowledge base name" required maxLength={200}/>
        <button>Create base</button>
      </form>}
      {error && <p className="error" role="alert">{error}</p>}
      <nav>{bases.map(base => <button className={selected?.id === base.id ? "selected" : "quiet"}
        key={base.id} onClick={() => select(base)}>{base.name}</button>)}</nav>
      <details><summary>Invite a teammate</summary>
        <form onSubmit={async e => {
          e.preventDefault();
          const form = e.currentTarget;
          try {
            await api.request(`/organizations/${org}/members`, "POST", Object.fromEntries(new FormData(form)));
            form.reset(); setStatus("Invitation added to their inbox.");
          } catch (e) {setStatus((e as Error).message);}
        }}>
          <input required name="email" aria-label="Teammate email" type="email" placeholder="Email address"/>
          <select name="role" aria-label="Role"><option value="MEMBER">Member</option>
            <option value="ORG_ADMIN">Administrator</option></select>
          <button>Invite</button>
          <small role="status">{status}</small>
        </form>
      </details>
    </aside>
    {selected ? <Library key={selected.id} base={selected} api={api}/> :
      <section className="empty"><h2>{creating ? "Create your first knowledge base" : "Choose a knowledge base"}</h2>
        <p>Use the sidebar to organize a set of related documents.</p></section>}
  </main>;
}
