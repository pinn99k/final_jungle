import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-354-13, T-354-12, T-374-6, T-486-2, T-486-4 비공개 문의와 알림, 음성 초안과 별도 확인을 거친 공식 Q&A를 관리한다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const name = "무선 키보드";
  const question = "건전지도 포함되어 있나요?";
  const reply = "건전지 두 개가 들어 있어요.";
  const createdAt = new Date().toISOString();
  const buyer = { id: 1, nickname: "구매자", role: "BUYER" };
  const seller = { id: 2, nickname: "살구상점", role: "COMPANY" };
  const product = {
    id: 12,
    name,
    price: 24000,
    companyId: 2,
    companyNickname: "살구상점",
    imageUrl: "/demo/desk-keyboard.jpg",
    extraImageUrls: [],
    features: [],
    notices: [],
    description: "",
    soldOut: false,
    origin: null,
    options: [{ id: 5, stock: 2, color: "화이트", size: null }],
    broadcasts: [],
  };
  for (const width of [390, 1440]) {
    const page = await browser.newPage({ viewport: { width, height: 844 } });
    page.setDefaultTimeout(8000);
    const errors: string[] = [];
    page.on("pageerror", (e) => errors.push(e.message));
    await page
      .context()
      .addCookies([{ name: "XSRF-TOKEN", value: "inquiry-test", url }]);
    let member = buyer;
    let sent: Record<string, unknown> | undefined;
    let answered: unknown;
    let recordings = 0;
    let active = true;
    let voiceChecks = 0;
    let liveReply: unknown;
    const suggested = "건전지를 두 개 드립니다.";
    let qa:
      | {
          id: number;
          question: string;
          answer: string;
          updatedAt: string;
          revision: number;
        }
      | undefined;
    const publicQuestion = "기본 구성품이 어떻게 되나요?";
    const publicAnswer = "키보드와 건전지 2개입니다.";
    const editedAnswer = "키보드 한 대와 건전지 두 개가 들어 있어요.";
    const row = {
      id: 9,
      productId: 12,
      productName: name,
      question,
      optionId: 5,
      color: "화이트",
      size: null,
      isPublic: false,
      hidden: false,
      createdAt,
      answer: null as string | null,
      answeredAt: null as string | null,
    };
    const other = {
      ...row,
      id: 10,
      isPublic: true,
      question: "선물 포장도 되나요?",
    };
    await page.route("**/*", (route) => {
      const req = route.request();
      if (!req.url().startsWith(url)) return route.abort();
      const { pathname: path, searchParams } = new URL(req.url());
      if (!path.startsWith("/api/")) return route.continue();
      const ok = (data: unknown) =>
        route.fulfill({ json: { success: true, data, error: null } });
      if (path === "/api/auth/me") return ok(member);
      if (
        path === "/api/notifications/unread-count" ||
        path === "/api/notifications/read"
      )
        return ok({ count: 0 });
      if (path === "/api/notifications")
        return ok({
          notifications: [
            {
              id: 1,
              kind: "PRODUCT_INQUIRY_ANSWERED",
              targetId: 9,
              message: "판매자가 상품 문의에 답했어요.",
              createdAt,
              read: false,
            },
          ],
          nextBefore: null,
        });
      if (path === "/api/cart") return ok({ items: [] });
      if (path === "/api/wishes/ids") return ok({ productIds: [] });
      if (path === "/api/broadcasts/replays") return ok([]);
      if (path === "/api/products/12") return ok(product);
      if (path === "/api/products/12/qas") return ok(qa ? [qa] : []);
      if (path === "/api/seller/inquiries/9/qa") {
        assert.deepEqual(req.postDataJSON(), {
          question: publicQuestion,
          answer: publicAnswer,
          confirmed: true,
        });
        qa = {
          id: 22,
          question: publicQuestion,
          answer: publicAnswer,
          updatedAt: createdAt,
          revision: 1,
        };
        return ok(qa);
      }
      if (path === "/api/seller/products/12/qas/22") {
        if (req.method() === "PUT") {
          assert.deepEqual(req.postDataJSON(), {
            question: publicQuestion,
            answer: editedAnswer,
            confirmed: true,
            revision: 1,
          });
          qa = {
            id: 22,
            question: publicQuestion,
            answer: editedAnswer,
            updatedAt: createdAt,
            revision: 2,
          };
          return ok(qa);
        }
        assert.equal(req.method(), "DELETE");
        assert.equal(searchParams.get("revision"), "2");
        qa = undefined;
        return ok(null);
      }
      if (path === "/api/products/12/inquiries") {
        if (req.method() === "POST") {
          sent = req.postDataJSON();
          return ok({ id: 9 });
        }
        return ok({ items: [{ hidden: true }, other], nextCursor: null });
      }
      if (path === "/api/seller/inquiries/voice") {
        voiceChecks++;
        assert.equal(searchParams.get("inquiryId"), "10");
        return ok({ enabled: active });
      }
      if (path === "/api/seller/inquiries/10/voice") {
        assert.equal(req.headers()["content-type"], "application/octet-stream");
        const size = req.postDataBuffer()?.length ?? 0;
        assert.ok(size > 0 && size <= 960000 && size % 3200 === 0);
        recordings++;
        if (recordings === 1)
          return route.fulfill({
            status: 503,
            json: {
              success: false,
              data: null,
              error: {
                code: "INQUIRY_VOICE_UNAVAILABLE",
                message: "정리에 실패했어요.",
              },
            },
          });
        return ok({ draft: suggested });
      }
      if (
        path === "/api/seller/inquiries" &&
        searchParams.get("broadcastId") === "374"
      )
        return ok({
          items: liveReply
            ? []
            : [
                {
                  ...other,
                  question: "건전지는 몇 개 주시나요?",
                  source: "LIVE_CHAT",
                  broadcastId: 374,
                },
              ],
          nextCursor: null,
        });
      if (path === "/api/seller/inquiries")
        return ok({
          items:
            (searchParams.get("answered") === "true") === !!answered
              ? [row, other]
              : [],
          nextCursor: null,
        });
      if (path === "/api/seller/inquiries/answers") {
        if (req.postDataJSON().inquiryIds[0] === 10) {
          liveReply = req.postDataJSON();
          return ok(null);
        }
        answered = req.postDataJSON();
        row.answer = reply;
        row.answeredAt = createdAt;
        return ok(null);
      }
      if (path === "/api/inquiries/9") return ok(row);
      if (path === "/api/inquiries")
        return ok({ items: [row], nextCursor: null });
      return route.abort();
    });
    const button = (name: string) =>
      page.getByRole("button", { name, exact: true });
    const fits = async () =>
      assert.ok(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= innerWidth,
        ),
      );
    await page.goto(url + "products/12");
    const tab = (name: string) => page.getByRole("tab", { name, exact: true });
    assert.equal(await tab("상품 정보").getAttribute("aria-selected"), "true");
    await tab("구매자 후기").click();
    await page.getByText("후기 기능을 준비하고 있어요.").waitFor();
    await fits();
    await tab("구매자 후기").press("ArrowRight");
    assert.equal(await tab("문의").getAttribute("aria-selected"), "true");
    await page.getByText("비공개 문의입니다.", { exact: true }).waitFor();
    assert.equal(await page.getByText(question).count(), 0);
    await button("판매자에게 문의하기").click();
    await page.getByLabel("상품 옵션").selectOption("5");
    await page.getByLabel("문의 내용", { exact: true }).fill(question);
    assert.ok(
      await page
        .getByRole("radio", { name: "비공개", exact: true })
        .isChecked(),
    );
    await page
      .getByText("공개", { exact: true })
      .filter({ has: page.locator("input") })
      .click();
    await button("공개로 보내기").waitFor();
    await page
      .getByText("비공개", { exact: true })
      .filter({ has: page.locator("input") })
      .click();
    await fits();
    await button("비공개로 보내기").click();
    await page.getByText(/비공개 문의를 보냈어요/).waitFor();
    assert.ok(sent?.requestId);
    assert.deepEqual(sent, {
      requestId: sent.requestId,
      optionId: 5,
      question,
      isPublic: false,
    });
    member = seller;
    // 실제 장치 대신 무음 스트림으로 마이크 거부와 녹음, 실제 오디오 처리기를 확인한다.
    await page.addInitScript(() => {
      let denied = true;
      navigator.mediaDevices.getUserMedia = async () => {
        if (denied) {
          denied = false;
          throw new DOMException("denied", "NotAllowedError");
        }
        const audio = new AudioContext({ sampleRate: 16000 });
        await audio.resume();
        const { stream } = audio.createMediaStreamDestination();
        const track = stream.getAudioTracks()[0];
        const stop = track.stop.bind(track);
        track.stop = () => {
          stop();
          void audio.close();
        };
        return stream;
      };
    });
    await page.goto(url + "seller/inquiries?broadcastId=374");
    await page.getByRole("heading", { name: "라이브 Q&A" }).waitFor();
    await page.getByText("채팅 질문").waitFor();
    assert.equal(await page.getByText(question).count(), 0);
    await fits();
    await button("건전지는 몇 개 주시나요? 답변하기").click();
    assert.equal(await page.getByRole("checkbox").count(), 0);
    const input = page.getByLabel("판매자 답변", { exact: true });
    await input.fill("제가 쓰던 문장");
    const voice = button("음성 답변");
    const start = button("녹음 시작");
    assert.ok(await button("답변 완료").isHidden());
    await voice.click();
    await start.click();
    await page.getByText(/마이크 권한을 확인하거나/).waitFor();
    await start.click();
    await button("녹음 마치기").waitFor();
    await button("녹음 취소").click();
    assert.equal(recordings, 0);
    assert.equal(await input.inputValue(), "제가 쓰던 문장");
    for (const attempt of [1, 2]) {
      if (attempt === 1) await voice.click();
      await start.click();
      await page.getByText(/녹음 중 · [1-9]/).waitFor();
      await button("녹음 마치기").click();
      await button("AI로 정리하기").click();
      if (attempt === 1) await page.getByText("정리에 실패했어요.").waitFor();
      else await page.getByText(suggested).waitFor();
      assert.equal(await input.inputValue(), "제가 쓰던 문장");
      assert.equal(answered, undefined);
      assert.equal(liveReply, undefined);
    }
    await fits();
    await button("작성한 글을 초안으로 교체").click();
    assert.equal(await input.inputValue(), suggested);
    await input.fill(reply);
    await fits();
    await button("답변 보내기").click();
    await page.getByText("답변을 보냈어요.").waitFor();
    assert.deepEqual(liveReply, { inquiryIds: [10], answer: reply });
    assert.equal(qa, undefined);
    await button("목록으로").click();
    await page.getByRole("link", { name: "모든 상품 문의 보기" }).click();
    const before = voiceChecks;
    await button(question + " 답변하기").click();
    assert.equal(await voice.count(), 0);
    assert.equal(await page.getByRole("checkbox").count(), 0);
    await input.fill(reply);
    assert.equal(voiceChecks, before);
    await button("답변 보내기").click();
    await page.getByText("답변을 보냈어요.").waitFor();
    assert.deepEqual(answered, { inquiryIds: [9], answer: reply });
    assert.equal(qa, undefined);
    await button("공식 Q&A에 등록").click();
    assert.equal(await page.getByLabel("공개할 질문").inputValue(), "");
    await button("취소").click();
    assert.equal(qa, undefined);
    await button("답변 완료").click();
    await page.getByText(question, { exact: true }).click();
    await button("공식 Q&A에 등록").click();
    const q = page.getByLabel("공개할 질문");
    const a = page.getByLabel("공개할 답변");
    const confirm = page.getByRole("checkbox", { name: /개인정보를 제외하고/ });
    assert.equal(await q.inputValue(), "");
    assert.equal(await a.inputValue(), "");
    await q.fill(publicQuestion);
    await a.fill(publicAnswer);
    assert.ok(await button("답변 대기").isHidden());
    await page.getByText(question, { exact: true }).click();
    await button("답변 대기").waitFor();
    await page.getByText(question, { exact: true }).click();
    assert.equal(await q.inputValue(), publicQuestion);
    assert.equal(await a.inputValue(), publicAnswer);
    assert.ok(await button("공식 Q&A로 공개하기").isDisabled());
    await confirm.check();
    await fits();
    await button("공식 Q&A로 공개하기").click();
    await page.getByText("공식 Q&A에 등록했어요.").waitFor();
    await page.getByRole("link", { name: "상품에서 관리하기" }).click();
    const posted = page.getByText(publicQuestion, { exact: true });
    await posted.click();
    await page.getByText(publicAnswer, { exact: true }).waitFor();
    await page
      .locator("#official-qa")
      .getByRole("button", { name: "수정", exact: true })
      .click();
    await confirm.check();
    await a.fill(editedAnswer);
    assert.ok(await button("수정하기").isDisabled());
    await confirm.check();
    await button("수정하기").click();
    await page.getByText(editedAnswer, { exact: true }).waitFor();
    await fits();
    page.once("dialog", (dialog) => dialog.accept());
    await page
      .locator("#official-qa")
      .getByRole("button", { name: "삭제", exact: true })
      .click();
    await posted.waitFor({ state: "detached" });
    assert.equal(qa, undefined);
    member = buyer;
    await page.goto(url + "notifications");
    await page.getByText("판매자가 상품 문의에 답했어요.").click();
    await page.getByText(reply).waitFor();
    assert.match(page.url(), /inquiries\/9$/);
    await fits();
    await page.evaluate(() =>
      window.dispatchEvent(
        new StorageEvent("storage", { key: "tcomuse-auth-changed" }),
      ),
    );
    await page.getByText(reply).waitFor({ state: "detached" });
    if (width === 390) {
      member = seller;
      let waiting: (typeof other & {
        source?: string;
        broadcastId?: number;
      })[] = [other, { ...other, id: 11, question: "선물 포장도 되나요" }];
      const attempts: number[][] = [];
      let swapAfterPost = false;
      let delivered = false;
      const switched = () => ({
        "Set-Cookie": "XSRF-TOKEN=" + crypto.randomUUID() + "; Path=/",
      });
      await page.route(/\/api\/seller\/inquiries(?:\?|\/|$)/, (route) => {
        const req = route.request();
        const path = new URL(req.url()).pathname;
        if (path === "/api/seller/inquiries")
          return route.fulfill({
            json: { success: true, data: { items: waiting, nextCursor: null } },
          });
        if (path === "/api/seller/inquiries/answers") {
          attempts.push(req.postDataJSON().inquiryIds);
          waiting = attempts.length === 1 ? [other] : [];
          return route.fulfill({
            status: waiting.length ? 409 : 404,
            json: {
              success: false,
              error: {
                code: waiting.length ? "INVALID_STATE" : "NOT_FOUND",
                message: "다른 창에서 답변했어요.",
              },
            },
          });
        }
        if (
          path === "/api/seller/inquiries/voice" &&
          delivered &&
          swapAfterPost
        )
          return route.fulfill({
            headers: switched(),
            json: { success: true, data: { enabled: true } },
          });
        if (path === "/api/seller/inquiries/10/voice") {
          delivered = true;
          return route.fulfill({
            headers: swapAfterPost ? {} : switched(),
            json: {
              success: true,
              data: { draft: "다른 계정에 보이면 안 되는 초안" },
            },
          });
        }
        return route.fallback();
      });
      await page.goto(url + "seller/inquiries");
      await button(other.question + " 답변하기").click();
      assert.equal(await voice.count(), 0);
      assert.equal(await page.getByRole("checkbox").count(), 0);
      await page.getByText(/함께 답할 문의 1건/).click();
      await page.getByRole("checkbox").check();
      await page.getByText(/함께 답할 문의 1건/).click();
      await page.getByText("1건 선택").waitFor();
      const groupReply = "포장해 드려요.";
      await input.fill(groupReply);
      await button("2건에 답변 보내기").click();
      const reset = button("선택 초기화하고 다시 확인");
      await reset.waitFor();
      assert.ok(await button("답변 보내기").isDisabled());
      assert.equal(await input.inputValue(), groupReply);
      assert.equal(await page.getByRole("checkbox").count(), 0);
      await reset.click();
      await button("답변 보내기").click();
      await button("대기 목록으로 돌아가기").waitFor();
      assert.equal(
        await page.getByLabel("작성하던 답변").inputValue(),
        groupReply,
      );
      assert.deepEqual(attempts, [[10, 11], [10]]);
      waiting = [{ ...other, source: "LIVE_AI", broadcastId: 374 }];
      await page.reload();
      await button(other.question + " 답변하기").click();
      await voice.click();
      await start.click();
      await page.getByText(/마이크 권한을 확인하거나/).waitFor();
      await start.click();
      await page.getByText(/녹음 중 · [1-9]/).waitFor();
      await input.fill(groupReply);
      active = false;
      await button("녹음 마치기").waitFor({
        state: "detached",
        timeout: 12000,
      });
      assert.equal(await voice.count(), 0);
      assert.equal(await input.inputValue(), groupReply);
      assert.ok(await button("답변 보내기").isEnabled());
      assert.equal(recordings, 2);
      active = true;
      for (const after of [false, true]) {
        delivered = false;
        swapAfterPost = after;
        await page.reload();
        await button(other.question + " 답변하기").click();
        await voice.click();
        await start.click();
        await page.getByText(/마이크 권한을 확인하거나/).waitFor();
        await start.click();
        await page.getByText(/녹음 중 · [1-9]/).waitFor();
        await button("녹음 마치기").click();
        const leaked = await page.evaluateHandle(() => {
          const seen: boolean[] = [];
          new MutationObserver(() => {
            if (
              document.body.textContent?.includes(
                "다른 계정에 보이면 안 되는 초안",
              )
            )
              seen.push(true);
          }).observe(document.body, {
            childList: true,
            subtree: true,
            characterData: true,
          });
          return seen;
        });
        await button("AI로 정리하기").click();
        await page
          .getByText(/로그인 정보가 바뀌었어요/)
          .first()
          .waitFor();
        assert.deepEqual(await leaked.jsonValue(), []);
      }
    }
    assert.deepEqual(errors, []);
    await page.close();
  }
});
