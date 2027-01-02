import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";
import { sample } from "../products/sampleModel.ts";

const MODEL = "/api/products/images/11111111-2222-3333-4444-555555555555";

const AI_BROADCAST = {
  id: 7,
  title: "겨울 옷",
  companyNickname: "살구",
  status: "LIVE",
  aiHosted: true,
  startedAt: new Date().toISOString(),
  endsAt: null,
  endReason: null,
  recorded: false,
  playbackUrl: null,
  notice: null,
  speechToText: false,
  current: { productId: 4, eventId: 1, offsetMs: 0, endedMs: null },
  sound: { off: false, version: 0, note: null },
  products: [
    {
      id: 4,
      name: "울 코트",
      price: 120000,
      imageUrl: MODEL + "?model=1",
      material: null,
      care: null,
      sizeGuide: null,
      introduced: true,
      options: [{ id: 41, color: "회색", size: "M", stock: 3 }],
    },
  ],
  host: { line: null, sounds: [], replies: [] },
};

test("T-318-12 AI 방송에서 상품 3D를 돌려 보고, 3D를 못 받아도 방송 그림이 나온다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const url = server.resolvedUrls!.local[0];

  const watch = async (served: boolean) => {
    const page = await browser.newPage();
    page.setDefaultTimeout(15_000);
    const errors: string[] = [];
    page.on("pageerror", (error) => errors.push(error.message));
    await page.routeWebSocket("**/ws", () => {});
    await page.route(url + "api/**", (route) => {
      const asked = new URL(route.request().url());
      if (asked.pathname === MODEL && asked.searchParams.get("format")) {
        assert.equal(asked.searchParams.get("broadcastId"), "7");
        return served
          ? route.fulfill({
              contentType: "model/gltf-binary",
              body: Buffer.from(sample()),
            })
          : route.fulfill({ status: 404 });
      }
      if (asked.pathname === MODEL)
        return route.fulfill({ path: "public/demo/desk-keyboard.jpg" });
      if (asked.pathname !== "/api/broadcasts/7") return route.abort();
      return route.fulfill({
        json: { success: true, data: AI_BROADCAST, error: null },
      });
    });
    await page.goto(url + "broadcasts/7");
    return { page, errors };
  };

  const turned = await watch(true);
  await turned.page.getByRole("button", { name: /크게 보기/ }).waitFor();
  assert.deepEqual(turned.errors, []);

  const photo = await watch(false);
  await photo.page.getByRole("button", { name: "울 코트 상품 정보" }).waitFor();
  assert.equal(
    await photo.page.getByRole("button", { name: /크게 보기/ }).count(),
    0,
  );
  assert.deepEqual(photo.errors, []);
  // 그림이 그려지기 전에는 빈 캔버스라 모든 점이 같다.
  const colors = await photo.page
    .getByRole("img", { name: "AI 진행자의 방송 화면" })
    .evaluate((canvas: HTMLCanvasElement) => {
      const { data } = canvas
        .getContext("2d")!
        .getImageData(0, 0, canvas.width, canvas.height);
      const seen = new Set<number>();
      for (let at = 0; at < data.length; at += 4 * 997)
        seen.add((data[at] << 16) | (data[at + 1] << 8) | data[at + 2]);
      return seen.size;
    });
  assert.ok(colors > 20, `진행자와 상품이 그려진다 (색 ${colors}가지)`);
});
