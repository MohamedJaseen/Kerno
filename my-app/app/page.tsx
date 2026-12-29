"use client";

import { useMemo, useState } from "react";
import { connect, Invite, Session } from "./client";
import { Workspace } from "./workspace";

function Brand() {
  return <div className="brand">
    <svg width="32" height="32" viewBox="0 0 32 32" aria-hidden>
      <rect width="32" height="32" fill="currentColor" rx="9"/>
      <path d="M8 23V9l16 14V9M16 6v8m0 4v8" fill="none" stroke="#fff" strokeWidth="2.5" strokeLinejoin="round"/>
    </svg>NexaMind <small>AI</small>
  </div>;
}

function SignIn({ onSuccess }: { onSuccess: (session: Session) => void }) {
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  return <main className="login">
    <section className="intro">
      <Brand/>
      <div>
        <span className="eyebrow">Knowledge workspace</span>
        <h1>Answers with<br/>the evidence<br/><em>in reach.</em></h1>
        <p>Search private documents and follow each answer back to the page it came from.</p>
      </div>
      <div className="lines" aria-hidden>{Array.from({length: 16}, (_, n) =>
        <i key={n} style={{transform: `rotate(${n * 3}deg) translateY(${n * 5}px)`}}/>)}</div>
    </section>
    <section className="signin"><form onSubmit={async e => {
      e.preventDefault();
      const token = String(new FormData(e.currentTarget).get("token")).trim();
      setError(""); setBusy(true);
      try { onSuccess(await connect(token)); }
      catch (err) { setError((err as Error).message); }
      finally { setBusy(false); }
    }}>
      <span className="eyebrow">Secure access</span><h2>Open your workspace</h2>
      <p>Use an access token from your organization’s identity provider or your local demo.</p>
      <label htmlFor="token">Access token</label>
      <input id="token" type="password" autoComplete="off" name="token" placeholder="Paste your access token" required/>
      {error && <p className="error" role="alert">{error}</p>}
      <button disabled={busy}>{busy ? "Connecting…" : "Continue  →"}</button>
      <small>Your token stays in this tab’s memory. Refreshing signs you out.</small>
    </form></section>
  </main>;
}

function Home({ api, logout }: { api: Session; logout: () => void }) {
  const [orgs, setOrgs] = useState(api.initial);
  const [org, setOrg] = useState(api.initial[0]?.id ?? "");
  const workspace = useMemo(() => api.workspace(org), [api, org]);
  const [invites, setInvites] = useState<Invite[]>([]);
  const [manage, setManage] = useState(!org);
  const [error, setError] = useState("");
  async function run(fn: () => Promise<void>) {
    setError("");
    try { await fn(); } catch (e) { setError((e as Error).message); }
  }
  return <>
    <header><Brand/><div className="row">
      {org && <select aria-label="Organization" value={org} onChange={e => setOrg(e.target.value)}>
        {orgs.map(o => <option key={o.id} value={o.id}>{o.name}</option>)}
      </select>}
      <button className="quiet" onClick={() => {setManage(!manage); setError("");}}>
        {manage && org ? "Back to workspace" : "Organizations"}
      </button>
      <button className="quiet" onClick={logout}>Sign out</button>
    </div></header>
    {manage || !org ? <main className="setup">
      <span className="eyebrow">Organizations</span><h2>Join or create a workspace</h2>
      <button className="outline" onClick={() => run(async () => {
        const rows = await api.invitations();
        setInvites(rows);
        if (!rows.length) setError("No invitations are waiting for you.");
      })}>Check invitations</button>
      {invites.map(i => <div className="row" key={i.id}>{i.organizationName}
        <button onClick={() => run(async () => {
          const rows = await api.accept(i.id);
          setOrgs(rows); setOrg(i.organizationId);
          setInvites([]); setManage(false);
        })}>Accept invitation</button></div>)}
      <hr/>
      <form onSubmit={e => {
        e.preventDefault();
        const body = new FormData(e.currentTarget);
        run(async () => {
          const created = await api.create(body);
          setOrgs([...orgs,created]); setOrg(created.id); setManage(false);
        });
      }}>
        <label>Organization name<input name="name" placeholder="Northstar Labs" required maxLength={200}/></label>
        <label>Unique slug<input name="slug" pattern="[a-z0-9]+(-[a-z0-9]+)*" maxLength={100} placeholder="northstar-labs" required/></label>
        <button>Create organization</button>
      </form>
      {error && <p role="status" className="error">{error}</p>}
    </main> : <Workspace key={org} api={workspace}/>}
  </>;
}

export default function Page() {
  const [session, setSession] = useState<Session>();
  return session ? <Home api={session} logout={() => setSession(undefined)}/>
    : <SignIn onSuccess={setSession}/>;
}
