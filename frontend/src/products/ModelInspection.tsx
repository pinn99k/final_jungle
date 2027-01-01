import { useEffect, useEffectEvent, useRef, useState } from "react";
import { directions, sampleScript } from "../studio/presenterScript";
import { presenterStage } from "../studio/presenterStage";
import { FOCUS } from "../ui/parts";
import type { ProductModel } from "./model";
import { ModelViewer } from "./ModelViewer";

type Props = {
  mesh: ProductModel;
  fourViews?: boolean;
  name: string;
  price: number;
  ready: boolean;
  onError: () => void;
  onReady: () => void;
};

const choice = `min-h-11 flex-1 rounded-full px-2 text-body-14 font-bold text-gray-900 hover:bg-brand-50 aria-pressed:bg-brand-600 aria-pressed:text-white ${FOCUS}`;

export function ModelInspection(props: Props) {
  const [broadcast, setBroadcast] = useState(false);
  return (
    <div className="grid min-w-0 gap-3">
      <div
        className="mx-auto flex w-full max-w-96 rounded-full bg-gray-100 p-1"
        role="group"
        aria-label="3D 검수 화면"
      >
        <button
          type="button"
          className={choice}
          aria-pressed={!broadcast}
          onClick={() => setBroadcast(false)}
        >
          직접 돌려보기
        </button>
        <button
          type="button"
          className={choice}
          disabled={!props.ready}
          aria-pressed={broadcast}
          onClick={() => setBroadcast(true)}
        >
          방송 미리보기
        </button>
      </div>
      <div hidden={broadcast} className="mx-auto w-full max-w-96">
        <ModelViewer
          name="상품 미리보기"
          mesh={props.mesh}
          fourViews={props.fourViews}
          onReady={props.onReady}
          onError={props.onError}
        />
      </div>
      {broadcast && <StagePreview {...props} />}
    </div>
  );
}

function StagePreview({ mesh, name, price, onError }: Props) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const [direction, setDirection] = useState(0);
  const [stage, setStage] =
    useState<Awaited<ReturnType<typeof presenterStage>>>();
  const fail = useEffectEvent(onError);
  const validPrice =
    Number.isInteger(price) && price >= 100 && price <= 10000000;
  const line = sampleScript({ name, price })[direction]!;
  if (!validPrice && direction === 2)
    line.text = "마지막으로 뒷모습을 보여 드릴게요.";

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    // 송출과 같은 합성 화면만 이 기기에서 만든다. 음성 생성이나 방송 예약은 하지 않는다.
    presenterStage(
      canvas.current!,
      { name: "", price: 0, model: mesh, photos: [] },
      signal,
    ).then(
      (result) => {
        if (!signal.aborted) setStage(result);
      },
      () => {
        if (!signal.aborted) fail();
      },
    );
    return () => controller.abort();
  }, [mesh]);

  const draw = useEffectEvent(() => {
    try {
      stage?.draw(line, 0, 0, false, {
        name: name || "상품명",
        price: validPrice ? price : undefined,
      });
    } catch {
      fail();
    }
  });
  useEffect(() => {
    draw();
  }, [stage, direction, name, price]);
  return (
    <div className="grid min-w-0 gap-2">
      <div className="relative overflow-hidden rounded-xl bg-gray-50">
        <canvas
          ref={canvas}
          width={1280}
          height={720}
          className="block aspect-video w-full"
          role="img"
          aria-label={`AI 방송 미리보기 · ${name || "상품명"} · ${line.direction}`}
        />
        {!stage && (
          <p
            role="status"
            className="absolute inset-0 grid place-items-center text-body-14 text-gray-500"
          >
            방송 화면 준비 중
          </p>
        )}
      </div>
      <div
        className="mx-auto flex w-full max-w-96 gap-2"
        role="group"
        aria-label="방송에서 보여 줄 방향"
      >
        {directions.map((value, i) => (
          <button
            type="button"
            className={choice + " bg-gray-100"}
            key={value}
            disabled={!stage}
            aria-pressed={i === direction}
            onClick={() => setDirection(i)}
          >
            {value}
          </button>
        ))}
      </div>
      <p className="text-center text-caption-13 break-keep text-gray-500">
        {!name || !validPrice
          ? "아래에 상품명과 판매가를 입력하면 화면에도 반영돼요."
          : "쇼호스트 옆 상품의 방향과 크기, 이름과 가격을 확인해 주세요."}
      </p>
    </div>
  );
}
