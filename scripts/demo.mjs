// Local-only fixture: no identity endpoints, no committed credentials.
import { generateKeyPairSync, randomBytes, sign } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { execFileSync } from "node:child_process";

const root = fileURLToPath(new URL("../.demo/", import.meta.url));
mkdirSync(root, { recursive: true, mode: 0o700 });
const write = (name, data) => writeFileSync(root + name, data, {mode: 0o600});
const issuer = "http://localhost/nexamind-demo";
if (!existsSync(root + "stack.env")) {
  const {privateKey, publicKey} = generateKeyPairSync("rsa", {modulusLength: 2048});
  write("private.pem", privateKey.export({type:"pkcs8",format:"pem"}));
  const settings = {
    POSTGRES_USER: "nexamind_owner", POSTGRES_DB: "nexamind", RABBITMQ_USER: "nexamind",
    S3_ACCESS_KEY: "nexamind", OIDC_ISSUER: issuer, OIDC_JWKS_URI: issuer + "/keys",
    DEMO_PUBLIC_KEY: publicKey.export({type:"spki",format:"der"}).toString("base64"),
    SERVER_PORT: process.env.SERVER_PORT || "8080",
  };
  if (process.env.MINIO_IMAGE) settings.MINIO_IMAGE = process.env.MINIO_IMAGE;
  for (const key of ["POSTGRES_PASSWORD","API_DB_PASSWORD","WORKER_DB_PASSWORD","RAG_DB_PASSWORD",
    "REDIS_PASSWORD","RABBITMQ_PASSWORD","S3_SECRET_KEY","RAG_TOKEN"]) {
    settings[key] = randomBytes(32).toString("hex");
  }
  write("stack.env", Object.entries(settings).map(([k,v]) => `${k}=${v}`).join("\n") + "\n");
}
const encode = obj => Buffer.from(JSON.stringify(obj)).toString("base64url");
const key = readFileSync(root + "private.pem");
for (const subject of ["admin", "reader", "outsider"]) {
  const header = encode({alg:"RS256",typ:"JWT"});
  const payload = encode({
    iss:issuer, sub:subject, aud:"nexamind-api", exp:Math.floor(Date.now()/1000)+7200,
    email:`${subject}@example.org`, name:subject, email_verified:true,
  });
  const data = `${header}.${payload}`;
  write(`${subject}.token`, data + "." + sign("RSA-SHA256", Buffer.from(data), key).toString("base64url"));
}
console.log("Refreshed two-hour local tokens in .demo/. Keep that directory private.");
if (process.argv.includes("--up")) {
  const local = process.argv.includes("--local-llm");
  const env = {...process.env};
  if (local) env.LOCAL_LLM_KEY = randomBytes(32).toString("hex");
  execFileSync("docker", ["compose","-p","nexamind-demo","--env-file",".demo/stack.env",
    "-f","docker-compose.yml","-f","infrastructure/docker/compose.pipeline.yml",
    ...(local ? ["-f","infrastructure/docker/compose.local-llm.yml"] : []),
    "up","-d","--build","--wait","--wait-timeout","480"],
    {cwd: fileURLToPath(new URL("../", import.meta.url)), env, stdio:"inherit"});
}
