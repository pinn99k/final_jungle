import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-447-1 품절 색을 고르기 전 대안을 안내하고 상품명만 펼친다", async (t) => {
  const server = await createServer({
    cacheDir: "node_modules/.vite-option-advice",
    plugins: [
      {
        name: "option-picker-test",
        enforce: "pre",
        load(id) {
          if (id.endsWith("/src/main.tsx")) return example;
        },
      },
    ],
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({
    viewport: { width: 320, height: 700 },
    hasTouch: true,
  });
  page.setDefaultTimeout(6000);
  const example = `
      import "/src/index.css";
      import {createElement as h, useState} from "react";
      import {createRoot} from "react-dom/client";
      import {MemoryRouter} from "react-router";
      import {OptionPicker} from "/src/products/OptionPicker.tsx";
      import {pickedAtFirst} from "/src/products/optionChoice.ts";
      import {ProductCard} from "/src/products/ProductCard.tsx";
      const options=[{id:1,color:"검정",size:"M",stock:0},{id:2,color:"남색",size:"M",stock:2}];
      function Example(){
        const [picked,onPick]=useState(()=>pickedAtFirst(options));
        return h(MemoryRouter,null,h(OptionPicker,{options,picked,onPick}),
          h(ProductCard,{product:{name:"긴 상품 이름 ".repeat(20),price:1000,imageUrl:"/demo/soap.jpg"},to:"/products/1",onClick:()=>document.body.dataset.open="yes"}));
      }
      createRoot(document.getElementById("root")).render(h(Example));
    `;
  await page.goto(url);
  const black = page.getByRole("radio", { name: /검정/ });
  await black.waitFor();
  assert.ok(await black.isDisabled());
  assert.match(
    await page.getByRole("status").innerText(),
    /검정 M 품절 · 남색/,
  );
  const navy = page.getByRole("radio", { name: "남색" });
  assert.ok(!(await navy.isChecked()));
  await page.getByText("남색", { exact: true }).tap();
  assert.ok(await navy.isChecked());
  assert.equal(await page.getByRole("status").count(), 0);
  const name = page.locator(".product-name");
  const height = () => name.evaluate((el) => el.clientHeight);
  const before = await height();
  await page.getByRole("button", { name: "상품명 펼치기" }).tap();
  assert.ok((await height()) > before);
  await page.getByRole("button", { name: "상품명 접기" }).tap();
  assert.equal(await height(), before);
  assert.equal(await page.locator("body").getAttribute("data-open"), null);
});
