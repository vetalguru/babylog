// Pure functions over synced records. Times are Unix milliseconds; "local"
// means the browser's time zone. No DOM here, so Node tests cover it.

const MIN = 60_000;

/** "How long ago", the same rule as the app: under a minute (or in the
 * future) is just now, then minutes, then hours and minutes. */
export function timeAgo(elapsedMs) {
  const minutes = Math.floor(elapsedMs / MIN);
  if (minutes < 1) return { kind: "just_now" };
  if (minutes < 60) return { kind: "minutes", m: minutes };
  return { kind: "hours", h: Math.floor(minutes / 60), m: minutes % 60 };
}

function live(events, childId) {
  return events.filter((e) => !e.deleted && e.child_id === childId);
}

function newestFirst(a, b) {
  if (a.started_at !== b.started_at) return b.started_at - a.started_at;
  return a.id < b.id ? 1 : a.id > b.id ? -1 : 0;
}

/** The latest event of a type for a child, as the app's "latest". */
export function latestOf(events, childId, type) {
  const list = live(events, childId).filter((e) => e.type === type).sort(newestFirst);
  return list[0] ?? null;
}

/** Timers still running (no end), newest first. */
export function runningOf(events, childId) {
  return live(events, childId).filter((e) => e.ended_at == null).sort(newestFirst);
}

/** What a "time since" card shows for one type. */
export function sinceOf(events, childId, type, now) {
  const run = runningOf(events, childId).find((e) => e.type === type);
  if (run) return { running: true, event: run, ago: timeAgo(now - run.started_at) };
  const last = latestOf(events, childId, type);
  if (!last) return { running: false, event: null, ago: null };
  return { running: false, event: last, ago: timeAgo(now - (last.ended_at ?? last.started_at)) };
}

/** The local calendar day around t: [start, end). */
export function localDay(t) {
  const d = new Date(t);
  return {
    start: new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime(),
    end: new Date(d.getFullYear(), d.getMonth(), d.getDate() + 1).getTime(),
  };
}

function overlap(e, from, to, now) {
  const end = e.ended_at ?? Math.max(e.started_at, now);
  return Math.max(0, Math.min(end, to) - Math.max(e.started_at, from));
}

const inDay = (e, from, to) => e.started_at >= from && e.started_at < to;

/** Up to 37.4 °C the usual temperature, from 38.0 a fever, raised between. */
export function tempLevel(c) {
  if (c >= 38) return "fever";
  if (c > 37.4) return "raised";
  return "normal";
}

/** Every temperature measured for the child, oldest first: { at, c }. */
export function temperatures(events, childId) {
  return live(events, childId)
    .filter((e) => e.type === "health" && e.payload?.temperature_c != null)
    .map((e) => ({ at: e.started_at, c: e.payload.temperature_c }))
    .sort((a, b) => a.at - b.at);
}

/** Totals for one child between from and to; running timers count up to now. */
export function summary(events, childId, from, to, now) {
  const s = {
    feedings: 0, breastMs: 0, breastMilkMl: 0, formulaMl: 0,
    sleepMs: 0, walkMs: 0, diapers: 0, wet: 0, dirty: 0, health: 0, pumpedMl: 0,
    tempMax: null, temps: 0,
  };
  for (const e of live(events, childId)) {
    const p = e.payload ?? {};
    switch (e.type) {
      case "feeding":
        if (p.kind === "breast") s.breastMs += overlap(e, from, to, now);
        if (!inDay(e, from, to)) break;
        s.feedings++;
        if (p.kind === "bottle_breastmilk") s.breastMilkMl += p.amount_ml ?? 0;
        if (p.kind === "formula") s.formulaMl += p.amount_ml ?? 0;
        break;
      case "sleep":
        s.sleepMs += overlap(e, from, to, now);
        break;
      case "walk":
        s.walkMs += overlap(e, from, to, now);
        break;
      case "diaper":
        if (!inDay(e, from, to)) break;
        s.diapers++;
        if (p.wet) s.wet++;
        if (p.dirty) s.dirty++;
        break;
      case "health":
        if (!inDay(e, from, to)) break;
        if (p.temperature_c != null) {
          s.temps++;
          s.tempMax = s.tempMax == null ? p.temperature_c : Math.max(s.tempMax, p.temperature_c);
        }
        // A measurement alone is not a health note: 36.6 is not an illness.
        if (p.kind !== "temperature") s.health++;
        break;
      case "pumping":
        if (inDay(e, from, to)) s.pumpedMl += p.amount_ml ?? 0;
        break;
    }
  }
  return s;
}

function touches(e, from, to) {
  if (e.started_at >= to) return false;
  if (e.ended_at == null) return true;
  if (e.ended_at === e.started_at) return e.started_at >= from;
  return e.ended_at > from;
}

/** The events that touch [from, to), newest first. */
export function timeline(events, childId, from, to) {
  return live(events, childId).filter((e) => touches(e, from, to)).sort(newestFirst);
}

/** Blocks for a day bar: left and width as parts of the day, by start. */
export function segments(events, childId, from, to, now) {
  const span = to - from;
  return timeline(events, childId, from, to)
    .reverse()
    .map((e) => {
      const point = e.ended_at != null && e.ended_at === e.started_at;
      const start = Math.max(e.started_at, from);
      const end = point ? start : Math.min(e.ended_at ?? Math.max(now, e.started_at), to);
      return {
        type: e.type,
        left: (start - from) / span,
        width: Math.max(0, end - start) / span,
        running: e.ended_at == null,
        point,
      };
    });
}

/** Children that are not deleted, by name. */
export function liveChildren(children) {
  return children.filter((c) => !c.deleted).sort((a, b) => a.name.localeCompare(b.name));
}

/** Keep the newer version of each record, by the server's rule: later
 * updated_at wins, a tie goes to the larger device_id. */
export function mergeRecords(map, records) {
  for (const r of records) {
    const old = map.get(r.id);
    if (!old || r.updated_at > old.updated_at ||
        (r.updated_at === old.updated_at && r.device_id > old.device_id)) {
      map.set(r.id, r);
    }
  }
  return map;
}

/** Age in whole months and days from "YYYY-MM-DD", or null. */
export function ageOf(birthDate, now) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(birthDate ?? "");
  if (!m) return null;
  const by = +m[1], bm = +m[2] - 1, bd = +m[3];
  const t = new Date(now);
  const ty = t.getFullYear(), tm = t.getMonth(), td = t.getDate();
  if (new Date(by, bm, bd) > new Date(ty, tm, td)) return null;
  let total = (ty - by) * 12 + (tm - bm);
  // A month is full on the same day of a later month, or on its last day when it is shorter
  // (born on January 31: a month on February 28; born on February 29: a year on February 28).
  const monthDay = (k) => Math.min(bd, new Date(by, bm + k + 1, 0).getDate());
  if (td < monthDay(total)) total--;
  const anchor = new Date(by, bm + total, monthDay(total));
  const days = Math.round((Date.UTC(ty, tm, td) - Date.UTC(anchor.getFullYear(), anchor.getMonth(), anchor.getDate())) / 86_400_000);
  return { years: Math.floor(total / 12), months: total % 12, weeks: Math.floor(days / 7), days: days % 7 };
}

/** Which palette to show, as the app: the red night mode only applies when
 * the theme is effectively dark. */
export function resolveLook(theme, redNight, systemDark) {
  const dark = theme === "dark" || (theme !== "light" && systemDark);
  if (!dark) return "light";
  return redNight ? "red" : "dark";
}

// Millimetres as centimetres with one decimal, as the app shows them: 525 -> "52.5".
export function cm(mm) {
  return `${Math.trunc(mm / 10)}.${mm % 10}`;
}

export const GROWTH_KEYS = ["weight_g", "length_mm", "head_mm"];

/** One growth value over time, oldest first: [{t, v}]. Later records win a tie. */
export function growthSeries(events, childId, key) {
  return live(events, childId)
    .filter((e) => e.type === "growth" && e.payload && e.payload[key] != null)
    .sort((a, b) => a.started_at - b.started_at || (a.id < b.id ? -1 : 1))
    .map((e) => ({ t: e.started_at, v: e.payload[key] }));
}

/** The latest value of each growth key that has one: {weight_g: {t, v}, ...}. */
export function latestGrowth(events, childId) {
  const out = {};
  for (const key of GROWTH_KEYS) {
    const s = growthSeries(events, childId, key);
    if (s.length) out[key] = s[s.length - 1];
  }
  return out;
}

/** A polyline for a series in a width x height box, time across, value up. */
export function sparkline(series, width, height) {
  if (series.length < 2) return "";
  const t0 = series[0].t;
  const t1 = series[series.length - 1].t;
  const vs = series.map((p) => p.v);
  const lo = Math.min(...vs);
  const hi = Math.max(...vs);
  const x = (t) => (t1 === t0 ? 0 : ((t - t0) / (t1 - t0)) * width);
  const y = (v) => (hi === lo ? height / 2 : height - ((v - lo) / (hi - lo)) * height);
  return series.map((p) => `${x(p.t).toFixed(1)},${y(p.v).toFixed(1)}`).join(" ");
}

/** The photos of an event that the server holds a file for, oldest first. */
export function photosOf(photos, eventId) {
  return [...photos.values()]
    .filter((p) => !p.deleted && p.uploaded && p.event_id === eventId)
    .sort((a, b) => a.taken_at - b.taken_at || (a.id < b.id ? -1 : 1));
}

/** A child's vaccinations, newest first. */
export function vaccinesOf(events, childId) {
  return live(events, childId).filter((e) => e.type === "vaccine").sort(newestFirst);
}

/** The breast to offer next: the other one than at the last breast feeding, or null. */
export function nextBreast(events, childId) {
  const last = live(events, childId)
    .filter((e) => e.type === "feeding" && e.payload?.kind === "breast")
    .sort(newestFirst)[0];
  return { left: "right", right: "left" }[last?.payload.side] ?? null;
}

/**
 * The last seven local days, oldest first, each with its start and its
 * summary; today counts up to now. Days follow the wall clock, so a day
 * with a clock change is 23 or 25 hours long.
 */
export function week(events, childId, now) {
  const days = [];
  let { start, end } = localDay(now);
  for (let i = 0; i < 7; i++) {
    days.unshift({ start, summary: summary(events, childId, start, end, now) });
    end = start;
    start = localDay(start - 1).start;
  }
  return days;
}

/** Two summaries added up, for a span of several days. */
export function addSummaries(a, b) {
  const out = {};
  for (const k of Object.keys(a)) out[k] = a[k] + (b[k] ?? 0);
  return out;
}

/** The chart's periods: days ending today, or null for the whole history. As the app's ChartPeriod. */
export const PERIODS = { WEEK: 7, WEEKS_4: 28, WEEKS_8: 56, MONTHS_3: 91, MONTHS_6: 182, YEAR: 364, ALL: null };
export const DEFAULT_PERIOD = "WEEKS_8";
const MAX_ROWS = 13;

/** The first local day of the whole history: the birth date, else the first record's day. */
export function firstDay(child, events) {
  if (child?.birth_date && /^\d{4}-\d{2}-\d{2}$/.test(child.birth_date)) {
    const [y, m, d] = child.birth_date.split("-").map(Number);
    return new Date(y, m - 1, d).getTime();
  }
  let first = Infinity;
  for (const e of events) if (e.child_id === child?.id && !e.deleted && e.started_at < first) first = e.started_at;
  return first === Infinity ? null : localDay(first).start;
}

/**
 * The chart's rows for a period, oldest first, as the app makes them: one
 * day each for a week, else a week or more each so there are at most 13;
 * with ALL the first row starts at [first] and may be shorter. Each row
 * adds up its days' summaries day by day; days is what to divide by.
 */
export function chartBlocks(events, childId, now, period = DEFAULT_PERIOD, first = null) {
  const today = localDay(now).start;
  const dayMs = (t, n) => { const d = new Date(t); return new Date(d.getFullYear(), d.getMonth(), d.getDate() + n).getTime(); };
  let total = PERIODS[period] ?? null;
  if (total == null) {
    const start = first != null && first <= today ? first : today;
    // Calendar days from start to today (a day is 23 or 25 hours when the clocks change).
    total = 1;
    while (dayMs(today, -total) >= start) total++;
  }
  const size = total <= 7 ? 1 : Math.max(7, Math.ceil(total / MAX_ROWS));
  const count = Math.ceil(total / size);
  const out = [];
  for (let back = count - 1; back >= 0; back--) {
    const lastBack = back * size;
    const firstBack = Math.min(lastBack + size - 1, total - 1);
    const days = firstBack - lastBack + 1;
    let sum = null;
    for (let i = firstBack; i >= lastBack; i--) {
      const s = dayMs(today, -i), e = dayMs(today, -i + 1);
      const d = summary(events, childId, s, e, now);
      sum = sum ? addSummaries(sum, d) : d;
    }
    out.push({ start: dayMs(today, -firstBack), days, summary: sum });
  }
  return out;
}

/** Stool colours worth showing to the pediatrician (as in the app's StoolColor). */
export function showDoctor(color) {
  return ["black", "red", "white", "gray"].includes(color);
}

export const CSV_COLUMNS = [
  "started", "ended", "minutes", "type",
  "kind", "side", "amount_ml", "food", "wet", "dirty", "color", "temperature_c",
  "weight_g", "length_mm", "head_mm", "name", "dose", "amount", "note",
];

const pad = (n) => String(n).padStart(2, "0");

/** Local wall-clock time as "YYYY-MM-DD HH:MM", which spreadsheets read as a date. */
export function localStamp(t) {
  const d = new Date(t);
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** One CSV cell: quoted when needed; text that a spreadsheet would run as a formula gets a leading apostrophe. */
export function csvCell(v) {
  if (v == null) return "";
  let s = String(v);
  if (typeof v === "string" && /^[=+\-@\t\r]/.test(s)) s = `'${s}`;
  return /[",\r\n]/.test(s) ? `"${s.replaceAll('"', '""')}"` : s;
}

/** A child's records as CSV (RFC 4180, CRLF), oldest first, without deleted ones. */
export function toCSV(events, childId) {
  const rows = live(events, childId)
    .sort((a, b) => a.started_at - b.started_at || (a.id < b.id ? -1 : 1))
    .map((e) => {
      const p = e.payload ?? {};
      const minutes = e.ended_at != null && e.ended_at > e.started_at ? Math.round((e.ended_at - e.started_at) / 60_000) : "";
      const cells = {
        started: localStamp(e.started_at),
        ended: e.ended_at == null ? "" : localStamp(e.ended_at),
        minutes,
        type: e.type,
        ...p,
      };
      return CSV_COLUMNS.map((c) => csvCell(cells[c])).join(",");
    });
  return [CSV_COLUMNS.join(","), ...rows].join("\r\n") + "\r\n";
}
