import { useEffect, useId, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { sendTestEvent, type TestKind } from "../api/aiBroadcasts";
import type { Broadcast } from "../api/broadcasts";
import { changeTrialStocks, sendTrialEvent } from "../api/aiTrials";
import { ApiError } from "../api/client";
import type { HostCut, HostLine, HostReply } from "../api/hostLines";
import { changeProduct, fetchMyProduct } from "../api/products";
import { myProductsQuery } from "../api/queries";
import { clock } from "../live/clock";
import { type Live, useNews } from "../live/useLive";
import { won } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";
import { empty, putBack, take, type Taken, thin } from "./testStock";

type StockKind = "LOW" | "SOLD_OUT" | "PUT_BACK";
type Kind = TestKind | StockKind;

const PEOPLE: [Kind, string][] = [
  ["ORDER", "주문 1건"],
  ["ORDER_RUSH", "주문 몰림 (5건)"],
  ["JOIN_RUSH", "손님 몰림 (20명)"],
  ["CHAT_RUSH", "댓글 몰림 (5개)"],
];
const PRODUCT: [Kind, string][] = [
  ["LOW", "거의 다 나감"],
  ["SOLD_OUT", "품절"],
  ["DISCOUNT", "할인 시작 (20%)"],
  ["DISCOUNT_END", "할인 끝"],
  ["PUT_BACK", "재고 모두 되돌리기"],
];
const LABEL = Object.fromEntries([...PEOPLE, ...PRODUCT]);

/** 진행자가 20초 넘게 지나 알리는 일도 있어, 한 번 누른 것에 이만큼 이어 적는다. 숫자는 모두 임시다. */
const LINES = 3;
const LINES_MS = 40_000;
/** 댓글의 답은 차례를 기다려 늦고, 답 하나가 여러 문장일 수 있다. */
const ANSWERS = 15;
const ANSWERS_MS = 120_000;
/** 끊는 일이면 이 안에 끊는다. */
const CUT_MS = 10_000;
const KEEP = 10;
const STOCK_REST_SECONDS = 5;

type Press = {
  id: number;
  /** 누른 때. clock은 걸린 시간을 재고, time은 읽는 데 쓴다. */
  at: number;
  time: string;
  title: string;
  /** 무엇을 보냈는지. 답을 받기 전에는 없다. */
  sent?: string[];
  failed?: string;
  /** 댓글 몰림에서 물은 이름. 이들에게 한 답만 적는다. */
  asked?: string[];
  lines: { text: string; seconds: number; written: boolean }[];
  cut: boolean;
};

const TIME = new Intl.DateTimeFormat("ko-KR", {
  hour: "numeric",
  minute: "2-digit",
  second: "2-digit",
});

const memory = (broadcastId: number) => `salgu.test-stock.${broadcastId}`;

/** 새로고침해도 줄인 재고를 되돌릴 수 있게 이 탭이 닫힐 때까지 적어 둔다. */
function readTaken(broadcastId: number): Record<string, Taken> {
  try {
    return JSON.parse(sessionStorage.getItem(memory(broadcastId)) ?? "{}");
  } catch {
    return {};
  }
}

/**
 * 시험용(R-1005, 임시). 맡긴 기업이 방송 중에 일을 일으키고 진행자가 어떻게 말하는지 본다.
 *
 * @param trialId 시험 시나리오로 켠 방송이면 그 번호. 재고도 그 방송 안에서만 바꾼다
 */
export function TestPanel({
  broadcast,
  currentId,
  live,
  trialId,
}: {
  broadcast: Broadcast;
  currentId?: number;
  live: Live;
  trialId?: number;
}) {
  const field = useId();
  const count = useRef(0);
  const queries = useQueryClient();
  const [chosen, setChosen] = useState<number>();
  const [presses, setPresses] = useState<Press[]>([]);
  const [resting, setResting] = useState<Partial<Record<Kind, boolean>>>({});
  const [taken, setTaken] = useState(() => readTaken(broadcast.id));
  useEffect(() => {
    sessionStorage.setItem(memory(broadcast.id), JSON.stringify(taken));
  }, [broadcast.id, taken]);

  const open = broadcast.status === "LIVE";
  const latest = presses.at(0);
  const product =
    broadcast.products.find(({ id }) => id === (chosen ?? currentId)) ??
    broadcast.products[0];

  const hear = (
    text: string,
    startsInMs: number,
    written: boolean,
    to: string[],
  ) => {
    const starts = clock() + startsInMs;
    setPresses((before) =>
      before.map((press) =>
        starts < press.at ||
        starts > press.at + (press.asked ? ANSWERS_MS : LINES_MS) ||
        press.lines.length >= (press.asked ? ANSWERS : LINES) ||
        (press.asked && !press.asked.some((name) => to.includes(name)))
          ? press
          : {
              ...press,
              lines: [
                ...press.lines,
                { text, seconds: (starts - press.at) / 1000, written },
              ],
            },
      ),
    );
  };
  useNews<HostLine>(live, "HOST_LINE", ({ text, startsInMs, replyTo }) =>
    hear(text, startsInMs, false, replyTo ? [replyTo.nickname] : []),
  );
  useNews<HostReply>(live, "HOST_REPLY", ({ body, by, nicknames }) => {
    // 말로 한 답은 HOST_LINE으로도 온다.
    if (by === "MANAGER") hear(body, 0, true, nicknames);
  });
  useNews<HostCut>(live, "HOST_CUT", () => {
    const now = clock();
    setPresses(([last, ...rest]) =>
      last && now - last.at < CUT_MS
        ? [{ ...last, cut: true }, ...rest]
        : last
          ? [last, ...rest]
          : rest,
    );
  });

  const send = async (kind: TestKind) => {
    const about = kind !== "JOIN_RUSH" && kind !== "CHAT_RUSH";
    const target = about ? product?.id : undefined;
    const { questions, price, restSeconds } = await (trialId
      ? sendTrialEvent(trialId, kind, target)
      : sendTestEvent(broadcast.id, kind, target));
    return {
      restSeconds,
      asked: questions.length
        ? questions.map(({ nickname }) => nickname)
        : undefined,
      sent: [
        ...questions.map(({ nickname, text }) => `${nickname}: ${text}`),
        ...(price === null ? [] : [`알린 값 ${won(price)}`]),
      ],
    };
  };

  /** 재고를 바꾸고, 바꾼 것을 말로 돌려준다. */
  const restock = async (id: number, kind: StockKind) => {
    const { options } = trialId
      ? broadcast.products.find((each) => each.id === id)!
      : await fetchMyProduct(id);
    const stocks =
      kind === "LOW"
        ? thin(options)
        : kind === "SOLD_OUT"
          ? empty(options)
          : putBack(options, taken[id] ?? {});
    if (!stocks.length) return [];
    if (trialId)
      await changeTrialStocks(
        trialId,
        kind === "PUT_BACK"
          ? []
          : stocks.map(({ optionId, to }) => ({ optionId, stock: to })),
      );
    else await changeProduct(id, crypto.randomUUID(), { stocks });
    setTaken((all) => {
      const { [id]: before = {}, ...others } = all;
      return kind === "PUT_BACK"
        ? others
        : { ...others, [id]: take(before, stocks) };
    });
    const named = broadcast.products.find((each) => each.id === id)?.name;
    return stocks.map(({ optionId, from, to }) => {
      const option = options.find((each) => each.id === optionId);
      const name = [named, option?.color, option?.size].filter(Boolean);
      return `${name.join(" / ")} 재고 ${from}개 → ${to}개`;
    });
  };

  const stock = async (kind: StockKind) => {
    const ids = kind === "PUT_BACK" ? Object.keys(taken).map(Number) : [];
    if (kind !== "PUT_BACK") ids.push(product.id);
    const sent = [];
    for (const id of ids) sent.push(...(await restock(id, kind)));
    void queries.invalidateQueries({ queryKey: myProductsQuery.queryKey });
    if (!sent.length)
      throw new Error(
        kind === "PUT_BACK"
          ? "되돌릴 재고가 없어요."
          : "더 줄일 재고가 없어요.",
      );
    return { restSeconds: STOCK_REST_SECONDS, asked: undefined, sent };
  };

  const press = async (kind: Kind) => {
    const id = ++count.current;
    const title =
      PRODUCT.some(([each]) => each === kind) && kind !== "PUT_BACK"
        ? `${LABEL[kind]} · ${product?.name}`
        : LABEL[kind];
    const added = { id, at: clock(), time: TIME.format(), title };
    setPresses((before) =>
      [{ ...added, lines: [], cut: false }, ...before].slice(0, KEEP),
    );
    setResting((before) => ({ ...before, [kind]: true }));
    const note = (change: Partial<Press>) =>
      setPresses((before) =>
        before.map((each) => (each.id === id ? { ...each, ...change } : each)),
      );
    let seconds = 1;
    try {
      const { sent, asked, restSeconds } =
        kind === "LOW" || kind === "SOLD_OUT" || kind === "PUT_BACK"
          ? await stock(kind)
          : await send(kind);
      note({ sent, asked });
      seconds = restSeconds;
    } catch (error) {
      if (!(error instanceof ApiError)) console.warn(error);
      note({ failed: (error as Error).message });
    }
    setTimeout(
      () => setResting((before) => ({ ...before, [kind]: false })),
      seconds * 1000,
    );
  };

  const buttons = (kinds: [Kind, string][]) => (
    <div className="grid grid-cols-2 gap-2">
      {kinds.map(([kind, label]) => (
        <Button
          key={kind}
          tone="plain"
          className="px-2!"
          disabled={!open || !product || resting[kind]}
          onClick={() => void press(kind)}
        >
          {label}
        </Button>
      ))}
    </div>
  );

  return (
    <section
      aria-label="테스트"
      className="grid gap-5 px-4 py-4 text-body-14 break-keep"
    >
      <p className="text-gray-500">
        {open
          ? `버튼을 누르면 AI 진행자에게 그런 일이 생겼다고 알려요. 이 칸은 ${trialId ? "시험을 켠 사람" : "방송을 맡긴 기업"}에게만 보여요.`
          : "AI 진행자가 방송하는 동안에만 눌러 볼 수 있어요."}
      </p>
      <div className="grid gap-2">
        <label htmlFor={field} className="text-body-15 font-bold">
          어느 상품에
        </label>
        <select
          id={field}
          className={INPUT + " mt-0!"}
          value={chosen ?? ""}
          onChange={({ target }) =>
            setChosen(target.value ? Number(target.value) : undefined)
          }
        >
          <option value="">지금 소개하는 상품</option>
          {broadcast.products.map(({ id, name }) => (
            <option key={id} value={id}>
              {name}
              {id === currentId ? " (소개 중)" : ""}
            </option>
          ))}
        </select>
      </div>
      <div className="grid gap-2">
        <h2 className="text-body-15 font-bold">손님과 주문</h2>
        {buttons(PEOPLE)}
        <p className="text-caption-13 text-gray-500">
          진행자만 들어요. 주문과 채팅에는 남지 않아요. 진행자는 주문 이야기를
          1분에 한 번쯤만 해요.
        </p>
      </div>
      <div className="grid gap-2">
        <h2 className="text-body-15 font-bold">상품</h2>
        {buttons(PRODUCT)}
        <p className="text-caption-13 text-gray-500">
          {trialId
            ? "재고는 이 방송 안에서만 바뀌고, 가게의 진짜 재고는 그대로예요. 끝나면 저절로 없던 일이 돼요."
            : "재고는 정말 바뀌어요. 끝나면 되돌리기를 눌러 주세요. 이 칸에서 줄인 만큼만 돌아와요."}{" "}
          할인은 진행자만 듣고, 화면과 주문의 값은 그대로예요.
        </p>
      </div>
      <div className="grid gap-2">
        <h2 className="text-body-15 font-bold">누른 기록</h2>
        {presses.length === 0 && (
          <p className="text-gray-500">아직 누른 것이 없어요.</p>
        )}
        <ul className="grid gap-3">
          {presses.map((each) => (
            <li
              key={each.id}
              className="grid gap-1 rounded-xl bg-gray-50 px-3 py-2 wrap-anywhere"
            >
              <p className="flex flex-wrap items-baseline justify-between gap-x-3">
                <b>{each.title}</b>
                <span className="text-caption-12 text-gray-500 tabular-nums">
                  {each.time}
                </span>
              </p>
              {each.failed && <p className="text-danger">{each.failed}</p>}
              {each.sent?.map((line) => (
                <p key={line} className="text-caption-13 text-gray-500">
                  {line}
                </p>
              ))}
              {each.cut && (
                <p className="font-bold text-brand-600">하던 말을 끊었어요</p>
              )}
              {each.lines.map(({ text, seconds, written }, index) => (
                <p key={index}>
                  <b className="mr-1.5 text-brand-600 tabular-nums">
                    {seconds.toFixed(1)}초 뒤 {written ? "글" : "말"}
                  </b>
                  {text}
                </p>
              ))}
              {each.sent && each.lines.length === 0 && (
                <p className="text-gray-500">진행자의 말을 기다리는 중</p>
              )}
            </li>
          ))}
        </ul>
      </div>
      {latest && (
        // 기록은 아래에 있다. 누른 자리에서도 방금 누른 것의 첫마디를 본다.
        <p className="sticky bottom-0 -mx-4 -mb-4 truncate border-t border-gray-200 bg-white px-4 py-3">
          <b className="mr-2">{latest.title}</b>
          {latest.failed ??
            (latest.lines.length
              ? `${latest.lines[0].seconds.toFixed(1)}초 뒤 "${latest.lines[0].text}"`
              : "기다리는 중")}
        </p>
      )}
    </section>
  );
}
