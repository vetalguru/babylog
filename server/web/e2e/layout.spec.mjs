// The dashboard fits every window from a phone to a desktop, and the wall
// panel fits one screen without scrolling. Screenshots go to shots/ for
// review; the checks below fail the job.
import { test, expect } from "@playwright/test";
import { readFileSync, mkdirSync } from "node:fs";

const seed = JSON.parse(readFileSync(new URL("./seed.json", import.meta.url)));
mkdirSync(new URL("./shots/", import.meta.url), { recursive: true });
const shot = (name) => new URL(`./shots/${name}.png`, import.meta.url).pathname;

const SIZES = {
  phone: { width: 390, height: 844 },
  "ipad-portrait": { width: 768, height: 1024 },
  "ipad-landscape": { width: 1024, height: 768 },
  desktop: { width: 1440, height: 900 },
};

/** Opens the dashboard signed in, with the clock fixed at the seed's time. */
async function open(page, settings = {}) {
  const errors = [];
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()); });
  page.on("pageerror", (e) => errors.push(String(e)));
  await page.clock.setFixedTime(seed.now + 30_000);
  await page.addInitScript(([s]) => localStorage.setItem("babylog.web", JSON.stringify(s)),
    [{ token: seed.token, user: seed.user, ...settings }]);
  await page.goto("/");
  await expect(page.locator(".card")).toHaveCount(4);
  await expect(page.locator(".status")).not.toHaveText("…");
  return errors;
}

async function overflow(page) {
  return page.evaluate(() => ({
    x: document.documentElement.scrollWidth - window.innerWidth,
    y: document.documentElement.scrollHeight - window.innerHeight,
  }));
}

for (const [size, viewport] of Object.entries(SIZES)) {
  test.describe(size, () => {
    test.use({ viewport });

    test("sign-in fits", async ({ page }, info) => {
      await page.goto("/");
      await expect(page.getByRole("button", { name: "Sign in" })).toBeVisible();
      expect((await overflow(page)).x).toBeLessThanOrEqual(0);
      await page.screenshot({ path: shot(`${info.project.name}-${size}-signin`), caret: "initial" });
    });

    for (const look of [
      { name: "light", theme: "light", red: false },
      { name: "dark", theme: "dark", red: false },
      { name: "red", theme: "dark", red: true },
    ]) {
      test(`dashboard, ${look.name}`, async ({ page }, info) => {
        const errors = await open(page, { theme: look.theme, red: look.red });
        expect(await page.locator("html").getAttribute("data-look")).toBe(look.name);
        expect((await overflow(page)).x).toBeLessThanOrEqual(0);
        for (const card of await page.locator(".card").all()) {
          const box = await card.boundingBox();
          expect(box.x).toBeGreaterThanOrEqual(0);
          expect(box.x + box.width).toBeLessThanOrEqual(viewport.width + 0.5);
        }
        expect(errors).toEqual([]);
        await page.screenshot({ path: shot(`${info.project.name}-${size}-${look.name}`), fullPage: true, caret: "initial" });
      });
    }

    test("wall panel fits one screen", async ({ page }, info) => {
      const errors = await open(page, { theme: "dark", panel: true });
      const o = await overflow(page);
      expect(o.x).toBeLessThanOrEqual(0);
      expect(o.y).toBeLessThanOrEqual(0);
      for (const sel of [".card", ".day"]) {
        for (const el of await page.locator(sel).all()) {
          const box = await el.boundingBox();
          expect(box.y).toBeGreaterThanOrEqual(0);
          expect(box.y + box.height).toBeLessThanOrEqual(viewport.height + 0.5);
          expect(box.x + box.width).toBeLessThanOrEqual(viewport.width + 0.5);
        }
      }
      await expect(page.locator(".list")).toBeHidden();
      expect(errors).toEqual([]);
      await page.screenshot({ path: shot(`${info.project.name}-${size}-panel`), caret: "initial" });
    });
  });
}

test("growth shows the latest measurement and a weight line", async ({ page }) => {
  const errors = await open(page, { theme: "light", lang: "en" });
  const values = page.locator(".growth .tile .value");
  await expect(values).toHaveText(["3450 g", "52.5 cm", "35.0 cm"]);
  await expect(page.locator(".growth .spark polyline")).toHaveAttribute("points", /^0\.0,30\.0 100\.0,0\.0$/);
  expect(errors).toEqual([]);
});

test("a problem photo shows on its record and opens large", async ({ page }) => {
  const errors = await open(page, { theme: "light", lang: "en" });
  const thumb = page.locator(".events .photo.problem img");
  await expect(thumb).toHaveCount(1);
  // The thumbnail loads lazily: WebKit waits until it's near the screen.
  await thumb.scrollIntoViewIfNeeded();
  await expect.poll(() => thumb.evaluate((img) => img.naturalWidth)).toBe(8);
  await page.locator(".events .photo.problem").click();
  await expect(page.locator(".viewer p")).toHaveText("Problem: Red cheeks");
  await page.keyboard.press("Escape");
  await expect(page.locator(".viewer")).toHaveCount(0);
  expect(errors).toEqual([]);
});

test("the wall panel leaves growth and vaccinations out", async ({ page }) => {
  await open(page, { theme: "light", lang: "en", panel: true });
  await expect(page.locator(".growth")).toHaveCount(0);
  await expect(page.locator(".vaccines")).toHaveCount(0);
  await expect(page.locator(".week")).toHaveCount(0);
});

test("the last seven days show a column a day, today last", async ({ page }) => {
  const errors = await open(page, { theme: "light", lang: "en" });
  await expect(page.locator(".week:not(.weeks) .wcol")).toHaveCount(7);
  const today = await page.evaluate(() => new Intl.DateTimeFormat("en-GB", { weekday: "short" }).format(Date.now()));
  await expect(page.locator(".week:not(.weeks) .wday").last()).toHaveText(today);
  await expect(page.locator(".week:not(.weeks) .wsleep").last()).toHaveText(/^\d+\.\d h$/);
  expect(errors).toEqual([]);
});

test("the chart shows eight weeks by default, this week last", async ({ page }) => {
  const errors = await open(page, { theme: "light", lang: "en" });
  await expect(page.locator(".weeks h2")).toHaveText("Sleep and feedings");
  await expect(page.locator(".weeks .chip.on")).toHaveText("8 weeks");
  await expect(page.locator(".weeks .wcol")).toHaveCount(8);
  await expect(page.locator(".weeks .wsleep").last()).toHaveText(/^\d+\.\d h$/);
  await expect(page.locator(".weeks .wfeed").last()).toHaveText(/^\d+\.\d$/);
  expect(errors).toEqual([]);
});

test("the chart's period is picked by a chip and saved", async ({ page }) => {
  const errors = await open(page, { theme: "light", lang: "en" });
  await page.locator('.weeks .chip[data-period="WEEK"]').click();
  await expect(page.locator(".weeks .wcol")).toHaveCount(7);
  await expect(page.locator('.weeks .chip[data-period="WEEK"]')).toHaveAttribute("aria-pressed", "true");
  await page.locator('.weeks .chip[data-period="YEAR"]').click();
  await expect(page.locator(".weeks .wcol")).toHaveCount(13);
  // The whole history starts at the birth date: a week or more a row, 13 at most.
  await page.locator('.weeks .chip[data-period="ALL"]').click();
  const rows = await page.locator(".weeks .wcol").count();
  expect(rows).toBeGreaterThan(1);
  expect(rows).toBeLessThanOrEqual(13);
  const saved = await page.evaluate(() => JSON.parse(localStorage.getItem("babylog.web")).period);
  expect(saved).toBe("ALL");
  expect(errors).toEqual([]);
});

test("a year of columns still fits a phone", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await open(page, { theme: "light", lang: "en", period: "YEAR" });
  await expect(page.locator(".weeks .wcol")).toHaveCount(13);
  expect((await overflow(page)).x).toBeLessThanOrEqual(0);
  for (const col of await page.locator(".weeks .wcol").all()) {
    const box = await col.boundingBox();
    expect(box.width).toBeGreaterThan(10);
  }
});

test("settings download the records as CSV", async ({ page }) => {
  const errors = await open(page, { theme: "light", lang: "en" });
  await page.getByRole("button", { name: "Settings" }).click();
  const [download] = await Promise.all([
    page.waitForEvent("download"),
    page.getByRole("button", { name: "Download records (CSV)" }).click(),
  ]);
  expect(download.suggestedFilename()).toMatch(/^babylog-Sofiia-\d{4}-\d{2}-\d{2}\.csv$/);
  const text = readFileSync(await download.path(), "utf8").replace(/^\uFEFF/, "");
  const lines = text.trimEnd().split("\r\n");
  expect(lines[0]).toBe("started,ended,minutes,type,kind,side,amount_ml,food,wet,dirty,color,temperature_c,weight_g,length_mm,head_mm,name,dose,amount,note");
  expect(lines.length).toBe(seed.events.length + 1);
  expect(lines.some((l) => l.includes(",vaccine,") && l.includes("Hexaxim"))).toBe(true);
  expect(errors).toEqual([]);
});

test("vaccinations list every one given", async ({ page }) => {
  await open(page, { theme: "light", lang: "en" });
  await expect(page.locator(".vaccines h2")).toHaveText("Vaccinations");
  await expect(page.locator(".vaccines .what")).toHaveText(["Hexaxim, dose 1"]);
});

test("cards read the seeded day exactly", async ({ page }) => {
  await open(page, { theme: "light", lang: "en" });
  const card = (t) => page.locator(`.card[data-type="${t}"]`);
  await expect(card("feeding").locator(".big")).toHaveText("2 h 50 min ago");
  await expect(card("feeding").locator(".badge.next")).toHaveText("next: right");
  await expect(card("sleep").locator(".big")).toHaveText("1 h 00 min ago");
  await expect(card("diaper").locator(".big")).toHaveText("40 min ago");
  await expect(card("diaper").locator(".detail")).toHaveText(/^Wet and dirty, green · \d\d:\d\d$/);
  await expect(card("walk").locator(".big")).toHaveText("25 min");
  await expect(card("walk")).toHaveClass(/running/);
  // The list holds today's records (Kyiv time): how many of the seeded ones
  // fall on today depends on when CI runs.
  const day = await page.evaluate(() => {
    const d = new Date();
    return { start: new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime(),
      end: new Date(d.getFullYear(), d.getMonth(), d.getDate() + 1).getTime() };
  });
  const today = seed.events.filter((e) => e.started_at < day.end &&
    (e.ended_at == null || e.ended_at > day.start || (e.ended_at === e.started_at && e.started_at >= day.start)));
  expect(today.length).toBeGreaterThan(0);
  await expect(page.locator(".list .events li")).toHaveCount(today.length);
});

for (const [lang, text] of [["uk", "2 год 50 хв тому"], ["ru", "2 ч 50 мин назад"]]) {
  test(`in ${lang}`, async ({ page }) => {
    await open(page, { lang });
    await expect(page.locator('.card[data-type="feeding"] .big')).toHaveText(text);
    await expect(page.locator("html")).toHaveAttribute("lang", lang);
  });
}

test("the look is set before the app runs: no light flash at night", async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem("babylog.web", JSON.stringify({ theme: "dark", red: true })));
  await page.route("**/js/app.js", (r) => r.fulfill({ contentType: "text/javascript", body: "" })); // only look.js runs
  await page.goto("/", { waitUntil: "domcontentloaded" });
  await expect(page.locator("html")).toHaveAttribute("data-look", "red");
  expect(await page.evaluate(() => getComputedStyle(document.body).backgroundColor)).toBe("rgb(0, 0, 0)");
});

test("each kind of record has the app's colour, its card tinted with it", async ({ page }) => {
  const errors = await open(page, { theme: "light", lang: "en" });
  const look = await page.evaluate(() => {
    const out = {};
    for (const t of ["feeding", "sleep", "diaper", "walk"]) {
      const card = document.querySelector(`.card[data-type="${t}"]`);
      out[t] = { dot: getComputedStyle(card.querySelector(".dot")).backgroundColor, card: getComputedStyle(card).backgroundColor };
    }
    out.body = getComputedStyle(document.body).backgroundColor;
    return out;
  });
  expect(look.feeding.dot).toBe("rgb(255, 122, 107)");
  expect(look.sleep.dot).toBe("rgb(108, 99, 255)");
  expect(look.diaper.dot).toBe("rgb(255, 185, 56)");
  expect(look.walk.dot).toBe("rgb(43, 182, 115)");
  expect(look.body).toBe("rgb(247, 245, 255)");
  // Four different tints, none of them plain white.
  const tints = ["feeding", "sleep", "diaper", "walk"].map((t) => look[t].card);
  expect(new Set(tints).size).toBe(4);
  expect(tints).not.toContain("rgb(255, 255, 255)");
  expect(errors).toEqual([]);
});

test("red night mode keeps every colour red", async ({ page }) => {
  await open(page, { theme: "dark", red: true });
  const colours = await page.evaluate(() => {
    const out = [];
    for (const el of document.querySelectorAll("body, body *")) {
      const cs = getComputedStyle(el);
      for (const c of [cs.color, cs.backgroundColor, cs.borderTopColor]) out.push(`${el.tagName}.${el.className} ${c}`);
    }
    return out;
  });
  const bad = [...new Set(colours)].filter((entry) => {
    const c = entry.slice(entry.indexOf(" ") + 1);
    const m = /rgba?\((\d+), (\d+), (\d+)(?:, ([\d.]+))?\)/.exec(c);
    if (!m || m[4] === "0") return false;
    const [r, g, b] = [+m[1], +m[2], +m[3]];
    return g > r / 2 || b > r / 2;
  });
  expect(bad).toEqual([]);
});

test("sign in with the form", async ({ page }) => {
  await page.goto("/");
  await page.getByLabel("Login").fill("web");
  await page.getByLabel("Password").fill("wrong-password");
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.getByRole("alert")).toHaveText("Wrong login or password.");
  await page.getByLabel("Password").fill("web-pass-1");
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.locator(".card")).toHaveCount(4);
});

test("with two children a list picks whose records show, and the pick is kept", async ({ page }) => {
  // A second child (no records yet) added to the server's first answer.
  const other = { id: "22222222-2222-4222-8222-222222222222", name: "Andrii", birth_date: "2026-11-01",
    device_id: "seed-phone", updated_at: seed.now, deleted: false };
  await page.route("**/api/v1/sync", async (route) => {
    const res = await route.fetch();
    const body = await res.json();
    if (body.children.length) body.children.push(other);
    await route.fulfill({ response: res, json: body });
  });
  const errors = await open(page, { theme: "light", lang: "en", childId: "11111111-1111-4111-8111-111111111111" });
  const pick = page.locator("select.child");
  await expect(pick.locator("option")).toHaveText(["Andrii", "Sofiia"]);
  await expect(pick).toHaveValue("11111111-1111-4111-8111-111111111111");
  await expect(page.locator('.card[data-type="feeding"] .big')).toHaveText("2 h 50 min ago");
  await pick.selectOption(other.id);
  await expect(page.locator('.card[data-type="feeding"] .big')).toHaveText("not yet");
  await expect(page.locator(".list .events li")).toHaveCount(0);
  await expect(page.locator(".list .empty")).toHaveText("Nothing recorded today yet.");
  const saved = await page.evaluate(() => JSON.parse(localStorage.getItem("babylog.web")).childId);
  expect(saved).toBe(other.id);
  expect(errors).toEqual([]);
});
