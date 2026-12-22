import { test } from "node:test";
import assert from "node:assert/strict";
import { STRINGS, LANGS, pickLang, t, agoText, durationText, ageText } from "../static/js/i18n.js";

test("every language has exactly the English keys", () => {
  const en = Object.keys(STRINGS.en).sort();
  for (const l of LANGS) assert.deepEqual(Object.keys(STRINGS[l]).sort(), en, l);
});

test("placeholders match English in every language", () => {
  const ph = (s) => (s.match(/\{[a-z]+\}/g) ?? []).sort().join(",");
  for (const l of LANGS) {
    for (const [k, v] of Object.entries(STRINGS.en)) assert.equal(ph(STRINGS[l][k]), ph(v), `${l}.${k}`);
  }
});

test("Ukrainian and Russian are translated, not copied from English", () => {
  const same = { uk: [], ru: [] };
  const allowed = new Set(["app_name", "temp"]); // "°C" is the same everywhere
  for (const l of ["uk", "ru"]) {
    for (const [k, v] of Object.entries(STRINGS.en)) if (!allowed.has(k) && STRINGS[l][k] === v) same[l].push(k);
  }
  assert.deepEqual(same, { uk: [], ru: [] });
});

test("pickLang from the browser's list", () => {
  assert.equal(pickLang(["uk-UA", "en"]), "uk");
  assert.equal(pickLang(["ru"]), "ru");
  assert.equal(pickLang(["de-DE", "ru-RU"]), "ru");
  assert.equal(pickLang(["de"]), "en");
  assert.equal(pickLang([]), "en");
});

test("time ago reads like the app in all three languages", () => {
  const two = { kind: "hours", h: 2, m: 5 };
  assert.equal(agoText("en", two), "2 h 05 min ago");
  assert.equal(agoText("uk", two), "2 год 05 хв тому");
  assert.equal(agoText("ru", two), "2 ч 05 мин назад");
  assert.equal(agoText("en", { kind: "minutes", m: 7 }), "7 min ago");
  assert.equal(agoText("uk", { kind: "just_now" }), "щойно");
  assert.equal(agoText("ru", { kind: "just_now" }), "только что");
});

test("durations and ages", () => {
  assert.equal(durationText("en", 0), "0 min");
  assert.equal(durationText("en", 59 * 60_000 + 59_999), "59 min");
  assert.equal(durationText("uk", (3 * 60 + 7) * 60_000), "3 год 07 хв");
  assert.equal(durationText("ru", 25 * 3_600_000), "25 ч 00 мин");
  assert.equal(ageText("en", { months: 2, days: 3 }), "2 mo 3 d");
  assert.equal(ageText("uk", { months: 0, days: 22 }), "0 міс 22 дн");
  assert.equal(ageText("ru", { months: 11, days: 0 }), "11 мес 0 дн");
});

test("t fills placeholders and falls back to English", () => {
  assert.equal(t("en", "ml", { n: 120 }), "120 ml");
  assert.equal(t("xx", "feeding"), "Feeding");
});
