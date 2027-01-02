import { Client } from "@/lib/http";
import type { Entity, Document, Message, Invite, Reply, Usage, SearchHit, Conversation, Page } from "@/types/api";
export type { Entity, Document, Message, Invite, Reply, Usage } from "@/types/api";

function questions(http: Client, base: string) {
  const threads = `${base}/conversations`;
  return {
    conversations: (signal: AbortSignal) => http.all<Conversation>(threads, signal),
    create: (signal: AbortSignal) => http.request<Conversation>(threads, "POST", {}, signal),
    remove: (thread: string) => http.send(`${threads}/${thread}`, "DELETE"),
    ask: (thread: string, question: string, signal: AbortSignal) =>
      http.request<Reply>(`${threads}/${thread}/questions`, "POST", {question}, signal),
    history: (thread: string, page: number, signal: AbortSignal) =>
      http.request<Page<Message>>(`${threads}/${thread}/messages?page=${page}&size=30`, "GET", undefined, signal),
    usage: () => http.request<Usage>(`${base}/usage`),
    feedback: (id: string, helpful: boolean) => http.send(`${base}/messages/${id}/feedback`, "POST", {helpful}),
  };
}

function library(http: Client, id: string) {
  const base = `/knowledge-bases/${id}`;
  return {
    list: (signal: AbortSignal) => http.all<Document>(`${base}/documents`, signal),
    search: (query: string, signal: AbortSignal) =>
      http.request<{results: SearchHit[]}>(`${base}/search`, "POST", {query}, signal),
    upload(file: File) {
      const data = new FormData();
      data.set("file", file);
      return http.send(`${base}/documents`, "POST", data);
    },
    download: (doc: Document) => http.download(doc),
    share: (id: string, shared: boolean) => http.send(`/documents/${id}/permissions`, "PATCH", {shared}),
    retry: (id: string) => http.send(`/documents/${id}/retry`, "POST"),
    remove: (id: string) => http.send(`/documents/${id}`, "DELETE"),
    questions: questions(http, base),
  };
}

function workspace(token: string, org: string) {
  const http = new Client(token, org);
  return {
    bases: () => http.all<Entity>("/knowledge-bases"),
    create: (name: string) => http.request<Entity>("/knowledge-bases", "POST", {name}),
    invite: (data: FormData) => http.send(`/organizations/${org}/members`, "POST", Object.fromEntries(data)),
    library: (id: string) => library(http, id),
  };
}

export async function connect(token: string) {
  const http = new Client(token);
  const organizations = () => http.all<Entity>("/organizations");
  return {
    initial: await organizations(),
    invitations: () => http.all<Invite>("/invitations"),
    async accept(id: string) {
      await http.send(`/invitations/${id}/accept`, "POST");
      return organizations();
    },
    create: (data: FormData) => http.request<Entity>("/organizations", "POST", Object.fromEntries(data)),
    workspace: (org: string) => workspace(token, org),
  };
}

export type Session = Awaited<ReturnType<typeof connect>>;
export type WorkspaceApi = ReturnType<typeof workspace>;
export type LibraryApi = ReturnType<typeof library>;
export type QuestionsApi = ReturnType<typeof questions>;
