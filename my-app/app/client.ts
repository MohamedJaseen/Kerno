export type Entity = { id: string; name: string };
type Page<T> = { items: T[]; hasNext: boolean };
export type Invite = { id: string; organizationId: string; organizationName: string; role: string };
export type Usage = { questions: number; estimatedCost: number; inputTokens: number; outputTokens: number };
export type Document = {
  id: string; filename: string; version: number; shared: boolean;
  status: "READY" | "PROCESSING" | "UPLOADED" | "FAILED"; sizeBytes: number;
};
export type Message = { id: string; role: string; content: string; helpful: boolean | null };
export type Citation = { chunkId: string; documentId: string; page: number; quote: string };
export type Reply = { messageId: string; result: { answer: string; model: string; citations: Citation[] } };

class Client {
  constructor(private token: string, private org?: string) {}

  private async fetch(path: string, method: string, body?: object, signal?: AbortSignal) {
    const headers = new Headers({ Authorization: `Bearer ${this.token}` });
    if (this.org) headers.set("X-Organization-Id", this.org);
    if (body && !(body instanceof FormData)) headers.set("Content-Type", "application/json");
    const timeout = AbortSignal.timeout(55000);
    const res = await fetch(`/api/v1${path}`, {
      headers, method, cache: "no-store",
      body: body instanceof FormData ? body : JSON.stringify(body),
      signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
    });
    if (!res.ok) {
      const problem = await res.json().catch(() => ({}));
      throw new Error(problem.detail ?? ({
        401: "Sign in with a valid, unexpired access token.",
        403: "This action requires additional permissions.",
        404: "This item is no longer available.",
        413: "Choose a file smaller than 8 MiB.",
        429: "Too many questions. Please try again in a minute.",
      }[res.status] ?? `Request failed (${res.status}).`));
    }
    return res;
  }

  async request<T>(path: string, method = "GET", data?: object, signal?: AbortSignal): Promise<T> {
    const response = await this.fetch(path, method, data, signal);
    return response.json();
  }

  async send(path: string, method: string, data?: object) {
    await this.fetch(path, method, data);
  }

  async all<T>(path: string, signal?: AbortSignal) {
    const rows: T[] = [];
    for (let page = 0; ; page++) {
      const result = await this.request<Page<T>>(`${path}?size=100&page=${page}`, "GET", undefined, signal);
      rows.push(...result.items);
      if (!result.hasNext) return rows;
    }
  }

  async download(doc: Document) {
    const response = await this.fetch(`/documents/${doc.id}/download`, "GET");
    const url = URL.createObjectURL(await response.blob());
    const link = window.document.createElement("a");
    link.href = url;
    link.download = doc.filename;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 10000);
  }
}

function questions(http: Client, base: string) {
  return {
    ask: (question: string, signal: AbortSignal) =>
      http.request<Reply>(`${base}/questions`, "POST", {question}, signal),
    history: () => http.request<Message[]>(`${base}/messages`),
    usage: () => http.request<Usage>(`${base}/usage`),
    feedback: (id: string, helpful: boolean) => http.send(`${base}/messages/${id}/feedback`, "POST", {helpful}),
  };
}

function library(http: Client, id: string) {
  const base = `/knowledge-bases/${id}`;
  return {
    list: (signal: AbortSignal) => http.all<Document>(`${base}/documents`, signal),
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
