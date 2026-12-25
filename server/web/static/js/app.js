// The web dashboard: sign in, pull records with the sync API, show "time
// since", running timers, today's summary and timeline. Live: polls the
// server every few seconds while the page is visible.

import * as api from "./api.js";
import {
  sinceOf, localDay, summary, timeline, segments, liveChildren, mergeRecords, ageOf, resolveLook, cm, growthSeries, latestGrowth, sparkline, photosOf, vaccinesOf, nextBreast, week, chartBlocks, firstDay, PERIODS, DEFAULT_PERIOD, toCSV, showDoctor, tempLevel,
} from "./model.js";
import { t, pickLang, agoText, durationText, ageText, LANGS } from "./i18n.js";

const TYPES = ["feeding", "sleep", "diaper", "walk"];
const POLL_MS = 5_000;
const RETRY_MAX_MS = 30_000;
const KEY = "babylog.web";

// ---- state ----------------------------------------------------------------

const saved = load();
const state = {
  token: saved.token ?? null,
  user: saved.user ?? null,
  theme: saved.theme ?? "system", // system | light | dark
  red: saved.red ?? false,
  lang: saved.lang ?? "auto", // auto | en | uk | ru
  panel: saved.panel ?? new URLSearchParams(location.search).has("panel"),
  childId: saved.childId ?? null,
  period: saved.period in PERIODS ? saved.period : DEFAULT_PERIOD,
  cursor: 0,
  children: new Map(),
  events: new Map(),
  photos: new Map(),
  photoOpen: null,
  loaded: false,
  online: true,
  lastSync: null,
  settingsOpen: false,
  error: null,
  busy: false,
};

function load() {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? "{}") ?? {};
  } catch {
    return {};
  }
}

function save() {
  const { token, user, theme, red, lang, panel, childId, period } = state;
  localStorage.setItem(KEY, JSON.stringify({ token, user, theme, red, lang, panel, childId, period }));
}

const lang = () => (state.lang === "auto" ? pickLang(navigator.languages ?? [navigator.language]) : state.lang);
/** A number with one decimal, as the chosen language writes it: 36.6 or 36,6. */
const num1 = (n) => new Intl.NumberFormat(lang(), { minimumFractionDigits: 1, maximumFractionDigits: 1 }).format(n);
const L = (key, vars) => t(lang(), key, vars);
const locale = () => ({ en: "en-GB", uk: "uk-UA", ru: "ru-RU" })[lang()];
const hhmm = (ms) => new Intl.DateTimeFormat(locale(), { hour: "2-digit", minute: "2-digit" }).format(ms);

// ---- DOM helpers ----------------------------------------------------------

/** Builds an element. Text goes in as text, never as HTML. */
function h(tag, attrs = {}, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (v == null || v === false) continue;
    if (k === "class") el.className = v;
    else if (k === "text") el.textContent = v;
    else if (k.startsWith("on")) el.addEventListener(k.slice(2), v);
    else el.setAttribute(k, v === true ? "" : v);
  }
  for (const kid of kids.flat()) if (kid != null) el.append(kid);
  return el;
}

// ---- look ----------------------------------------------------------------

const darkQuery = matchMedia("(prefers-color-scheme: dark)");

function applyLook() {
  const root = document.documentElement;
  root.dataset.look = resolveLook(state.theme, state.red, darkQuery.matches);
  root.dataset.panel = state.panel ? "1" : "0";
  root.lang = lang();
  const color = getComputedStyle(root).getPropertyValue("--bg").trim();
  document.querySelector('meta[name="theme-color"]')?.setAttribute("content", color || "#fef7ff");
}
darkQuery.addEventListener("change", () => render());

// ---- wake lock for the wall panel ----------------------------------------

let wakeLock = null;
async function keepAwake() {
  if (!state.panel || !("wakeLock" in navigator) || document.visibilityState !== "visible") return;
  try {
    wakeLock ??= await navigator.wakeLock.request("screen");
    wakeLock.addEventListener("release", () => { wakeLock = null; });
  } catch {
    wakeLock = null; // not a secure context, or refused: the panel still works
  }
}
function letSleep() {
  wakeLock?.release();
  wakeLock = null;
}

// ---- sync ----------------------------------------------------------------

let timer = null;
let failures = 0;

async function syncNow() {
  clearTimeout(timer);
  if (!state.token) return;
  try {
    let more = true;
    while (more) {
      const r = await api.sync(state.token, state.cursor);
      mergeRecords(state.children, r.children);
      mergeRecords(state.events, r.events);
      mergeRecords(state.photos, r.photos ?? []);
      if (r.cursor > state.cursor) state.cursor = r.cursor;
      more = r.more;
    }
    state.loaded = true;
    state.online = true;
    state.lastSync = Date.now();
    failures = 0;
  } catch (e) {
    if (e instanceof api.ApiError && e.status === 401) {
      signOut();
      return;
    }
    state.online = false;
    failures++;
  }
  render();
  schedule();
}

function schedule() {
  clearTimeout(timer);
  if (!state.token || document.visibilityState !== "visible") return;
  const wait = failures ? Math.min(POLL_MS * 2 ** failures, RETRY_MAX_MS) : POLL_MS;
  timer = setTimeout(syncNow, wait);
}

document.addEventListener("visibilitychange", () => {
  if (document.visibilityState === "visible") {
    syncNow();
    keepAwake();
  } else {
    clearTimeout(timer);
  }
});

function signOut() {
  clearTimeout(timer);
  letSleep();
  Object.assign(state, {
    token: null, user: null, cursor: 0, loaded: false, settingsOpen: false,
    children: new Map(), events: new Map(), photos: new Map(), photoOpen: null,
  });
  for (const url of photoUrls.values()) if (url !== "pending") URL.revokeObjectURL(url);
  photoUrls.clear();
  save();
  render();
}

// ---- sign-in -------------------------------------------------------------

// The form is built once and kept across renders, so a wrong password does
// not clear what was typed.
let signIn = null;

function signInView() {
  if (signIn && signIn.lang === lang()) {
    signIn.err.textContent = state.error ?? "";
    signIn.btn.disabled = state.busy;
    return signIn.view;
  }
  const loginInput = h("input", { name: "login", autocomplete: "username", autocapitalize: "none", spellcheck: "false", required: true });
  const pwInput = h("input", { name: "password", type: "password", autocomplete: "current-password", required: true });
  const err = h("p", { class: "error", role: "alert", text: state.error ?? "" });
  const btn = h("button", { type: "submit", class: "primary", text: L("sign_in"), disabled: state.busy });
  const form = h("form", {
    class: "signin",
    onsubmit: async (ev) => {
      ev.preventDefault();
      state.busy = true;
      state.error = null;
      render();
      try {
        const r = await api.login(loginInput.value.trim(), pwInput.value, "Web");
        Object.assign(state, { token: r.token, user: r.user, busy: false, error: null });
        signIn = null;
        save();
        render();
        syncNow();
        keepAwake();
      } catch (e) {
        state.busy = false;
        state.error = !(e instanceof api.ApiError) ? L("unreachable")
          : e.status === 401 ? L("wrong_login") : e.status === 429 ? L("too_many") : L("server_error");
        render();
        pwInput.select();
      }
    },
  },
  h("img", { src: "icon.svg", alt: "", class: "logo", width: 72, height: 72 }),
  h("h1", { text: L("app_name") }),
  h("label", {}, h("span", { text: L("login") }), loginInput),
  h("label", {}, h("span", { text: L("password") }), pwInput),
  err,
  btn);
  signIn = { lang: lang(), err, btn, view: h("main", { class: "center" }, form) };
  return signIn.view;
}

// ---- dashboard -----------------------------------------------------------

function describe(e) {
  const p = e.payload ?? {};
  switch (e.type) {
    case "feeding": {
      if (p.kind === "breast") return L(`breast_${p.side}`);
      if (p.kind === "solid") return [L("solid"), p.food].filter(Boolean).join(", ");
      return `${L(p.kind)}, ${L("ml", { n: p.amount_ml })}`;
    }
    case "diaper": {
      const parts = [p.wet && p.dirty ? L("wet_dirty") : p.wet ? L("wet") : L("dirty")];
      if (p.color) parts.push(L(`stool_${p.color}`));
      if (showDoctor(p.color)) parts.push(L("show_doctor"));
      return parts.join(", ");
    }
    case "health": {
      if (p.kind === "temperature" && p.temperature_c != null) {
        const parts = [L("temp", { t: num1(p.temperature_c) }), L(`temp_${tempLevel(p.temperature_c)}`)];
        if (p.note) parts.push(p.note);
        return parts.join(", ");
      }
      const parts = [L(p.kind)];
      if (p.temperature_c != null) parts.push(L("temp", { t: num1(p.temperature_c) }));
      if (p.note) parts.push(p.note);
      return parts.join(", ");
    }
    case "growth": {
      const parts = [];
      if (p.weight_g != null) parts.push(L("grams", { n: p.weight_g }));
      if (p.length_mm != null) parts.push(L("cm", { n: cm(p.length_mm) }));
      if (p.head_mm != null) parts.push(L("head_cm", { n: cm(p.head_mm) }));
      return parts.join(", ");
    }
    case "medicine":
      return [p.name, p.amount, p.note].filter(Boolean).join(", ");
    case "pumping":
      return [L("pumped", { n: p.amount_ml }), p.side && L(`side_${p.side}`)].filter(Boolean).join(", ");
    case "vaccine": {
      const parts = [p.name];
      if (p.dose != null) parts.push(L("dose", { n: p.dose }));
      if (p.note) parts.push(p.note);
      return parts.join(", ");
    }
    default:
      return L(e.type);
  }
}

function card(type, events, childId, now) {
  const s = sinceOf(events, childId, type, now);
  let big = L("never");
  let detail = "";
  if (s.running) {
    big = durationText(lang(), now - s.event.started_at);
    const since = L("since", { time: hhmm(s.event.started_at) });
    detail = type === "feeding" ? `${describe(s.event)} · ${since}` : since;
  } else if (s.event) {
    big = agoText(lang(), s.ago);
    const at = s.event.ended_at ?? s.event.started_at;
    const dur = s.event.ended_at != null && s.event.ended_at > s.event.started_at
      ? ` · ${durationText(lang(), s.event.ended_at - s.event.started_at)}` : "";
    detail = `${type === "feeding" || type === "diaper" ? describe(s.event) + " · " : ""}${hhmm(at)}${dur}`;
  }
  const next = type === "feeding" && !s.running ? nextBreast(events, childId) : null;
  return h("article", { class: `card t-${type}${s.running ? " running" : ""}`, "data-type": type },
    h("h2", {}, h("span", { class: "dot", "aria-hidden": "true" }), L(type),
      s.running ? h("span", { class: "badge", text: L("live") }) : null,
      next ? h("span", { class: "badge next", text: L("next_breast", { side: L(`side_${next}`) }) }) : null),
    h("p", { class: "big", text: big }),
    h("p", { class: "detail", text: detail }));
}

function dayBar(events, childId, day, now) {
  const bar = h("div", { class: "bar", role: "img", "aria-label": L("today") });
  for (const s of segments(events, childId, day.start, day.end, now)) {
    const el = h("span", { class: `seg t-${s.type}${s.point ? " point" : ""}${s.running ? " running" : ""}` });
    el.style.left = `${(s.left * 100).toFixed(3)}%`;
    if (!s.point) el.style.width = `${Math.max(s.width * 100, 0.4).toFixed(3)}%`;
    bar.append(el);
  }
  const mark = h("span", { class: "now" });
  mark.style.left = `${(((now - day.start) / (day.end - day.start)) * 100).toFixed(3)}%`;
  bar.append(mark);
  const hours = h("div", { class: "hours", "aria-hidden": "true" });
  for (const hr of [0, 6, 12, 18, 24]) hours.append(h("span", { text: String(hr).padStart(2, "0") }));
  return h("div", { class: "daybar" }, bar, hours);
}

function tiles(events, childId, day, now) {
  const s = summary(events, childId, day.start, day.end, now);
  const tile = (label, value, sub) => h("div", { class: "tile" },
    h("span", { class: "label", text: label }), h("span", { class: "value", text: value }),
    sub ? h("span", { class: "sub", text: sub }) : null);
  const list = [
    tile(L("sum_feedings"), String(s.feedings)),
    tile(L("sum_breast"), durationText(lang(), s.breastMs)),
    tile(L("sum_sleep"), durationText(lang(), s.sleepMs)),
    tile(L("sum_diapers"), String(s.diapers), L("sum_wet_dirty", { wet: s.wet, dirty: s.dirty })),
  ];
  // The wall panel keeps to the four main tiles, so it fits one screen.
  if (state.panel) return h("div", { class: "tiles" }, list);
  if (s.breastMilkMl) list.push(tile(L("sum_breast_milk"), L("ml", { n: s.breastMilkMl })));
  if (s.formulaMl) list.push(tile(L("sum_formula"), L("ml", { n: s.formulaMl })));
  if (s.pumpedMl) list.push(tile(L("sum_pumped"), L("ml", { n: s.pumpedMl })));
  if (s.walkMs) list.push(tile(L("sum_walks"), durationText(lang(), s.walkMs)));
  if (s.tempMax != null) list.push(tile(L("sum_temp_max"), L("temp", { t: num1(s.tempMax) }), L(`temp_${tempLevel(s.tempMax)}`)));
  if (s.health) list.push(tile(L("sum_health"), String(s.health)));
  return h("div", { class: "tiles" }, list);
}

function eventList(events, childId, day) {
  const items = timeline(events, childId, day.start, day.end);
  if (!items.length) return h("p", { class: "empty", text: L("nothing_today") });
  return h("ol", { class: "events" }, items.map((e) => {
    const time = e.ended_at != null && e.ended_at !== e.started_at
      ? `${hhmm(e.started_at)}–${hhmm(e.ended_at)}`
      : e.ended_at == null ? `${hhmm(e.started_at)}–…` : hhmm(e.started_at);
    const dur = e.ended_at != null && e.ended_at > e.started_at ? durationText(lang(), e.ended_at - e.started_at) : "";
    return h("li", { class: `t-${e.type}` },
      h("span", { class: "dot", "aria-hidden": "true" }),
      h("time", { text: time }),
      h("span", { class: "what" }, h("b", { text: L(e.type) }), ` ${e.type === "sleep" || e.type === "walk" ? "" : describe(e)}`),
      h("span", { class: "dur", text: dur }),
      photosOf(state.photos, e.id).length
        ? h("span", { class: "photos" }, photosOf(state.photos, e.id).map(photoThumb))
        : null);
  }));
}

const SVG = "http://www.w3.org/2000/svg";

/** The latest weight, length and head size, with a weight line when there are two or more. */
function growthView(events, childId) {
  const last = latestGrowth(events, childId);
  if (!Object.keys(last).length) return null;
  const date = (t) => new Intl.DateTimeFormat(locale(), { day: "numeric", month: "short" }).format(t);
  const tile = (label, p, text) => h("div", { class: "tile" },
    h("span", { class: "label", text: label }), h("span", { class: "value", text }),
    h("span", { class: "sub", text: date(p.t) }));
  const tiles = [];
  if (last.weight_g) tiles.push(tile(L("growth_weight"), last.weight_g, L("grams", { n: last.weight_g.v })));
  if (last.length_mm) tiles.push(tile(L("growth_length"), last.length_mm, L("cm", { n: cm(last.length_mm.v) })));
  if (last.head_mm) tiles.push(tile(L("growth_head"), last.head_mm, L("cm", { n: cm(last.head_mm.v) })));
  const points = sparkline(growthSeries(events, childId, "weight_g"), 100, 30);
  let line = null;
  if (points) {
    line = document.createElementNS(SVG, "svg");
    line.setAttribute("class", "spark t-growth");
    line.setAttribute("viewBox", "-2 -2 104 34");
    line.setAttribute("preserveAspectRatio", "none");
    line.setAttribute("role", "img");
    line.setAttribute("aria-label", L("growth_weight"));
    const pl = document.createElementNS(SVG, "polyline");
    pl.setAttribute("points", points);
    line.append(pl);
  }
  return h("section", { class: "growth" }, h("h2", { text: L("growth") }), h("div", { class: "tiles" }, tiles), line);
}

// Photo files by sha256, as object URLs; fetched once each.
const photoUrls = new Map();

function photoThumb(p) {
  const img = h("img", { class: "thumb", alt: p.problem ? L("photo_problem") : L("photo"), loading: "lazy" });
  const url = photoUrls.get(p.sha256);
  if (url && url !== "pending") img.src = url;
  else if (!url) {
    photoUrls.set(p.sha256, "pending");
    api.photoFile(state.token, p.id)
      .then((blob) => { photoUrls.set(p.sha256, URL.createObjectURL(blob)); render(); })
      .catch(() => photoUrls.delete(p.sha256));
  }
  const open = () => { state.photoOpen = p.id; render(); };
  return h("button", { type: "button", class: `photo${p.problem ? " problem" : ""}`, onclick: open,
    title: p.note ?? "" }, img);
}

function photoViewer() {
  const p = state.photos.get(state.photoOpen);
  const url = p && photoUrls.get(p.sha256);
  if (!p || !url || url === "pending") return null;
  const close = () => { state.photoOpen = null; render(); };
  return h("div", { class: "viewer", role: "dialog", "aria-modal": "true", onclick: close },
    h("img", { src: url, alt: p.problem ? L("photo_problem") : L("photo") }),
    p.problem || p.note ? h("p", { class: p.problem ? "problem" : "", text: [p.problem ? L("photo_problem") : "", p.note ?? ""].filter(Boolean).join(": ") }) : null);
}

/** The last seven days: hours of sleep as bars on a 24-hour scale, and the number of feedings. */
function weekView(events, childId, now) {
  const days = week(events, childId, now);
  const wd = new Intl.DateTimeFormat(locale(), { weekday: "short" });
  const cols = days.map((d) => {
    const hours = d.summary.sleepMs / 3_600_000;
    const bar = h("span", { class: "wbar t-sleep" });
    bar.style.height = `${Math.min(100, (hours / 24) * 100).toFixed(1)}%`;
    return h("div", { class: "wcol" },
      h("div", { class: "wtrack", title: L("sum_sleep") }, bar),
      h("span", { class: "wsleep", text: L("hours", { n: hours.toFixed(1) }) }),
      h("span", { class: "wfeed", title: L("sum_feedings"), text: String(d.summary.feedings) }),
      h("span", { class: "wday", text: wd.format(d.start) }));
  });
  return h("section", { class: "week" }, h("h2", { text: L("week") }),
    h("div", { class: "wgrid" }, cols),
    h("p", { class: "wlegend" },
      h("span", { class: "dot t-sleep", "aria-hidden": "true" }), ` ${L("sum_sleep")} · # ${L("sum_feedings")}`));
}

/** The last eight weeks: average hours of sleep a day as bars on a 24-hour scale, and feedings a day. */
/** Sleep and feedings over the chosen period, a day on average in each column; the chips choose the period. */
function weeksView(events, child, now) {
  const blocks = chartBlocks(events, child.id, now, state.period, firstDay(child, events));
  const fmt = new Intl.DateTimeFormat(locale(), { day: "numeric", month: "short" });
  const dayFmt = new Intl.DateTimeFormat(locale(), { weekday: "short" });
  const cols = blocks.map((b) => {
    const hours = b.summary.sleepMs / 3_600_000 / b.days;
    const bar = h("span", { class: "wbar t-sleep" });
    bar.style.height = `${Math.min(100, (hours / 24) * 100).toFixed(1)}%`;
    return h("div", { class: "wcol" },
      h("div", { class: "wtrack", title: L("sum_sleep") }, bar),
      h("span", { class: "wsleep", text: L("hours", { n: hours.toFixed(1) }) }),
      h("span", { class: "wfeed", title: L("sum_feedings"), text: (b.summary.feedings / b.days).toFixed(1) }),
      h("span", { class: "wday", text: (b.days === 1 ? dayFmt : fmt).format(b.start) }));
  });
  const chips = Object.keys(PERIODS).map((p) => h("button", {
    class: p === state.period ? "chip on" : "chip",
    "data-period": p,
    "aria-pressed": String(p === state.period),
    text: L(`period_${p}`),
    onclick: () => { state.period = p; save(); render(); },
  }));
  const grid = h("div", { class: "wgrid" }, cols);
  if (blocks.length > 8) grid.classList.add("dense");
  grid.style.gridTemplateColumns = `repeat(${blocks.length}, minmax(0, 1fr))`;
  return h("section", { class: "week weeks" }, h("h2", { text: L("weeks") }),
    h("div", { class: "periods", role: "group", "aria-label": L("period") }, chips),
    grid,
    h("p", { class: "wlegend" }, L("weeks_legend")));
}

/** Every vaccination given, newest first, with its date. */
function vaccinesView(events, childId) {
  const list = vaccinesOf(events, childId);
  if (!list.length) return null;
  const date = (t) => new Intl.DateTimeFormat(locale(), { day: "numeric", month: "short", year: "numeric" }).format(t);
  return h("section", { class: "vaccines" }, h("h2", { text: L("vaccines") }),
    h("ol", { class: "events" }, list.map((e) => h("li", { class: "t-vaccine" },
      h("span", { class: "dot", "aria-hidden": "true" }),
      h("time", { text: date(e.started_at) }),
      h("span", { class: "what", text: describe(e) }),
      h("span", { class: "dur" })))));
}

/** Saves the shown child's records as a CSV file. */
function downloadCSV() {
  const kids = liveChildren([...state.children.values()]);
  const child = kids.find((c) => c.id === state.childId) ?? kids[0];
  if (!child) return;
  // A byte-order mark, so Excel reads the names and notes as UTF-8.
  const blob = new Blob(["\uFEFF", toCSV([...state.events.values()], child.id)], { type: "text/csv;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const a = h("a", { href: url, download: `babylog-${child.name}-${new Date().toISOString().slice(0, 10)}.csv` });
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

function settingsView() {
  const select = (label, value, options, onchange) => h("label", { class: "row" },
    h("span", { text: label }),
    h("select", { onchange: (ev) => onchange(ev.target.value) },
      options.map(([v, text]) => h("option", { value: v, selected: v === value, text }))));
  const set = (patch) => { Object.assign(state, patch); save(); render(); };
  return h("aside", { class: "settings", "aria-label": L("settings") },
    select(L("theme"), state.theme, [["system", L("theme_system")], ["light", L("theme_light")], ["dark", L("theme_dark")]],
      (v) => set({ theme: v })),
    h("label", { class: "row check" },
      h("input", { type: "checkbox", checked: state.red, onchange: (ev) => set({ red: ev.target.checked }) }),
      h("span", { text: L("red_night") })),
    select(L("language"), state.lang, [["auto", L("lang_auto")], ...LANGS.map((l) => [l, { en: "English", uk: "Українська", ru: "Русский" }[l]])],
      (v) => set({ lang: v })),
    h("div", { class: "row buttons" },
      h("button", { type: "button", onclick: () => { set({ panel: !state.panel, settingsOpen: false }); state.panel ? keepAwake() : letSleep(); },
        text: state.panel ? L("panel_exit") : L("panel") }),
      h("button", { type: "button", class: "csv", onclick: downloadCSV, text: L("download_csv") }),
      h("button", { type: "button", class: "quiet", onclick: signOut, text: `${L("sign_out")} (${state.user?.login ?? ""})` })));
}

function dashboardView(now) {
  const kids = liveChildren([...state.children.values()]);
  const child = kids.find((c) => c.id === state.childId) ?? kids[0] ?? null;
  const events = [...state.events.values()];
  const day = localDay(now);

  const status = h("span", { class: `status${state.online ? "" : " off"}`,
    text: state.online ? (state.lastSync ? L("updated", { time: hhmm(state.lastSync) }) : "…") : L("offline") });
  const age = child ? ageOf(child.birth_date, now) : null;
  const who = child
    ? (kids.length > 1
      ? h("select", { class: "child", onchange: (ev) => { state.childId = ev.target.value; save(); render(); } },
        kids.map((c) => h("option", { value: c.id, selected: c.id === child.id, text: c.name })))
      : h("h1", { class: "child", text: child.name }))
    : h("h1", { class: "child", text: L("app_name") });

  const header = h("header", { class: "top" },
    h("div", { class: "who" }, who, age ? h("span", { class: "age", text: ageText(lang(), age) }) : null),
    h("time", { class: "clock", text: hhmm(now) }),
    h("div", { class: "right" }, status,
      h("button", { type: "button", class: "icon", "aria-label": L("settings"), "aria-expanded": String(state.settingsOpen),
        onclick: () => { state.settingsOpen = !state.settingsOpen; render(); }, text: "⚙" })));

  if (!state.loaded) return h("div", { class: "shell" }, header, state.settingsOpen ? settingsView() : null, h("main", { class: "center" }, h("p", { class: "muted", text: "…" })));
  if (!child) return h("div", { class: "shell" }, header, state.settingsOpen ? settingsView() : null, h("main", { class: "center" }, h("p", { class: "muted", text: L("no_child") })));

  return h("div", { class: "shell" }, header,
    state.settingsOpen ? settingsView() : null,
    photoViewer(),
    h("main", { class: "dash" },
      h("section", { class: "cards" }, TYPES.map((tp) => card(tp, events, child.id, now))),
      h("section", { class: "day" },
        h("h2", { text: `${L("today")}, ${new Intl.DateTimeFormat(locale(), { day: "numeric", month: "long" }).format(now)}` }),
        dayBar(events, child.id, day, now),
        tiles(events, child.id, day, now)),
      state.panel ? null : weekView(events, child.id, now),
      state.panel ? null : weeksView(events, child, now),
      state.panel ? null : growthView(events, child.id),
      state.panel ? null : vaccinesView(events, child.id),
      h("section", { class: "list" }, eventList(events, child.id, day))));
}

// ---- render loop ---------------------------------------------------------

function render() {
  applyLook();
  const app = document.getElementById("app");
  const view = state.token ? dashboardView(Date.now()) : signInView();
  if (app.firstChild !== view) app.replaceChildren(view);
}

document.addEventListener("keydown", (ev) => {
  if (ev.key === "Escape" && state.photoOpen) { state.photoOpen = null; render(); }
});

render();
if (state.token) {
  syncNow();
  keepAwake();
}
// "Time since" moves by the minute; redraw often enough to stay on time.
setInterval(() => { if (state.token && !state.settingsOpen) render(); }, 10_000);
