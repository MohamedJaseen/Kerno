"use client";

import { useMemo, useState } from "react";
import { Client, Entity } from "./client";
import { Workspace } from "./workspace";

type Invite = { id: string; organizationName: string; role: string };

function Brand() {
  return <div className="brand">
    <svg width="32" height="32" viewBox="0 0 32 32" aria-hidden>
      <rect width="32" height="32" fill="currentColor" rx="9"/>
      <path d="M8 23V9l16 14V9M16 6v8m0 4v8" fill="none" stroke="#fff" strokeWidth="2.5" strokeLinejoin="round"/>
    </svg>NexaMind <small>AI</small>
  </div>;
}

function SignIn({ connect }: { connect: (token: string, orgs: Entity[]) => void }) {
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
      try { connect(token, await new Client(token).all<Entity>("/organizations")); }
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

function Home({ token, initial, logout }: { token: string; initial: Entity[]; logout: () => void }) {
  const api = useMemo(() => new Client(token), [token]);
  const [orgs, setOrgs] = useState(initial);
  const [org, setOrg] = useState(initial[0]?.id ?? "");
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
        const rows = await api.all<Invite>("/invitations");
        setInvites(rows);
        if (!rows.length) setError("No invitations are waiting for you.");
      })}>Check invitations</button>
      {invites.map(i => <div className="row" key={i.id}>{i.organizationName}
        <button onClick={() => run(async () => {
          const path = `/invitations/${i.id}/accept`;
          await api.request(path,"POST");
          const rows = await api.all<Entity>("/organizations");
          setOrgs(rows); setOrg(rows.find(o => !orgs.some(old => old.id===o.id))?.id ?? rows[0].id);
          setInvites([]); setManage(false);
        })}>Accept invitation</button></div>)}
      <hr/>
      <form onSubmit={e => {
        e.preventDefault();
        const body = Object.fromEntries(new FormData(e.currentTarget));
        run(async () => {
          const created = await api.request<Entity>("/organizations","POST",body);
          setOrgs([...orgs,created]); setOrg(created.id); setManage(false);
        });
      }}>
        <label>Organization name<input name="name" placeholder="Northstar Labs" required maxLength={200}/></label>
        <label>Unique slug<input name="slug" pattern="[a-z0-9]+(-[a-z0-9]+)*" maxLength={100} placeholder="northstar-labs" required/></label>
        <button>Create organization</button>
      </form>
      {error && <p role="status" className="error">{error}</p>}
    </main> : <Workspace key={org} token={token} org={org}/>}
  </>;
}

export default function Page() {
  const [session, setSession] = useState<{token: string; orgs: Entity[]}>();
  return session ? <Home token={session.token} initial={session.orgs} logout={() => setSession(undefined)}/>
    : <SignIn connect={(token, orgs) => setSession({token, orgs})}/>;
}
