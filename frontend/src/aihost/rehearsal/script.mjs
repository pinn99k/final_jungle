// 방송에서 오간 것을 시각 순서로 한 장에 적는다. 사람이 한 줄씩 읽고 틀린 말을 찾는 데 쓴다.
const mm = (t) =>
  `${String(Math.floor(t / 60)).padStart(2, "0")}:${String(Math.floor(t % 60)).padStart(2, "0")}`;

/** 채팅이 아닌 일을 한 줄로 적는다. */
export function what(e) {
  const x = {
    order: () => `주문 ${e.product} ${e.size ?? ""} ${e.name ?? ""}`,
    stock: () => `남은 수 ${e.product} ${e.size ?? ""} ${e.left}개`,
    sale: () =>
      `할인 ${e.product} ${e.price ? `${e.price}원${e.sec ? `, ${e.sec}초 동안` : ""}` : "끝"}`,
    owner: () => `사장님: ${e.text}`,
  }[e.type]?.();
  return x && `[${x.replace(/ +/g, " ").trim()}]`;
}

/** @param show 끝난 방송  @param events 채팅 말고 넣은 일(주문, 재고, 할인, 사장님 글) */
export function script(show, events) {
  const s = show.s,
    rows = [];
  for (const c of s.chats)
    rows.push([
      c.t,
      0,
      `          ${c.name}: ${c.text}${c.state === "가림" ? "  (가림)" : ""}`,
    ]);
  for (const e of events)
    if (what(e) && e.t <= s.now) rows.push([e.t, 1, `          ${what(e)}`]);
  for (const l of s.lines) rows.push([l.start, 2, `솔이  ${l.text}`]);
  rows.sort((a, b) => a[0] - b[0] || a[1] - b[1]);
  let end = 0,
    gaps = [];
  for (const l of s.lines) {
    if (l.start - end > 5)
      gaps.push(`${mm(end)}부터 ${(l.start - end).toFixed(1)}초`);
    end = l.end;
  }
  return (
    [
      `말 ${s.lines.length}줄, 채팅 ${s.chats.length}개, 5초 넘게 조용한 때 ${gaps.length}번${gaps.length ? `: ${gaps.join(", ")}` : ""}`,
      "",
      ...rows.map(([t, , x]) => `${mm(t)} ${x}`),
    ].join("\n") + "\n"
  );
}
