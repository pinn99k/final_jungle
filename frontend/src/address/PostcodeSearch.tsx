import { useEffect, useEffectEvent, useRef, useState } from "react";
import { Button } from "../ui/parts";
import { type Found, loadPostcode } from "./postcode";

/** 주소 찾기를 화면 안에 끼운다. 새 창을 띄우면 구매 창(dialog)에 가려진다. */
export function PostcodeSearch({
  onFound,
}: {
  onFound: (found: Found) => void;
}) {
  const box = useRef<HTMLDivElement>(null);
  const [failed, setFailed] = useState(false);
  const [tried, setTried] = useState(0);
  const found = useEffectEvent(onFound);

  useEffect(() => {
    let closed = false;
    loadPostcode().then(
      (Postcode) => {
        const at = box.current;
        if (closed || !at) return;
        new Postcode({
          oncomplete: ({ zonecode, address }) => {
            if (!closed) found({ zonecode, address });
          },
          // 아래의 로고가 잘리지 않게 안의 높이를 따른다.
          onresize: ({ height }) => {
            at.style.height = `${height}px`;
          },
          width: "100%",
          height: "100%",
        }).embed(at);
      },
      () => {
        if (!closed) setFailed(true);
      },
    );
    return () => {
      closed = true;
    };
  }, [tried]);

  if (failed) {
    return (
      <div role="alert" className="grid gap-2 text-body-14">
        <p>주소 찾기를 열지 못했어요. 아래 칸에 직접 적어 주세요.</p>
        <Button
          tone="plain"
          onClick={() => {
            setFailed(false);
            setTried((times) => times + 1);
          }}
        >
          다시 열기
        </Button>
      </div>
    );
  }
  return (
    <div
      ref={box}
      aria-label="주소 찾기"
      className="h-100 w-full overflow-hidden rounded-xl border border-gray-200"
    />
  );
}
