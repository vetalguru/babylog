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
      await page.screenshot({ path: shot(`${info.project.name}-${size}-signin`) });
    });

    for (const look of [
      { name: "light", theme: "light", red: false },
      { name: "dark", theme: "dark", red: false },
      { name: "red", theme: "dark", red: true },
    ]) {
      test(`dashboard, ${look.name}`, async ({ page }, info) => {
        const errors = await open(page, { theme: look.theme, red: look.red });
        expect(await page.locator("body").getAttribute("data-look")).toBe(look.name);
        expect((await overflow(page)).x).toBeLessThanOrEqual(0);
        for (const card of await page.locator(".card").all()) {
          const box = await card.boundingBox();
          expect(box.x).toBeGreaterThanOrEqual(0);
          expect(box.x + box.width).toBeLessThanOrEqual(viewport.width + 0.5);
        }
        await page.screenshot({ path: shot(`${info.project.name}-${size}-${look.name}`), fullPage: true });
        expect(errors).toEqual([]);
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
      await page.screenshot({ path: shot(`${info.project.name}-${size}-panel`) });
      expect(errors).toEqual([]);
    });
  });
}

test("cards read the seeded day exactly", async ({ page }) => {
  await open(page, { theme: "light", lang: "en" });
  const card = (t) => page.locator(`.card[data-type="${t}"]`);
  await expect(card("feeding").locator(".big")).toHaveText("2 h 50 min ago");
  await expect(card("sleep").locator(".big")).toHaveText("1 h 00 min ago");
  await expect(card("diaper").locator(".big")).toHaveText("40 min ago");
  await expect(card("diaper").locator(".detail")).toHaveText(/^Wet and dirty · \d\d:\d\d$/);
  await expect(card("walk").locator(".big")).toHaveText("25 min");
  await expect(card("walk")).toHaveClass(/running/);
  await expect(page.locator(".events li")).toHaveCount(7);
});

test("Ukrainian and Russian", async ({ page }) => {
  await open(page, { lang: "uk" });
  await expect(page.locator('.card[data-type="feeding"] .big')).toHaveText("2 год 50 хв тому");
  await page.evaluate(() => {
    const s = JSON.parse(localStorage.getItem("babylog.web"));
    localStorage.setItem("babylog.web", JSON.stringify({ ...s, lang: "ru" }));
  });
  await page.reload();
  await expect(page.locator('.card[data-type="feeding"] .big')).toHaveText("2 ч 50 мин назад");
});

test("red night mode keeps every colour red", async ({ page }) => {
  await open(page, { theme: "dark", red: true });
  const colours = await page.evaluate(() => {
    const out = [];
    for (const el of document.querySelectorAll("body, body *")) {
      const cs = getComputedStyle(el);
      for (const c of [cs.color, cs.backgroundColor, cs.borderTopColor]) out.push(c);
    }
    return out;
  });
  const bad = [...new Set(colours)].filter((c) => {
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
