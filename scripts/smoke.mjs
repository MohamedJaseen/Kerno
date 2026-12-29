import {readFileSync} from "node:fs";
import {randomUUID} from "node:crypto";
import {spawn} from "node:child_process";
import {once} from "node:events";
import assert from "node:assert/strict";
import {setTimeout as delay} from "node:timers/promises";

const origin = process.env.API_ORIGIN || "http://127.0.0.1:8080";
if (!["localhost", "127.0.0.1"].includes(new URL(origin).hostname)) throw Error("Local demo only");
const token = name => readFileSync(new URL(`../.demo/${name}.token`, import.meta.url), "utf8").trim();
async function request(actor, route, method = "GET", data, expected = 200, org) {
  const headers = {Authorization:`Bearer ${token(actor)}`};
  if (org) headers["X-Organization-Id"] = org;
  let body = data;
  if (data && !(data instanceof FormData)) {
    headers["Content-Type"] = "application/json";
    body = JSON.stringify(data);
  }
  const res = await fetch(`${origin}/api/v1${route}`, {method,headers,body,signal:AbortSignal.timeout(60000)});
  const content = await res.text();
  assert.equal(res.status, expected, `${method} ${route} → ${res.status} ${content.slice(0,350)}`);
  if (route.endsWith("/download")) return content;
  return content ? JSON.parse(content) : undefined;
}
const runId = randomUUID();
const org = (await request("admin", "/organizations", "POST",
    {name:`Northstar Labs · ${runId.slice(0,6)}`,slug:`northstar-${runId}`},201)).id;
const admin = (path,method,data,status) => request("admin",path,method,data,status,org);
const reader = (path,method,data,status) => request("reader",path,method,data,status,org);
const invite = await admin(`/organizations/${org}/members`,"POST",{email:"reader@example.org",role:"MEMBER"},201);
await reader(`/invitations/${invite.id}/accept`,"POST",undefined,201);
const kb = (await admin("/knowledge-bases","POST",{name:"People handbook"},201)).id;
const base = `/knowledge-bases/${kb}`;
const upload = (content, filename) => {
  const form = new FormData();
  form.append("file",new Blob([content]),filename);
  return form;
};
const text = "Northstar Labs • Employee handbook\fEmployees receive 27 days of paid annual leave per year. Unused leave expires in December.";
await admin(`${base}/documents`, "POST",upload("not a PDF","forged.pdf"),400);
const doc = await admin(`${base}/documents`,"POST",upload(text,"Guide.txt"),202);
assert.equal(doc.version,1);
assert.equal(doc.shared,false);
assert.ok(!("objectKey" in doc));
const path = `/documents/${doc.id}`;
assert.equal(await admin(path+"/download"),text);
await reader(path+"/download","GET",undefined,404);
await reader(`${base}/documents`,"POST",upload(text,"Other.txt"),403);
await request("outsider",path,"GET",undefined,404,org);
assert.equal((await reader(`${base}/documents`)).items.length,0);
console.log("Private upload, integrity, input validation and tenant isolation passed.");
for (let i=0; i<60; i++) {
  const state = await admin(path);
  assert.notEqual(state.status,"FAILED","worker rejected the sample");
  if (state.status==="READY") break;
  await delay(1000);
}
assert.equal((await admin(path)).status,"READY");
const question = {question:"How many days of paid annual leave do employees receive?"};
await reader(`${base}/questions`,"POST",question,409);
await admin(path+"/permissions","PATCH",{shared:true});
const reply = await reader(`${base}/questions`,"POST",question);
const citation = reply.result.citations[0];
assert.equal(citation.page,2);
assert.equal(citation.documentId,doc.id);
assert.match(citation.quote,/27 days/);
assert.match(reply.result.answer,/27/);
console.log("Asynchronous indexing and retrieval passed:",reply.result.model,citation.quote);
if (process.argv.includes("--search-contract")) {
  // The demo reader has an active grant for this fixture at this point.
  // Let fetch process keep-alive timeouts while the model loads in Docker.
  const check = spawn("docker", ["exec", "-i", "nexamind-demo-rag-1", "python", "-", org, doc.id], {
    stdio: ["pipe", "inherit", "inherit"], timeout: 120000,
  });
  check.stdin.end(readFileSync(new URL("./search_contract.py", import.meta.url)));
  const [code] = await once(check, "close");
  assert.equal(code, 0, "Live search checks failed");
}
await reader(`${base}/messages/${reply.messageId}/feedback`,"POST",{helpful:true},204);
assert.equal((await reader(`${base}/messages`))[0].helpful,true);
assert.equal((await reader(`${base}/usage`)).questions,1);
assert.equal((await admin(`${base}/messages`)).length,0);
await admin(path+"/permissions","PATCH",{shared:false});
await reader(`${base}/questions`,"POST",question,409);
assert.ok(!(await reader(`${base}/messages`)).some(m=>m.role==="ASSISTANT"));
const v2 = await admin(`${base}/documents`,"POST",upload("Revised "+text,"Guide.txt"),202);
assert.equal(v2.version,2);
await admin(`/documents/${v2.id}`,"DELETE",undefined,204);
await admin(`/documents/${v2.id}`,"GET",undefined,404);
console.log("Feedback, usage, private history, revocation, versioning and deletion passed.");
