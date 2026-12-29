export type Entity = { id: string; name: string };
export type Page<T> = { items: T[]; hasNext: boolean };
export type Invite = { id: string; organizationId: string; organizationName: string; role: string };
export type Usage = { questions: number; estimatedCost: number; inputTokens: number; outputTokens: number };
export type Document = {
  id: string; filename: string; version: number; shared: boolean;
  status: "READY" | "PROCESSING" | "UPLOADED" | "FAILED"; sizeBytes: number;
};
export type Message = { id: string; role: string; content: string; helpful: boolean | null };
export type Citation = { chunkId: string; documentId: string; page: number; quote: string };
export type Reply = { messageId: string; result: { answer: string; model: string; citations: Citation[] } };
