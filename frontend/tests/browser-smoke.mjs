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
  page.setDefaultTimeout(35000);
  await page.goto("http://127.0.0.1:3000");
  await page.getByLabel("Access token").fill(readFileSync(new URL("../../.demo/admin.token", import.meta.url),"utf8"));
  await page.getByRole("button",{name:/Continue/}).click();
  await page.getByRole("heading",{name:"People handbook"}).waitFor();
  await page.getByLabel("Question").fill("How many days of paid annual leave do employees receive?");
  await page.getByRole("button",{name:/Ask a question/}).click();
  await page.getByText("Guide.txt · Page 2").waitFor();
  assert.match(await page.locator("mark").first().innerText(), /27 days/);
  await page.getByRole("button", {name:"Yes",exact:true}).click();
  await page.locator("button.selected", {hasText:"Yes"}).waitFor();
  const draft = "Keep this draft while the readable document set changes.";
  await page.getByLabel("Question").fill(draft);
  const name = `UI-${randomUUID()}.txt`;
  await page.locator('input[type="file"]').setInputFiles({
    name, mimeType:"text/plain", buffer:Buffer.from("Document upload from a browser."),
  });
  const row = page.locator("article").filter({hasText:name});
  await row.getByText("ready",{exact:true}).waitFor();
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
  console.log("Browser: sign-in, question, evidence, feedback, upload, deletion, mobile width and sign-out passed.");
} finally {
  await browser.close();
}
