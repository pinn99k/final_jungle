import type { ReactNode } from "react";

/** 시안을 고르는 동안만 쓴다. */
export const SMALL = new URLSearchParams(location.search).get("v") === "b";

type Props = {
  title: string;
  status: ReactNode;
  /** 방송을 켜고 끄는 버튼 자리. */
  power: ReactNode;
  /** 영상 자리 안에 놓을 것. */
  children: ReactNode;
  /** 영상 위에 겹쳐 알리는 것. 자리를 차지하지 않아 아래가 밀리지 않는다. */
  alerts?: ReactNode;
  /** 영상 아래의 정해진 칸. 켜기 전에는 마이크, 방송 중에는 상품 넘기기가 온다. */
  controls: ReactNode;
};

/**
 * 진행 화면의 틀. 방송 전, 방송 중, 끝난 뒤에 안의 내용만 바뀌고 자리와 높이는 그대로다. 쇼호스트는 떨어져 서서 보고
 * 급하게 누르므로, 누를 것이 움직이면 잘못 누른다.
 */
export function Stage({
  title,
  status,
  power,
  children,
  alerts,
  controls,
}: Props) {
  return (
    <section aria-label="방송 켜기" className="shrink-0">
      <div className="flex h-16 items-center gap-3 px-4">
        <div className="min-w-0 flex-1">
          <h1 className="truncate text-title-16 font-bold">{title}</h1>
          <p className="truncate text-caption-13 text-dark-muted">{status}</p>
        </div>
        {power}
      </div>
      <div className={SMALL ? "relative flex h-36 lg:block lg:h-auto" : ""}>
        <div
          className={`overflow-hidden bg-black lg:relative lg:h-[max(9rem,min(50dvh,100dvh-26rem))] lg:w-full ${SMALL ? "h-full w-[45%] shrink-0" : "relative aspect-video max-h-[50dvh] w-full"}`}
        >
          <div className={SMALL ? "relative size-full" : "size-full"}>
            {children}
          </div>
          <div className="absolute inset-x-0 bottom-0 z-10 flex max-h-full flex-col gap-2 overflow-y-auto bg-black/80 px-4 py-2 text-body-14 empty:hidden">
            {alerts}
          </div>
        </div>
        <div
          className={`overflow-hidden px-4 py-2 lg:h-28 ${SMALL ? "min-w-0 flex-1" : "h-32"}`}
        >
          {controls}
        </div>
      </div>
    </section>
  );
}
