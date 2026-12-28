// Run with TZ=Europe/Kyiv: node --test server/web/test/
import { test } from "node:test";
import assert from "node:assert/strict";
import {
  timeAgo, latestOf, runningOf, sinceOf, localDay, summary, timeline, segments, liveChildren, mergeRecords, ageOf, cm, growthSeries, latestGrowth, sparkline, photosOf, vaccinesOf, nextBreast, week, chartBlocks, firstDay, PERIODS, addSummaries, toCSV, csvCell, localStamp, showDoctor, tempLevel, temperatures,
} from "../static/js/model.js";

const MIN = 60_000;
const H = 60 * MIN;
// 2026-12-23 00:00 in Kyiv (EET, UTC+2) = 2026-12-22T22:00:00Z
const DAY = Date.UTC(2026, 11, 22, 22, 0, 0);
const C = "11111111-1111-4111-8111-111111111111";
const C2 = "22222222-2222-4222-8222-222222222222";

let n = 0;
function ev(type, start, end, payload = null, extra = {}) {
  n++;
  return {
    id: `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`,
    child_id: C, type, started_at: start, ended_at: end, payload,
    device_id: "d", updated_at: start, deleted: false, ...extra,
  };
}

test("process runs in Kyiv time", () => {
  assert.equal(process.env.TZ, "Europe/Kyiv");
  assert.equal(new Date(DAY).getHours(), 0);
});

test("timeAgo matches the app: minutes, then hours and minutes", () => {
  assert.deepEqual(timeAgo(-5 * MIN), { kind: "just_now" });
  assert.deepEqual(timeAgo(59_999), { kind: "just_now" });
  assert.deepEqual(timeAgo(60_000), { kind: "minutes", m: 1 });
  assert.deepEqual(timeAgo(59 * MIN + 59_999), { kind: "minutes", m: 59 });
  assert.deepEqual(timeAgo(60 * MIN), { kind: "hours", h: 1, m: 0 });
  assert.deepEqual(timeAgo(2 * H + 5 * MIN + 30_000), { kind: "hours", h: 2, m: 5 });
  assert.deepEqual(timeAgo(27 * H), { kind: "hours", h: 27, m: 0 });
});

test("latestOf picks the newest start, skips deleted and other children", () => {
  const a = ev("feeding", DAY + 1 * H, DAY + 1 * H + 15 * MIN, { kind: "breast", side: "left" });
  const b = ev("feeding", DAY + 3 * H, DAY + 3 * H + 10 * MIN, { kind: "breast", side: "right" });
  const del = ev("feeding", DAY + 4 * H, DAY + 4 * H + 5 * MIN, { kind: "formula", amount_ml: 90 }, { deleted: true });
  const other = ev("feeding", DAY + 5 * H, null, { kind: "breast", side: "left" }, { child_id: C2 });
  const sleep = ev("sleep", DAY + 6 * H, null);
  assert.equal(latestOf([a, b, del, other, sleep], C, "feeding"), b);
  assert.equal(latestOf([a, b], C, "diaper"), null);
  // Same start: the larger id wins, like the app.
  const t1 = ev("diaper", DAY + H, DAY + H, { wet: true, dirty: false });
  const t2 = ev("diaper", DAY + H, DAY + H, { wet: false, dirty: true });
  assert.equal(latestOf([t2, t1], C, "diaper"), t2);
});

test("runningOf lists open timers, newest first", () => {
  const s = ev("sleep", DAY + 1 * H, null);
  const f = ev("feeding", DAY + 2 * H, null, { kind: "breast", side: "left" });
  const done = ev("walk", DAY + 3 * H, DAY + 4 * H);
  const diaper = ev("diaper", DAY + 5 * H, DAY + 5 * H, { wet: true, dirty: false });
  const gone = ev("walk", DAY + 6 * H, null, null, { deleted: true });
  assert.deepEqual(runningOf([s, f, done, diaper, gone], C), [f, s]);
});

test("sinceOf: running counts from the start, finished from the end", () => {
  const now = DAY + 10 * H;
  const run = ev("sleep", DAY + 8 * H, null);
  assert.deepEqual(sinceOf([run], C, "sleep", now), { running: true, event: run, ago: { kind: "hours", h: 2, m: 0 } });
  const fin = ev("feeding", DAY + 7 * H, DAY + 7 * H + 20 * MIN, { kind: "breast", side: "both" });
  assert.deepEqual(sinceOf([fin], C, "feeding", now), { running: false, event: fin, ago: { kind: "hours", h: 2, m: 40 } });
  assert.deepEqual(sinceOf([], C, "walk", now), { running: false, event: null, ago: null });
});

test("localDay follows the wall clock, also across summer time", () => {
  assert.deepEqual(localDay(DAY + 23 * H + 59 * MIN), { start: DAY, end: DAY + 24 * H });
  assert.deepEqual(localDay(DAY), { start: DAY, end: DAY + 24 * H });
  // 2027-03-28 is 23 hours long in Kyiv: 00:00 EET (22:00Z the day before) to 00:00 EEST (21:00Z).
  const d = localDay(Date.UTC(2027, 2, 28, 12, 0, 0));
  assert.deepEqual(d, { start: Date.UTC(2027, 2, 27, 22, 0, 0), end: Date.UTC(2027, 2, 28, 21, 0, 0) });
});

test("summary of a day: counts, clipped durations, ml and diapers", () => {
  const from = DAY, to = DAY + 24 * H, now = DAY + 20 * H;
  const evs = [
    // Sleep from 22:00 yesterday to 02:30: only 2h30 count today.
    ev("sleep", DAY - 2 * H, DAY + 2 * H + 30 * MIN),
    ev("feeding", DAY + 3 * H, DAY + 3 * H + 12 * MIN, { kind: "breast", side: "left" }),
    ev("feeding", DAY + 6 * H, DAY + 6 * H + 5 * MIN, { kind: "formula", amount_ml: 120 }),
    ev("feeding", DAY + 9 * H, DAY + 9 * H, { kind: "bottle_breastmilk", amount_ml: 90 }),
    ev("feeding", DAY + 12 * H, DAY + 12 * H + 15 * MIN, { kind: "solid" }),
    // Running breastfeeding: counts up to now (20:00).
    ev("feeding", DAY + 19 * H + 40 * MIN, null, { kind: "breast", side: "right" }),
    ev("sleep", DAY + 13 * H, DAY + 14 * H + 45 * MIN),
    ev("walk", DAY + 15 * H, DAY + 16 * H + 10 * MIN),
    ev("diaper", DAY + 4 * H, DAY + 4 * H, { wet: true, dirty: false }),
    ev("diaper", DAY + 8 * H, DAY + 8 * H, { wet: true, dirty: true }),
    ev("diaper", DAY + 11 * H, DAY + 11 * H, { wet: false, dirty: true, color: "yellow" }),
    ev("health", DAY + 10 * H, DAY + 10 * H, { kind: "rash", note: "cheeks" }),
    // Not counted: deleted, other child, yesterday, tomorrow.
    ev("feeding", DAY + 5 * H, DAY + 5 * H, { kind: "formula", amount_ml: 60 }, { deleted: true }),
    ev("diaper", DAY + 5 * H, DAY + 5 * H, { wet: true, dirty: false }, { child_id: C2 }),
    ev("diaper", DAY - 1 * H, DAY - 1 * H, { wet: true, dirty: false }),
    ev("diaper", to, to, { wet: true, dirty: false }),
  ];
  assert.deepEqual(summary(evs, C, from, to, now), {
    feedings: 5,
    breastMs: 12 * MIN + 20 * MIN,
    breastMilkMl: 90,
    formulaMl: 120,
    sleepMs: 2 * H + 30 * MIN + 1 * H + 45 * MIN,
    walkMs: 1 * H + 10 * MIN,
    diapers: 3,
    wet: 2,
    dirty: 2,
    health: 1,
    pumpedMl: 0,
    tempMax: null,
    temps: 0,
  });
});

test("pumped milk adds up within the day and is not a feeding", () => {
  const from = DAY;
  const to = DAY + 24 * H;
  const evs = [
    ev("pumping", DAY + 1 * H, DAY + 1 * H, { amount_ml: 90 }),
    ev("pumping", DAY + 2 * H, DAY + 2 * H, { amount_ml: 60, side: "left" }),
    ev("pumping", DAY - 1 * H, DAY - 1 * H, { amount_ml: 500 }),
  ];
  const s = summary(evs, C, from, to, DAY + 3 * H);
  assert.equal(s.pumpedMl, 150);
  assert.equal(s.feedings, 0);
});

test("timeline: the day's events, newest first, with yesterday's overlap", () => {
  const from = DAY, to = DAY + 24 * H;
  const a = ev("sleep", DAY - 2 * H, DAY + 1 * H);
  const b = ev("diaper", DAY + 2 * H, DAY + 2 * H, { wet: true, dirty: false });
  const c = ev("feeding", DAY + 5 * H, null, { kind: "breast", side: "left" });
  const old = ev("walk", DAY - 5 * H, DAY - 4 * H);
  const del = ev("walk", DAY + 6 * H, DAY + 7 * H, null, { deleted: true });
  assert.deepEqual(timeline([old, a, c, del, b], C, from, to).map((e) => e.id), [c.id, b.id, a.id]);
});

test("segments place intervals on a 0..1 day bar, clipped", () => {
  const from = DAY, to = DAY + 24 * H, now = DAY + 18 * H;
  const evs = [
    ev("sleep", DAY - 2 * H, DAY + 6 * H),
    ev("feeding", DAY + 12 * H, DAY + 12 * H + 36 * MIN, { kind: "breast", side: "left" }),
    ev("walk", DAY + 15 * H, null),
    ev("diaper", DAY + 9 * H, DAY + 9 * H, { wet: true, dirty: false }),
  ];
  assert.deepEqual(segments(evs, C, from, to, now), [
    { type: "sleep", left: 0, width: 0.25, running: false, point: false },
    { type: "diaper", left: 0.375, width: 0, running: false, point: true },
    { type: "feeding", left: 0.5, width: 0.025, running: false, point: false },
    { type: "walk", left: 0.625, width: 0.125, running: true, point: false },
  ]);
});

test("liveChildren keeps order by name and drops deleted", () => {
  const kids = [
    { id: C2, name: "Zoe", deleted: false },
    { id: C, name: "Anna", deleted: false },
    { id: "x", name: "Gone", deleted: true },
  ];
  assert.deepEqual(liveChildren(kids).map((c) => c.name), ["Anna", "Zoe"]);
});

test("mergeRecords keeps the newer version by updated_at, then device", () => {
  const m = new Map();
  const v1 = { id: "a", updated_at: 10, device_id: "b", deleted: false };
  const v2 = { id: "a", updated_at: 11, device_id: "a", deleted: false };
  const v3 = { id: "a", updated_at: 11, device_id: "c", deleted: true };
  const old = { id: "a", updated_at: 9, device_id: "z", deleted: false };
  mergeRecords(m, [v1, v2]);
  assert.equal(m.get("a"), v2);
  mergeRecords(m, [v3, old]);
  assert.equal(m.get("a"), v3);
});

test("ageOf: years, months, weeks and days from the birth date, in local days", () => {
  const at = (y, mo, d, h = 10) => new Date(y, mo - 1, d, h).getTime();
  assert.deepEqual(ageOf("2026-12-01", DAY + 10 * H), { years: 0, months: 0, weeks: 3, days: 1 });
  assert.deepEqual(ageOf("2026-10-23", DAY + 10 * H), { years: 0, months: 2, weeks: 0, days: 0 });
  assert.deepEqual(ageOf("2026-01-31", DAY + 10 * H), { years: 0, months: 10, weeks: 3, days: 2 });
  // Born today; a birth date still to come; none.
  assert.deepEqual(ageOf("2026-12-28", at(2026, 12, 28, 0)), { years: 0, months: 0, weeks: 0, days: 0 });
  assert.equal(ageOf("2027-01-01", DAY), null);
  assert.equal(ageOf(undefined, DAY), null);
  assert.equal(ageOf("not a date", DAY), null);
  // The end of a month: born on January 31, a month on the last day of February.
  assert.deepEqual(ageOf("2025-01-31", at(2025, 2, 27)), { years: 0, months: 0, weeks: 3, days: 6 });
  assert.deepEqual(ageOf("2025-01-31", at(2025, 2, 28)), { years: 0, months: 1, weeks: 0, days: 0 });
  assert.deepEqual(ageOf("2024-01-31", at(2024, 2, 29)), { years: 0, months: 1, weeks: 0, days: 0 });
  assert.deepEqual(ageOf("2025-01-31", at(2025, 3, 31)), { years: 0, months: 2, weeks: 0, days: 0 });
  assert.deepEqual(ageOf("2025-01-31", at(2025, 4, 30)), { years: 0, months: 3, weeks: 0, days: 0 });
  assert.deepEqual(ageOf("2024-02-29", at(2025, 2, 27)), { years: 0, months: 11, weeks: 4, days: 1 });
  // A leap day: a year on February 28 of a common year, the day after on March 1.
  assert.deepEqual(ageOf("2024-02-29", at(2025, 2, 28)), { years: 1, months: 0, weeks: 0, days: 0 });
  assert.deepEqual(ageOf("2024-02-29", at(2025, 3, 1)), { years: 1, months: 0, weeks: 0, days: 1 });
  assert.deepEqual(ageOf("2024-02-29", at(2028, 2, 29)), { years: 4, months: 0, weeks: 0, days: 0 });
  // The day turns at local midnight.
  assert.deepEqual(ageOf("2026-12-25", at(2026, 12, 27, 23) + 59 * 60_000), { years: 0, months: 0, weeks: 0, days: 2 });
  assert.deepEqual(ageOf("2026-12-25", at(2026, 12, 28, 0) + 60_000), { years: 0, months: 0, weeks: 0, days: 3 });
});

test("resolveLook: twelve combinations, as the app", async () => {
  const { resolveLook } = await import("../static/js/model.js");
  const want = {
    "system,false,false": "light", "system,false,true": "dark", "system,true,false": "light", "system,true,true": "red",
    "light,false,false": "light", "light,false,true": "light", "light,true,false": "light", "light,true,true": "light",
    "dark,false,false": "dark", "dark,false,true": "dark", "dark,true,false": "red", "dark,true,true": "red",
  };
  for (const [k, v] of Object.entries(want)) {
    const [theme, red, sys] = k.split(",");
    assert.equal(resolveLook(theme, red === "true", sys === "true"), v, k);
  }
});

test("cm shows millimetres as centimetres with one decimal", () => {
  assert.equal(cm(525), "52.5");
  assert.equal(cm(350), "35.0");
  assert.equal(cm(1300), "130.0");
  assert.equal(cm(301), "30.1");
});

test("growthSeries: one key over time, oldest first, skips deleted and other children", () => {
  const events = [
    ev("growth", DAY + 3 * H, DAY + 3 * H, { weight_g: 3600 }),
    ev("growth", DAY + H, DAY + H, { weight_g: 3450, length_mm: 525 }),
    ev("growth", DAY + 2 * H, DAY + 2 * H, { head_mm: 350 }),
    ev("growth", DAY + 4 * H, DAY + 4 * H, { weight_g: 9999 }, { deleted: true }),
    ev("growth", DAY + 5 * H, DAY + 5 * H, { weight_g: 4000 }, { child_id: C2 }),
    ev("health", DAY + 6 * H, DAY + 6 * H, { kind: "rash" }),
  ];
  assert.deepEqual(growthSeries(events, C, "weight_g"), [{ t: DAY + H, v: 3450 }, { t: DAY + 3 * H, v: 3600 }]);
  assert.deepEqual(growthSeries(events, C, "length_mm"), [{ t: DAY + H, v: 525 }]);
  assert.deepEqual(latestGrowth(events, C), {
    weight_g: { t: DAY + 3 * H, v: 3600 },
    length_mm: { t: DAY + H, v: 525 },
    head_mm: { t: DAY + 2 * H, v: 350 },
  });
  assert.deepEqual(latestGrowth([], C), {});
});

test("sparkline spans the box: first point left, last right, highest at the top", () => {
  assert.equal(sparkline([{ t: 0, v: 1 }], 100, 30), "");
  assert.equal(sparkline([{ t: 0, v: 3000 }, { t: 5, v: 3500 }, { t: 10, v: 4000 }], 100, 30), "0.0,30.0 50.0,15.0 100.0,0.0");
  assert.equal(sparkline([{ t: 0, v: 5 }, { t: 10, v: 5 }], 100, 30), "0.0,15.0 100.0,15.0");
});

test("photosOf: the event's uploaded photos, oldest first", () => {
  const p = (id, event, taken, extra = {}) => [id, { id, event_id: event, taken_at: taken, uploaded: true, deleted: false, ...extra }];
  const photos = new Map([
    p("b", "e1", 20),
    p("a", "e1", 10),
    p("c", "e1", 5, { uploaded: false }),
    p("d", "e1", 1, { deleted: true }),
    p("e", "e2", 1),
    p("f", "e1", 20),
  ]);
  assert.deepEqual(photosOf(photos, "e1").map((x) => x.id), ["a", "b", "f"]);
  assert.deepEqual(photosOf(photos, "nope"), []);
});

test("vaccinesOf: the child's vaccinations, newest first, without deleted ones", () => {
  const a = ev("vaccine", DAY - 50 * 24 * H, DAY - 50 * 24 * H, { name: "BCG" });
  const b = ev("vaccine", DAY + H, DAY + H, { name: "Hexaxim", dose: 1 });
  const gone = ev("vaccine", DAY + 2 * H, DAY + 2 * H, { name: "X" }, { deleted: true });
  const other = ev("vaccine", DAY, DAY, { name: "Y" }, { child_id: C2 });
  const health = ev("health", DAY, DAY, { kind: "rash" });
  assert.deepEqual(vaccinesOf([a, b, gone, other, health], C).map((e) => e.payload.name), ["Hexaxim", "BCG"]);
});

test("nextBreast: the other side than at the last breast feeding", () => {
  const left = ev("feeding", DAY + H, DAY + H + 10 * MIN, { kind: "breast", side: "left" });
  const right = ev("feeding", DAY + 2 * H, DAY + 2 * H + 10 * MIN, { kind: "breast", side: "right" });
  const bottle = ev("feeding", DAY + 3 * H, DAY + 3 * H, { kind: "formula", amount_ml: 90 });
  const both = ev("feeding", DAY + 4 * H, DAY + 4 * H + 10 * MIN, { kind: "breast", side: "both" });
  const gone = ev("feeding", DAY + 5 * H, DAY + 5 * H, { kind: "breast", side: "left" }, { deleted: true });
  assert.equal(nextBreast([left], C), "right");
  assert.equal(nextBreast([left, right, bottle, gone], C), "left");
  assert.equal(nextBreast([left, both], C), null);
  assert.equal(nextBreast([bottle], C), null);
  assert.equal(nextBreast([left], C2), null);
});

test("week: seven local days, oldest first, each summed on its own", () => {
  const now = DAY + 12 * H; // 2026-12-23 12:00 Kyiv
  const events = [
    // A night's sleep across midnight counts on both days.
    ev("sleep", DAY - 2 * H, DAY + 6 * H),
    ev("feeding", DAY + H, DAY + H, { kind: "formula", amount_ml: 120 }),
    ev("diaper", DAY - 3 * 24 * H, DAY - 3 * 24 * H, { wet: true, dirty: false }),
    // Eight days ago: outside the week.
    ev("diaper", DAY - 7 * 24 * H, DAY - 7 * 24 * H, { wet: true, dirty: false }),
  ];
  const w = week(events, C, now);
  assert.equal(w.length, 7);
  assert.deepEqual(w.map((d) => d.start), [6, 5, 4, 3, 2, 1, 0].map((k) => DAY - k * 24 * H));
  assert.equal(w[6].summary.sleepMs, 6 * H);
  assert.equal(w[5].summary.sleepMs, 2 * H);
  assert.equal(w[6].summary.feedings, 1);
  assert.equal(w[3].summary.diapers, 1);
  assert.equal(w.reduce((n, d) => n + d.summary.diapers, 0), 1);
});

test("week: a day with the clock change is 25 hours, and still one day", () => {
  // 2026-10-25 is the end of summer time in Kyiv; 2026-10-27 12:00 is "now".
  const now = Date.UTC(2026, 9, 27, 10, 0, 0);
  const w = week([], C, now);
  const lengths = w.slice(1).map((d, i) => d.start - w[i].start);
  assert.equal(lengths.filter((l) => l === 25 * H).length, 1);
  assert.equal(lengths.filter((l) => l === 24 * H).length, 5);
});

test("showDoctor: white, gray, red and black, and nothing else", () => {
  for (const c of ["black", "red", "white", "gray"]) assert.equal(showDoctor(c), true, c);
  for (const c of ["yellow", "green", "brown", "orange", undefined, null]) assert.equal(showDoctor(c), false, String(c));
});

test("csvCell quotes commas, quotes and new lines, and defuses formulas", () => {
  assert.equal(csvCell(null), "");
  assert.equal(csvCell(120), "120");
  assert.equal(csvCell(true), "true");
  assert.equal(csvCell("rash, cheeks"), '"rash, cheeks"');
  assert.equal(csvCell('a "b"'), '"a ""b"""');
  assert.equal(csvCell("line\nnext"), '"line\nnext"');
  assert.equal(csvCell("=HYPERLINK(1)"), "'=HYPERLINK(1)");
  assert.equal(csvCell("-5"), "'-5");
  assert.equal(csvCell(-5), "-5");
});

test("toCSV: one row a record, oldest first, local times, payload in its columns", () => {
  const sleep = ev("sleep", DAY - 2 * H, DAY + 6 * H + 30_000);
  const bottle = ev("feeding", DAY + H, DAY + H, { kind: "formula", amount_ml: 120 });
  const rash = ev("health", DAY + 2 * H, DAY + 2 * H, { kind: "rash", temperature_c: 37.6, note: "cheeks, chin" });
  const walk = ev("walk", DAY + 3 * H, null);
  const gone = ev("diaper", DAY + 4 * H, DAY + 4 * H, { wet: true, dirty: false }, { deleted: true });
  const other = ev("diaper", DAY + 4 * H, DAY + 4 * H, { wet: true, dirty: false }, { child_id: C2 });
  const drops = ev("medicine", DAY + 4 * H, DAY + 4 * H, { name: "Vitamin D", amount: "1 drop" });
  const lines = toCSV([walk, rash, bottle, sleep, gone, other, drops], C).split("\r\n");
  assert.deepEqual(lines, [
    "started,ended,minutes,type,kind,side,amount_ml,food,wet,dirty,color,temperature_c,weight_g,length_mm,head_mm,name,dose,amount,note",
    "2026-12-22 22:00,2026-12-23 06:00,481,sleep,,,,,,,,,,,,,,,",
    "2026-12-23 01:00,2026-12-23 01:00,,feeding,formula,,120,,,,,,,,,,,,",
    '2026-12-23 02:00,2026-12-23 02:00,,health,rash,,,,,,,37.6,,,,,,,"cheeks, chin"',
    "2026-12-23 03:00,,,walk,,,,,,,,,,,,,,,",
    "2026-12-23 04:00,2026-12-23 04:00,,medicine,,,,,,,,,,,,Vitamin D,,1 drop,",
    "",
  ]);
  assert.equal(localStamp(DAY), "2026-12-23 00:00");
});

test("chart, 8 weeks: blocks of seven local days, today in the last, each adding up its days", () => {
  const now = DAY + 12 * H;
  const evs = [
    // A sleep across the boundary of two blocks counts in both.
    ev("sleep", DAY - 6 * 24 * H - 2 * H, DAY - 6 * 24 * H + 6 * H),
    ev("feeding", DAY + H, DAY + H, { kind: "formula", amount_ml: 120 }),
    ev("feeding", DAY - 2 * 24 * H, DAY - 2 * 24 * H, { kind: "formula", amount_ml: 60 }),
    ev("diaper", DAY - 20 * 24 * H, DAY - 20 * 24 * H, { wet: true, dirty: false }),
    ev("diaper", DAY - 60 * 24 * H, DAY - 60 * 24 * H, { wet: true, dirty: false }),
  ];
  const w = chartBlocks(evs, C, now);
  assert.equal(w.length, 8);
  assert.ok(w.every((b) => b.days === 7));
  assert.equal(w[7].start, DAY - 6 * 24 * H);
  assert.equal(w[0].start, DAY - 55 * 24 * H);
  assert.equal(w[7].summary.sleepMs, 6 * H);
  assert.equal(w[6].summary.sleepMs, 2 * H);
  assert.equal(w[7].summary.feedings, 2);
  assert.equal(w[7].summary.formulaMl, 180);
  assert.equal(w[5].summary.diapers, 1);
  assert.equal(w.reduce((n, b) => n + b.summary.diapers, 0), 1);
});

test("chart: rows and their length for each period, as the app makes them", () => {
  const now = DAY + 12 * H;
  const expected = { WEEK: [7, 1], WEEKS_4: [4, 7], WEEKS_8: [8, 7], MONTHS_3: [13, 7], MONTHS_6: [13, 14], YEAR: [13, 28] };
  for (const [p, [rows, size]] of Object.entries(expected)) {
    const b = chartBlocks([], C, now, p);
    assert.equal(b.length, rows, p);
    assert.ok(b.every((x) => x.days === size), p);
    assert.equal(b.reduce((n, x) => n + x.days, 0), PERIODS[p], p);
    assert.equal(b.at(-1).start, DAY - (size - 1) * 24 * H, p);
  }
  // A week is a row a day, today last.
  assert.equal(chartBlocks([], C, now, "WEEK").at(-1).start, DAY);
});

test("chart, whole history: from the birth date, else the first record, else just today", () => {
  const now = DAY + 12 * H; // 2026-12-23
  const born = { id: C, birth_date: "2026-10-01" }; // 84 days to 23 Dec, across the October clock change
  const first = firstDay(born, []);
  assert.equal(first, new Date(2026, 9, 1).getTime());
  const b = chartBlocks([], C, now, "ALL", first);
  assert.equal(b.reduce((n, x) => n + x.days, 0), 84);
  assert.equal(b.length, 12);
  assert.equal(b[0].start, first);
  // A short history is one row a day; none or a future date is today alone.
  assert.equal(chartBlocks([], C, now, "ALL", new Date(2026, 11, 19).getTime()).length, 5);
  assert.deepEqual(chartBlocks([], C, now, "ALL", null).map((x) => x.days), [1]);
  assert.deepEqual(chartBlocks([], C, now, "ALL", new Date(2027, 0, 1).getTime()).map((x) => x.days), [1]);
  // A long one still fits in 13 rows, the first one shorter.
  const long = chartBlocks([], C, now, "ALL", new Date(2025, 0, 1).getTime());
  assert.ok(long.length <= 13);
  assert.equal(long[0].start, new Date(2025, 0, 1).getTime());
  assert.ok(long[0].days <= long[1].days);
  // Without a birth date the first record counts, deleted ones and other children aside.
  const evs = [
    ev("diaper", DAY - 3 * 24 * H + 5 * H, DAY - 3 * 24 * H + 5 * H, { wet: true }),
    { ...ev("diaper", DAY - 9 * 24 * H, DAY - 9 * 24 * H, { wet: true }), deleted: true },
    { ...ev("diaper", DAY - 20 * 24 * H, DAY - 20 * 24 * H, { wet: true }), child_id: "other" },
  ];
  assert.equal(firstDay({ id: C }, evs), DAY - 3 * 24 * H);
  assert.equal(firstDay({ id: C, birth_date: "1 Oct" }, []), null);
  assert.equal(firstDay({ id: C }, []), null);
});

test("addSummaries adds every field", () => {
  assert.deepEqual(addSummaries({ feedings: 1, sleepMs: 2 }, { feedings: 3, sleepMs: 4 }), { feedings: 4, sleepMs: 6 });
});

test("a temperature measurement: its own record, not a health note; levels as in the app", () => {
  const events = [
    ev("health", DAY + 8 * H, DAY + 8 * H, { kind: "temperature", temperature_c: 36.6 }),
    ev("health", DAY + 20 * H, DAY + 20 * H, { kind: "temperature", temperature_c: 38.2 }),
    ev("health", DAY + 21 * H, DAY + 21 * H, { kind: "rash" }),
    ev("health", DAY - 30 * H, DAY - 30 * H, { kind: "fever", temperature_c: 37.8 }),
  ];
  const s = summary(events, C, DAY, DAY + 24 * H, DAY + 23 * H);
  assert.equal(s.health, 1, "only the rash is a health note");
  assert.equal(s.temps, 2);
  assert.equal(s.tempMax, 38.2);
  assert.deepEqual(temperatures(events, C).map((r) => r.c), [37.8, 36.6, 38.2], "an older fever note with a number counts, oldest first");
  assert.equal(tempLevel(36.6), "normal");
  assert.equal(tempLevel(37.4), "normal");
  assert.equal(tempLevel(37.5), "raised");
  assert.equal(tempLevel(38.0), "fever");
});
