import type { ReactNode } from "react";
import { GestureControls } from "./GestureControls";
import "./controlRoom.css";

type Props = {
  monitoring?: boolean;
  disconnected?: boolean;
  title: string;
  status: ReactNode;
  /** 방송을 켜고 끄는 버튼 자리. */
  power: ReactNode;
  tools?: ReactNode;
  /** 영상 자리 안에 놓을 것. */
  children: ReactNode;
  /** 영상 위에 겹쳐 알리는 것. 자리를 차지하지 않아 아래가 밀리지 않는다. */
  alerts?: ReactNode;
  /** 휴대폰에서 안내 안에 방송 상태도 함께 표시한다. */
  statusInAlert?: boolean;
  cameraControls?: ReactNode;
  /** 영상 아래의 정해진 칸. 켜기 전에는 마이크, 방송 중에는 상품 넘기기가 온다. */
  controls: ReactNode;
};

/**
 * 진행 화면의 자리. 좁은 화면은 위에서부터 제목, 카메라(채팅이 위에 뜬다), 채팅 쓰는 칸, 조작 칸, 상품이고, 넓은
 * 화면은 채팅이 오른쪽 한 칸을 다 쓴다. 자판이 올라오면 상단 메뉴와 제목, 채팅 입력칸에 13rem을 남긴다.
 * 눕힌 휴대폰에서는 카메라 설정과 다음 상품까지 16.5rem을 남긴다. 채팅이 상품과 함께 올라가지 않도록
 * 전체 최소 높이에도 설정 한 줄(3.5rem)을 더한다. 노트북에서는 다음 상품과 설정을 함께 볼 수 있게 영상 밖에 26rem을 남긴다.
 */
export const STAGE_GRID =
  "studio-stage grid h-full grid-cols-1 grid-rows-[auto_auto_minmax(4rem,auto)_auto_minmax(8rem,1fr)] [--camera:min(56.25vw,max(7rem,100dvh-13rem))] " +
  "wide:min-h-118 wide:lg:pointer-fine:min-h-104 wide:grid-cols-[minmax(0,1fr)_min(45vw,360px)] wide:grid-rows-[auto_auto_auto_minmax(6rem,1fr)] wide:[--camera:max(clamp(5rem,100dvh-16.5rem,9rem),min(52dvh,100dvh-26rem))]";

/**
 * 진행 화면의 틀. 방송 전, 방송 중, 끝난 뒤에 안의 내용만 바뀌고 자리와 높이는 그대로다. 쇼호스트는 떨어져 서서 보고
 * 급하게 누르므로, 누를 것이 움직이면 잘못 누른다.
 */
export function Stage({
  monitoring = false,
  disconnected = false,
  title,
  status,
  power,
  tools,
  children,
  alerts,
  statusInAlert = false,
  cameraControls,
  controls,
}: Props) {
  return (
    <section
      aria-label={monitoring ? "방송 진행 확인" : "방송 진행"}
      className="contents"
    >
      <div className="stage-heading col-start-1 row-start-1 flex h-16 min-w-0 items-center gap-3 px-4 lg:gap-5">
        <div className="min-w-0 flex-1">
          <h1
            title={title}
            className="truncate text-title-16 font-extrabold lg:text-heading-24"
          >
            {title}
          </h1>
          <p className="truncate text-caption-13 font-medium text-gray-500 tabular-nums">
            {status}
          </p>
        </div>
        {!monitoring && <GestureControls className="max-lg:hidden" />}
        {tools}
        {power}
      </div>
      <div className="stage-camera relative col-start-1 row-start-2 h-(--camera) bg-brand-50 has-[video[data-state=playing]]:bg-gray-900">
        <div className="relative size-full overflow-hidden">{children}</div>
        {/* 좁은 화면에서는 아래쪽에 채팅이 뜨므로 위에서 알린다. */}
        <div
          className={`stage-alerts absolute inset-x-0 z-20 flex max-h-full flex-col gap-2 overflow-y-auto bg-white px-4 py-2 text-body-14 text-gray-900 empty:hidden wide:bottom-0 ${statusInAlert ? "narrow:top-0 narrow:px-2" : "narrow:top-10 narrow:max-h-[calc(100%-2.5rem)]"}`}
        >
          {disconnected && (
            <p role="status" className="text-warning">
              실시간 소식을 다시 연결하는 중이에요.
            </p>
          )}
          {alerts}
        </div>
      </div>
      <div className="col-start-1 min-w-0 narrow:row-start-4 wide:row-start-3">
        {!monitoring && (
          <div className="flex min-h-14 items-center px-4 wide:mt-2 wide:px-0 lg:pointer-fine:hidden">
            {cameraControls}
          </div>
        )}
        <div className="stage-controls flex h-30 items-center px-4 py-2 wide:h-28">
          {controls}
        </div>
      </div>
    </section>
  );
}
