// Seeds the server at BASE_URL with one child and a realistic day, as a
// phone would, and writes seed.json (token, the "now" used) for the tests.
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
  ev("diaper", now - 40 * MIN, now - 40 * MIN, { wet: true, dirty: true }),
  ev("walk", now - 25 * MIN),
];
const r = await post("/api/v1/sync", { since: 0, children: [child], events }, token);
if (r.children.length !== 1 || r.events.length !== events.length) throw new Error(`sync returned ${JSON.stringify(r)}`);
writeFileSync(new URL("./seed.json", import.meta.url), JSON.stringify({ token, user, now, events }));
console.log(`seeded 1 child and ${events.length} events at ${new Date(now).toISOString()}`);
