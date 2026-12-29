import { useEffect, useState } from "react";
import type { LibraryApi, Document } from "@/services/client";

export function useDocuments(api: Pick<LibraryApi, "list">) {
  const [docs, setDocs] = useState<Document[]>([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    const {signal} = controller;
    let timer: ReturnType<typeof setTimeout>;
    async function refresh() {
      let delay = 30000;
      try {
        const rows = await api.list(signal);
        if (signal.aborted) return;
        setDocs(rows);
        setError("");
        if (rows.some(d => ["UPLOADED", "PROCESSING"].includes(d.status))) delay = 2500;
      } catch (e) {
        if (signal.aborted) return;
        setDocs([]);
        setError((e as Error).message);
      }
      setLoading(false);
      timer = setTimeout(refresh, delay);
    }
    void refresh();
    return () => {controller.abort(); clearTimeout(timer);};
  }, [api, revision]);
  return {docs, loading, error, reload: () => setRevision(value => value + 1)};
}
