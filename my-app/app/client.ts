export type Entity = { id: string; name: string };
export type Page<T> = { items: T[]; hasNext: boolean };
export type Document = {
  id: string; filename: string; version: number; shared: boolean;
  status: "READY" | "PROCESSING" | "UPLOADED" | "FAILED"; sizeBytes: number;
};
export type Message = { id: string; role: string; content: string; helpful: boolean | null };
export type Citation = { chunkId: string; documentId: string; page: number; quote: string };
export type Reply = { messageId: string; result: { answer: string; model: string; citations: Citation[] } };

export class Client {
  constructor(private token: string, private org?: string) {}

  private async fetch(path: string, method: string, body?: object) {
    const headers = new Headers({ Authorization: `Bearer ${this.token}` });
    if (this.org) headers.set("X-Organization-Id", this.org);
    if (body && !(body instanceof FormData)) headers.set("Content-Type", "application/json");
    const res = await fetch(`/api/v1${path}`, {
      headers, method, cache: "no-store",
      body: body instanceof FormData ? body : JSON.stringify(body),
      signal: AbortSignal.timeout(55000),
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

  async request<T>(path: string, method = "GET", data?: object): Promise<T> {
    const response = await this.fetch(path, method, data);
    return response.json();
  }

  async send(path: string, method: string, data?: object) {
    await this.fetch(path, method, data);
  }

  async all<T>(path: string) {
    const rows: T[] = [];
    for (let page = 0; ; page++) {
      const result = await this.request<Page<T>>(`${path}?size=100&page=${page}`);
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
