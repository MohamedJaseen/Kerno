// Run after the API smoke test, with the frontend on loopback and Playwright installed.
import { createRequire } from "node:module";
import { readFileSync } from "node:fs";
import { randomUUID } from "node:crypto";
import assert from "node:assert/strict";

const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT_PATH || "playwright");
const browser = await chromium.launch({headless:true});
try {
  const page = await browser.newPage();
  const errors = [];
  page.on("pageerror", error => errors.push(error.message));
  page.setDefaultTimeout(55000);
  await page.goto("http://127.0.0.1:3000");
  await page.getByLabel("Access token").fill(readFileSync(new URL("../../.demo/admin.token", import.meta.url),"utf8"));
  await page.getByRole("button",{name:/Continue/}).click();
  await page.getByRole("heading",{name:"People handbook"}).waitFor();
  const search = page.getByRole("region", {name:"Semantic search"});
  const query = search.getByRole("searchbox");
  await query.fill("How much vacation time do staff get?");
  await search.getByRole("button", {name:"Search"}).click();
  const match = search.locator("article").first();
  await match.getByText("Guide.txt · Page 2").waitFor();
  assert.match(await match.innerText(), /27 days/);
  assert.match(await match.innerText(), /Cosine similarity: 0\.\d{3}/);
  await query.fill("How do I repair a motorcycle engine?");
  await query.press("Enter");
  await search.getByText(/No close matches/).waitFor();
  assert.equal(await search.locator("article").count(), 0);
  await page.getByLabel("Question").fill("How many days of paid annual leave do employees receive?");
  await page.getByRole("button",{name:/Ask a question/}).click();
  await page.getByText("Guide.txt · Page 2").waitFor();
  assert.match(await page.locator("mark").first().innerText(), /27 days/);
  await page.getByRole("button", {name:"Yes",exact:true}).click();
  await page.locator("button.selected", {hasText:"Yes"}).waitFor();
  const threads = page.getByRole("combobox",{name:"Conversation",exact:true});
  const original = await threads.inputValue();
  assert.ok(original);
  await page.getByRole("button", {name:/New chat/}).click();
  await page.getByText("Guide.txt · Page 2").waitFor({state:"detached"});
  const second = await threads.inputValue();
  assert.ok(second && second !== original);
  await threads.selectOption(original);
  await page.getByText("Guide.txt · Page 2").waitFor();
  assert.match(await page.locator("mark").first().innerText(), /27 days/);
  await page.getByLabel("Question").fill("When does unused leave expire?");
  await page.getByRole("button",{name:/Ask a question/}).click();
  await page.locator(".answer").nth(1).filter({hasText:/December/}).waitFor();
  assert.equal(await page.locator(".answer").count(),2);
  for (const id of [original, second]) {
    await threads.selectOption(id);
    page.once("dialog", dialog => dialog.accept());
    await page.getByRole("button",{name:"Delete chat"}).click();
    await threads.locator(`option[value="${id}"]`).waitFor({state:"detached"});
  }
  const draft = "Keep this draft while the readable document set changes.";
  await page.getByLabel("Question").fill(draft);
  const name = `UI-${randomUUID()}.txt`;
  await page.locator('input[type="file"]').setInputFiles({
    name, mimeType:"text/plain", buffer:Buffer.from("Document upload from a browser."),
  });
  const row = page.locator("article").filter({hasText:name});
  await row.getByText("completed",{exact:true}).waitFor();
  await row.getByText("Document details").click();
  await row.getByText("text/plain").waitFor();
  assert.match(await row.locator("code").innerText(), /^[0-9a-f]{64}$/);
  const download = page.waitForEvent("download");
  await row.getByRole("button",{name:"Download"}).click();
  const file = await download;
  assert.equal(file.suggestedFilename(), name);
  assert.equal(readFileSync(await file.path(), "utf8"), "Document upload from a browser.");
  assert.equal(await page.getByLabel("Question").inputValue(), draft);
  assert.equal(await page.locator("mark").count(), 0);
  page.once("dialog", dialog => dialog.accept());
  await row.getByRole("button",{name:"Delete"}).click();
  await row.waitFor({state:"detached"});
  assert.equal(await page.getByLabel("Question").inputValue(), draft);
  assert.equal(await page.locator("mark").count(), 0);
  await page.setViewportSize({width:390,height:844});
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),true);
  await page.getByRole("button",{name:"Sign out"}).click();
  await page.getByLabel("Access token").waitFor();
  assert.deepEqual(errors,[]);
  console.log("Browser: search, new chat, resume, citations, follow-up, feedback, chat deletion, files, mobile width and sign-out passed.");
} finally {
  await browser.close();
}
