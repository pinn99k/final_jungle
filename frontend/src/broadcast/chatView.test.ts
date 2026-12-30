import assert from "node:assert/strict";
import { after, test } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h } from "react";
import { createPortal } from "react-dom";
import { createRoot } from "react-dom/client";
import { CHAT_OVERLAY_KEY } from "./chatPreferences.ts";
import { useChatOverlay } from "./useChatOverlay.ts";
import { useChatScroll } from "./useChatScroll.ts";

const { window } = new JSDOM("<main></main><aside></aside>", {
  url: "http://localhost/",
});
const { document, localStorage } = window;
const root = createRoot(document.querySelector("main")!);

Object.assign(globalThis, {
  window,
  document,
  localStorage,
  IS_REACT_ACT_ENVIRONMENT: true,
  matchMedia: () => ({
    matches: true,
    addEventListener() {},
    removeEventListener() {},
  }),
  ResizeObserver: class {
    callback: () => void;
    constructor(callback: () => void) {
      this.callback = callback;
    }
    observe() {
      this.callback();
    }
    disconnect() {}
  },
});
after(async () => {
  await act(() => root.unmount());
  window.close();
});

test("T-350-5 채팅 설정을 한 번에 바꾸면 모든 변경이 화면과 저장소에 남는다", async () => {
  function Settings() {
    const { settings, change } = useChatOverlay("(min-width: 56rem)");
    return h(
      "button",
      {
        onClick() {
          change({ enabled: true });
          change({ side: "right" });
          change({ size: "large" });
          change({ opacity: 0 });
        },
      },
      JSON.stringify(settings),
    );
  }
  await act(() => root.render(h(Settings)));
  const button = document.querySelector("button")!;
  assert.equal(localStorage.getItem(CHAT_OVERLAY_KEY), null);
  await act(() => button.click());
  const expected = { enabled: true, side: "right", size: "large", opacity: 0 };
  assert.deepEqual(JSON.parse(button.textContent!), expected);
  assert.deepEqual(
    JSON.parse(localStorage.getItem(CHAT_OVERLAY_KEY)!),
    expected,
  );
});

test("T-350-5 지난 글을 읽다가 영상 위로 옮겨도 같은 글이 같은 위치에 남는다", async () => {
  const ids = Array.from({ length: 50 }, (_, i) => i + 1);
  const video = document.querySelector("aside")!;
  function Chat({ overlay }: { overlay: boolean }) {
    const { list, onScroll } = useChatScroll<HTMLUListElement>({
      messages: ids,
      overlay: overlay ? video : null,
      threshold: 48,
    });
    const rows = h(
      "ul",
      { ref: list, onScroll },
      ids.map((id) => h("li", { key: id, "data-chat-id": id }, id)),
    );
    return overlay ? createPortal(rows, video) : rows;
  }
  // jsdom에는 배치 계산이 없다. 패널은 한 줄 40px, 화면 채팅은 24px로 가정한다.
  const rowHeight = (el: Element) => (video.contains(el) ? 24 : 40);
  Object.defineProperties(window.HTMLUListElement.prototype, {
    clientHeight: { get: () => 200 },
    scrollHeight: {
      get() {
        return ids.length * rowHeight(this);
      },
    },
  });
  window.HTMLLIElement.prototype.getBoundingClientRect = function () {
    const height = rowHeight(this);
    const top =
      (Number(this.dataset.chatId) - 1) * height -
      this.parentElement!.scrollTop;
    return new window.DOMRect(0, top, 200, height);
  };
  await act(() => root.render(h(Chat, { overlay: false })));
  const panel = document.querySelector("main ul")!;
  panel.scrollTop = 20 * 40 + 10;
  await act(() => {
    panel.dispatchEvent(new window.Event("scroll"));
  });
  await act(() => root.render(h(Chat, { overlay: true })));
  assert.equal(video.querySelector("ul")!.scrollTop, 20 * 24 + 10);
  await act(() => root.render(h(Chat, { overlay: false })));
  assert.equal(document.querySelector("main ul")!.scrollTop, 20 * 40 + 10);
});
