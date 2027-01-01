import { useRef } from "react";
import { PlayerIcon } from "../broadcast/PlayerIcons";
import { ShareBroadcast } from "../broadcast/ShareBroadcast";
import type { useFullscreen } from "../broadcast/useFullscreen";

export type StageScreen = Pick<
  ReturnType<typeof useFullscreen>,
  "full" | "toggle"
>;
type Switch = { active: boolean; toggle: () => void };

export function StageTools({
  screen,
  id,
  live,
  mic,
  mirror,
}: {
  screen: StageScreen;
  id: number;
  live: boolean;
  mic?: Switch;
  mirror?: Switch;
}) {
  const menu = useRef<HTMLDialogElement>(null);
  const fullLabel = screen.full ? "전체 화면 종료" : "전체 화면";
  const micLabel = mic?.active ? "마이크 켜기" : "마이크 끄기";
  return (
    <div
      className="stage-tools flex shrink-0 items-center"
      role="group"
      aria-label="방송 화면 조작"
    >
      {mic && (
        <button
          type="button"
          className="stage-tool"
          data-muted={mic.active || undefined}
          onClick={mic.toggle}
          title={micLabel}
          aria-label={micLabel}
        >
          <PlayerIcon name={mic.active ? "muted" : "mic"} />
        </button>
      )}
      <button
        type="button"
        className="stage-tool"
        onClick={() => menu.current?.showModal()}
        aria-label="방송 화면 설정"
        title="방송 화면 설정"
      >
        <PlayerIcon name="settings" />
      </button>
      <button
        type="button"
        className="stage-tool"
        onClick={screen.toggle}
        title={fullLabel}
        aria-label={fullLabel}
      >
        <PlayerIcon name={screen.full ? "shrink" : "full"} />
      </button>
      <dialog
        ref={menu}
        className="player-settings"
        aria-label="방송 화면 설정"
        onClick={(e) => {
          if (e.target === e.currentTarget) menu.current?.close();
        }}
      >
        <div className="p-5 pt-3">
          <header className="flex items-center justify-between border-b border-gray-200 pb-2">
            <h2 className="text-heading-20 font-extrabold">방송 화면 설정</h2>
            <button
              type="button"
              className="stage-tool"
              aria-label="설정 닫기"
              onClick={() => menu.current?.close()}
            >
              <PlayerIcon name="close" />
            </button>
          </header>
          {mirror && (
            <>
              <label className="player-option cursor-pointer">
                <PlayerIcon name="mirror" />
                미리보기 좌우 반전
                <input
                  type="checkbox"
                  role="switch"
                  className="ml-auto size-5 accent-brand-600"
                  checked={mirror.active}
                  onChange={mirror.toggle}
                />
              </label>
              <p className="text-body-14 text-gray-500">
                시청자에게는 원래 방향으로 보여요.
              </p>
            </>
          )}
          {live ? (
            <ShareBroadcast id={id} />
          ) : (
            <button
              type="button"
              className="player-option w-full"
              disabled
              aria-label="방송 공유"
            >
              <PlayerIcon name="share" />
              방송 시작 후 공유할 수 있어요
            </button>
          )}
          {mic && (
            <p className="border-t border-gray-200 pt-3 text-body-14 break-keep text-gray-500">
              마이크를 끄면 방송과 음성 인식에 목소리가 들어가지 않아요. 다시
              켜도 자동 제재 중에는 시청자에게 소리가 나가지 않아요.
            </p>
          )}
        </div>
      </dialog>
    </div>
  );
}
