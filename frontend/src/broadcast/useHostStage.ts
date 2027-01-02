import {
  type RefObject,
  useCallback,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import type { Broadcast, BroadcastProduct } from "../api/broadcasts";
import { fetchProductModel } from "../api/products";
import type { presenterStage } from "../studio/presenterStage";
import { aiModelUrl } from "./aiModel";
import { facing } from "./facing";
import type { HostVoice } from "./hostVoice";

type Stage = Awaited<ReturnType<typeof presenterStage>> & {
  /** 상품마다 따로 그린다. 한 장을 함께 쓰면 다음 상품을 준비할 때 지금 그림이 지워진다. */
  paper: HTMLCanvasElement;
};

/** 임시. 그려 둔 상품의 수. 하나가 15MB쯤이라 오래 안 쓴 것부터 버린다. */
const KEEP = 4;
/** 임시. 이보다 자주(ms) 그리지 않는다. 1초에 30번이면 입이 소리와 맞고 휴대폰이 덜 뜨거워진다. */
const EVERY = 30;
/** 그림이 화면에 나오기까지 걸리는 시간(초)만큼 앞의 소리를 보고 입을 벌린다. */
const AHEAD = 0.02;

/**
 * 진행자, 상품, 가격, 자막을 캔버스 한 장에 그린다. 그림은 studio/presenterStage가 그리고, 여기서는 지금 들리는 말을 넘긴다.
 * @param product 지금 보일 상품. 그림이 준비될 때까지는 앞의 상품을 보인다
 * @param sentence 자막
 */
export function useHostStage(
  canvas: RefObject<HTMLCanvasElement | null>,
  broadcast: Broadcast,
  product: BroadcastProduct | undefined,
  voice: HostVoice | null,
  sentence: string,
) {
  const [stage, setStage] = useState<{ id: number; now: Stage }>();
  const [failed, setFailed] = useState(false);
  const made = useRef(new Map<number, Promise<Stage>>());
  const closing = useRef<AbortController>(undefined);
  /** 그리는 동안 읽는 것. 바뀌어도 그리기를 다시 시작하지 않는다. */
  const latest = useRef({ broadcast, product, voice, sentence, stage });
  useLayoutEffect(() => {
    latest.current = { broadcast, product, voice, sentence, stage };
  });

  /** 상품의 세 방향을 미리 그려 둔다. 말이 들리기 전에 부르면 그만큼 일찍 바뀐다. */
  const prepare = useCallback((id: number) => {
    const before = made.current.get(id);
    if (before) {
      made.current.delete(id);
      made.current.set(id, before);
      return before;
    }
    const { broadcast } = latest.current;
    const item = broadcast.products.find((each) => each.id === id);
    const signal = closing.current?.signal;
    if (!item || !signal) return;
    const url = aiModelUrl(broadcast, item);
    const asked = (async () => {
      const [{ presenterStage }, model] = await Promise.all([
        import("../studio/presenterStage"),
        // 3D를 못 받으면 사진으로 보인다.
        url ? fetchProductModel(url, signal).catch(() => undefined) : null,
      ]);
      signal.throwIfAborted();
      const paper = document.createElement("canvas");
      const made = await presenterStage(
        paper,
        {
          name: item.name,
          price: item.price,
          model: model ?? undefined,
          // 옆과 뒤를 찍은 사진인지 알 수 없어 대표 사진만 넘긴다.
          photos: [item.imageUrl],
        },
        signal,
        "fashion",
      );
      return { ...made, paper };
    })();
    made.current.set(id, asked);
    asked.catch(() => made.current.delete(id));
    for (const old of made.current.keys()) {
      if (made.current.size <= KEEP) break;
      made.current.delete(old);
    }
    return asked;
  }, []);

  useEffect(() => {
    const closed = new AbortController();
    const stages = made.current;
    closing.current = closed;
    return () => {
      closed.abort();
      stages.clear();
    };
  }, []);

  const id = product?.id;
  useEffect(() => {
    if (id === undefined) return;
    let left = false;
    prepare(id)
      ?.then((now) => {
        if (left) return;
        setStage({ id, now });
        setFailed(false);
      })
      .catch(() => {
        if (!left) setFailed(true);
      });
    return () => {
      left = true;
    };
  }, [id, prepare]);

  const ready = stage !== undefined;
  useEffect(() => {
    if (!ready) return;
    let next = 0;
    let drawn = 0;
    const screen = canvas.current?.getContext("2d", { alpha: false });
    const paint = (time: number) => {
      next = requestAnimationFrame(paint);
      const { broadcast, voice, sentence, stage } = latest.current;
      if (!stage || time - drawn < EVERY) return;
      drawn = time;
      const now = voice?.now(AHEAD);
      const text = now?.sentence ?? sentence;
      stage.now.draw(
        { direction: facing(text), text },
        now?.level ?? 0,
        time / 1000,
        !!now?.sounding,
        // 가격이 바뀌면 그림의 가격도 바뀐다.
        broadcast.products.find((each) => each.id === stage.id),
      );
      screen?.drawImage(stage.now.paper, 0, 0);
    };
    next = requestAnimationFrame(paint);
    return () => cancelAnimationFrame(next);
  }, [ready, canvas]);

  return { stage: stage?.now, shownId: stage?.id, failed, prepare };
}
