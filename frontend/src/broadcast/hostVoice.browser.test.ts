import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

/** 0.4초마다 커졌다 조용해지는 소리(WAV)를 만든다. 사람의 말처럼 입을 벌리고 다물 곳이 뚜렷하다. */
function beeps(seconds: number) {
  const rate = 24_000,
    count = seconds * rate;
  const file = Buffer.alloc(44 + count * 2);
  file.write("RIFF", 0);
  file.writeUInt32LE(36 + count * 2, 4);
  file.write("WAVEfmt ", 8);
  file.writeUInt32LE(16, 16);
  file.writeUInt16LE(1, 20);
  file.writeUInt16LE(1, 22);
  file.writeUInt32LE(rate, 24);
  file.writeUInt32LE(rate * 2, 28);
  file.writeUInt16LE(2, 32);
  file.writeUInt16LE(16, 34);
  file.write("data", 36);
  file.writeUInt32LE(count * 2, 40);
  for (let i = 0; i < count; i++) {
    const loud = Math.floor(i / rate / 0.4) % 2 === 0;
    file.writeInt16LE(loud ? Math.sin(i * 0.15) * 12_000 : 0, 44 + i * 2);
  }
  return file;
}

test("T-315-13 진짜 브라우저에서 소리와 그린 입의 어긋남이 0.1초를 넘지 않는다", async (t) => {
  const browser = await chromium.launch({
    channel: "chrome",
    args: ["--autoplay-policy=no-user-gesture-required"],
  });
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const page = await browser.newPage();
  await page.route("**/beeps/*", (route) =>
    route.fulfill({ body: beeps(4), contentType: "audio/wav" }),
  );
  await page.route("**/blank", (route) =>
    route.fulfill({ body: "<canvas>", contentType: "text/html" }),
  );
  await page.goto(server.resolvedUrls!.local[0] + "blank");

  const gaps = await page.evaluate(async () => {
    const { createHostVoice } = (await import(
      // @ts-expect-error 브라우저가 개발 서버에서 읽는 주소다
      "/src/broadcast/hostVoice.ts"
    )) as typeof import("./hostVoice");
    const { spring, OPEN } = (await import(
      // @ts-expect-error 브라우저가 개발 서버에서 읽는 주소다
      "/src/broadcast/host/puppet.ts"
    )) as typeof import("./host/puppet");
    const context = new AudioContext();
    // 스피커로 나가는 소리를 엿듣는다.
    const ear = context.createAnalyser();
    ear.fftSize = 256;
    ear.connect(context.destination);
    Object.defineProperty(context, "destination", { value: ear });
    const voice = createHostVoice(context);
    voice.say({
      id: "1",
      text: "아 아 아 아 아",
      sounds: ["/beeps/1", "/beeps/2"].map((url) => ({ url, ms: 4_000 })),
      startsInMs: 500,
      durationMs: 8_000,
      faces: [],
      energy: 1,
      gesture: "idle",
      productId: null,
      replyTo: null,
    });
    const mouth = spring(...OPEN);
    const wave = new Float32Array(ear.fftSize);
    const heard: [number, boolean][] = [];
    const drawn: [number, boolean][] = [];
    const change = (list: [number, boolean][], time: number, on: boolean) => {
      if ((list.at(-1)?.[1] ?? false) !== on) list.push([time, on]);
    };
    await new Promise<void>((resolve) => {
      let before = 0;
      const look = (time: number) => {
        ear.getFloatTimeDomainData(wave);
        const now = voice.now();
        const open = mouth.to(
          Math.min(1, (now?.sounding ? now.level : 0) * 1.25),
          before ? Math.min(0.1, (time - before) / 1000) : 0,
        );
        before = time;
        change(
          heard,
          time,
          wave.some((x) => Math.abs(x) > 0.1),
        );
        change(drawn, time, open > 0.4);
        if (time < start + 9_500) requestAnimationFrame(look);
        else resolve();
      };
      const start = performance.now();
      requestAnimationFrame(look);
    });
    const late = context.outputLatency * 1000;
    return heard.map(([time, on]) => {
      const near = drawn
        .filter((each) => each[1] === on)
        .map((each) => Math.round(each[0] - time - late));
      return near.sort((a, b) => Math.abs(a) - Math.abs(b))[0] ?? Infinity;
    });
  });

  t.diagnostic(`입이 소리보다 늦은 시간(ms): ${gaps.join(", ")}`);
  assert.ok(gaps.length >= 18, `소리가 바뀐 곳 ${gaps.length}`);
  assert.ok(gaps.every((gap) => Math.abs(gap) <= 100));
});
