import type { ReactNode } from "react";
import { GestureControls } from "./GestureControls";

type Props = {
  monitoring?: boolean;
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
 * 진행 화면의 자리. 좁은 화면은 위에서부터 제목, 카메라(채팅이 위에 뜬다), 채팅 쓰는 칸, 조작 칸, 상품이고, 넓은
 * 화면은 채팅이 오른쪽 한 칸을 다 쓴다. 채팅 쓰는 칸이 카메라 바로 아래라 자판이 올라와도 가려지지 않는다.
 * 26rem은 넓은 화면에서 네 줄이 가장 작을 때의 합(4+9+7+6)이다. 틀이 이보다 낮으면 눕힌 휴대폰에서 아래로 내릴 때
 * 붙여 둔 채팅이 함께 올라간다.
 */
export const STAGE_GRID =
  "studio-stage grid h-full wide:min-h-104 grid-cols-1 grid-rows-[auto_auto_auto_auto_minmax(8rem,1fr)] [--camera:min(56.25vw,50dvh)] wide:grid-cols-[minmax(0,1fr)_360px] wide:grid-rows-[auto_auto_auto_minmax(6rem,1fr)] wide:[--camera:max(9rem,min(50dvh,100dvh-26rem))]";

/**
 * 진행 화면의 틀. 방송 전, 방송 중, 끝난 뒤에 안의 내용만 바뀌고 자리와 높이는 그대로다. 쇼호스트는 떨어져 서서 보고
 * 급하게 누르므로, 누를 것이 움직이면 잘못 누른다.
 */
export function Stage({
  monitoring = false,
  title,
  status,
  power,
  children,
  alerts,
  controls,
}: Props) {
  return (
    <section
      aria-label={monitoring ? "방송 진행 확인" : "방송 켜기"}
      className="contents"
    >
      <div className="flex h-16 items-center gap-3 px-4 wide:col-start-1">
        <div className="min-w-0 flex-1">
          <h1 className="truncate text-title-16 font-bold">{title}</h1>
          <p className="truncate text-caption-13 text-gray-500">{status}</p>
        </div>
        {!monitoring && <GestureControls className="narrow:hidden" />}
        {power}
      </div>
      <div className="relative col-start-1 row-start-2 h-(--camera) bg-brand-50">
        <div className="relative size-full overflow-hidden">{children}</div>
        {/* 좁은 화면에서는 아래쪽에 채팅이 뜨므로 위에서 알린다. */}
        <div className="absolute inset-x-0 z-20 flex max-h-full flex-col gap-2 overflow-y-auto bg-white/95 text-gray-900 px-4 py-2 text-body-14 empty:hidden narrow:top-10 narrow:max-h-[calc(100%-2.5rem)] wide:bottom-0">
          {alerts}
        </div>
      </div>
      <div className="col-start-1 h-30 overflow-hidden px-4 py-2 narrow:row-start-4 wide:row-start-3 wide:h-28">
        {controls}
      </div>
    </section>
  );
}
