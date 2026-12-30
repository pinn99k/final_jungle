import { useLayoutEffect, useRef } from "react";

type Anchor = { id: string; offset: number };

/** 목록이 다시 생기거나 줄바꿈이 달라져도 같은 글을 이어 읽는다. */
function readAnchor(box: HTMLElement): Anchor | null {
  const top = box.getBoundingClientRect().top;
  const rows = box.getElementsByTagName("li");
  // 스크롤할 때마다 지난 글의 위치를 전부 읽지 않는다.
  let lo = 0,
    hi = rows.length;
  while (lo < hi) {
    const mid = (lo + hi) >>> 1;
    if (rows[mid].getBoundingClientRect().bottom <= top) lo = mid + 1;
    else hi = mid;
  }
  const row = rows[lo];
  if (!row?.dataset.chatId) return null;
  return {
    id: row.dataset.chatId,
    offset: row.getBoundingClientRect().top - top,
  };
}

function restore(box: HTMLElement, anchor: Anchor | null) {
  if (!box.clientHeight) return;
  if (!anchor) {
    box.scrollTop = box.scrollHeight;
    return;
  }
  const row = box.querySelector<HTMLElement>(`[data-chat-id="${anchor.id}"]`);
  if (!row) {
    // 받은 글이 보관 한도를 넘으면 남은 가장 오래된 글부터 보인다.
    box.scrollTop = 0;
    return;
  }
  const rect = row.getBoundingClientRect();
  const offset = rect.top - box.getBoundingClientRect().top;
  const target = anchor.offset <= -rect.height ? 0 : anchor.offset;
  if (Math.abs(offset - target) > 0.5) box.scrollTop += offset - target;
}

export function useChatScroll<T extends HTMLElement>({
  messages,
  overlay,
  size,
  threshold,
  onFollowChange,
}: {
  messages: readonly unknown[];
  overlay?: HTMLElement | null;
  size?: string;
  threshold: number;
  onFollowChange?: (following: boolean) => void;
}) {
  const list = useRef<T>(null);
  const anchor = useRef<Anchor | null>(null);
  const viewport = useRef({ width: 0, height: 0 });

  useLayoutEffect(() => {
    const box = list.current;
    if (box) restore(box, anchor.current);
  }, [messages, overlay, size]);

  useLayoutEffect(() => {
    const box = list.current;
    if (!box) return;
    const observer = new ResizeObserver(() => {
      viewport.current = { width: box.clientWidth, height: box.clientHeight };
      restore(box, anchor.current);
    });
    observer.observe(box);
    return () => observer.disconnect();
  }, [overlay]);

  function onScroll() {
    const box = list.current;
    // 창이나 키보드 크기가 바뀌어 생긴 스크롤은 읽는 위치를 덮어쓰지 않는다.
    if (
      !box ||
      box.clientWidth !== viewport.current.width ||
      box.clientHeight !== viewport.current.height
    )
      return;
    const wasFollowing = !anchor.current;
    const nearBottom =
      box.scrollHeight - box.scrollTop - box.clientHeight < threshold;
    anchor.current = nearBottom ? null : readAnchor(box);
    const following = anchor.current === null;
    if (wasFollowing !== following) onFollowChange?.(following);
  }

  function followLatest() {
    anchor.current = null;
    onFollowChange?.(true);
    const box = list.current;
    if (box) box.scrollTop = box.scrollHeight;
  }
  return { list, onScroll, followLatest };
}
