import type { Document, Page } from "@/types/api";

export class Client {
  constructor(private readonly token: string, private readonly org?: string) {}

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
        413: "The file exceeds the upload size limit.",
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
    for (let page = 0; page < 100; page++) {
      const result = await this.request<Page<T>>(`${path}?size=100&page=${page}`, "GET", undefined, signal);
      rows.push(...result.items);
      if (!result.hasNext) return rows;
    }
    throw new Error("This view supports up to 10,000 items. Narrow the selection using the paginated API.");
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
