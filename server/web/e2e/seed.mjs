// Seeds the server at BASE_URL with one child and a realistic day, as a
// phone would, and writes seed.json (token, the "now" used) for the tests.
import { createHash } from "node:crypto";
import { writeFileSync } from "node:fs";

const base = process.env.BASE_URL ?? "http://127.0.0.1:8080";
const MIN = 60_000;
const DAYMS = 24 * 60 * MIN;
const now = Date.now();

async function post(path, body, token) {
  const r = await fetch(base + path, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: JSON.stringify(body),
  });
  const data = await r.json();
  if (!r.ok) throw new Error(`${path}: ${r.status} ${JSON.stringify(data)}`);
  return data;
}

const { token, user } = await post("/api/v1/auth/login", { login: "web", password: "web-pass-1", device_name: "seed" });
const device = "seed-phone";
const child = {
  id: "11111111-1111-4111-8111-111111111111", name: "Sofiia", birth_date: "2026-10-01",
  device_id: device, updated_at: now, deleted: false,
};
let n = 0;
const ev = (type, start, end = null, payload = {}) => ({
  id: `00000000-0000-4000-8000-${String(++n).padStart(12, "0")}`,
  child_id: child.id, type, started_at: start, ended_at: end, payload,
  device_id: device, updated_at: now, deleted: false,
});
const events = [
  ev("growth", now - 14 * DAYMS, now - 14 * DAYMS, { weight_g: 3300, length_mm: 510, head_mm: 345 }),
  ev("growth", now - 7 * 60 * MIN, now - 7 * 60 * MIN, { weight_g: 3450, length_mm: 525, head_mm: 350 }),
  ev("vaccine", now - 6.5 * 60 * MIN, now - 6.5 * 60 * MIN, { name: "Hexaxim", dose: 1 }),
  ev("health", now - 6 * 60 * MIN, now - 6 * 60 * MIN, { kind: "rash", temperature_c: 37.6, note: "Small rash on the cheeks" }),
  ev("feeding", now - 5 * 60 * MIN, now - 5 * 60 * MIN, { kind: "formula", amount_ml: 120 }),
  ev("diaper", now - 4 * 60 * MIN, now - 4 * 60 * MIN, { wet: true, dirty: false }),
  ev("feeding", now - 190 * MIN, now - 170 * MIN, { kind: "breast", side: "left" }),
  ev("sleep", now - 150 * MIN, now - 60 * MIN, {}),
  ev("diaper", now - 40 * MIN, now - 40 * MIN, { wet: true, dirty: true, color: "green" }),
  ev("walk", now - 25 * MIN),
];
// An 8x8 JPEG, marked as a problem, on the running walk: a running record
// is always in today's list, whatever time CI runs.
const jpeg = Buffer.from(
  "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDABALDA4MChAODQ4SERATGCgaGBYWGDEjJR0oOjM9PDkzODdASFxOQERXRTc4UG1RV19iZ2hnPk1xeXBkeFxlZ2P/2wBDARESEhgVGC8aGi9jQjhCY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2NjY2P/wAARCAAIAAgDASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwCGiiiuY9w//9k=",
  "base64");
const walk = events.find((e) => e.type === "walk");
const photo = {
  id: "99999999-9999-4999-8999-999999999999", event_id: walk.id, taken_at: walk.started_at,
  problem: true, note: "Red cheeks", sha256: createHash("sha256").update(jpeg).digest("hex"), size: jpeg.length,
  device_id: device, updated_at: now, deleted: false,
};
const r = await post("/api/v1/sync", { since: 0, children: [child], events, photos: [photo] }, token);
if (r.children.length !== 1 || r.events.length !== events.length || r.photos.length !== 1) {
  throw new Error(`sync returned ${JSON.stringify(r)}`);
}
const up = await fetch(`${base}/api/v1/photos/${photo.id}/file`, {
  method: "PUT", headers: { "Content-Type": "image/jpeg", Authorization: `Bearer ${token}` }, body: jpeg,
});
if (!up.ok) throw new Error(`photo upload: ${up.status} ${await up.text()}`);
writeFileSync(new URL("./seed.json", import.meta.url), JSON.stringify({ token, user, now, events }));
console.log(`seeded 1 child, ${events.length} events and 1 photo at ${new Date(now).toISOString()}`);
