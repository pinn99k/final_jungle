import type { MediaPlayer, Quality } from "amazon-ivs-player";
import { useState, type RefObject } from "react";
import { PlayerIcon } from "./PlayerIcons";
import { ShareBroadcast } from "./ShareBroadcast";

type Props = {
  ref: RefObject<HTMLDialogElement | null>;
  id: number;
  player: RefObject<MediaPlayer | null>;
  video: RefObject<HTMLVideoElement | null>;
  ready: boolean;
  replay: boolean;
  reload: () => void;
  pip: boolean;
  small: boolean;
  picture: () => Promise<void>;
  volume: number;
  adjust?: (n: number) => void;
};

export function PlayerSettings({
  ref,
  id,
  player,
  video,
  ready,
  replay,
  reload,
  pip,
  small,
  picture,
  volume,
  adjust,
}: Props) {
  const [rate, setRate] = useState(1);
  const [levels, setLevels] = useState<Quality[]>([]);
  const [quality, choose] = useState(-1);
  const [resolution, showResolution] = useState("");
  function read() {
    const p = player.current;
    const v = video.current;
    if (!p || !v || !ready) return;
    const options = p.getQualities();
    setLevels(options);
    choose(
      p.isAutoQualityMode()
        ? -1
        : options.findIndex((q) => q.name === p.getQuality().name),
    );
    setRate(p.getPlaybackRate());
    showResolution(v.videoWidth ? v.videoWidth + " × " + v.videoHeight : "");
  }
  const close = () => ref.current?.close();
  return (
    <dialog
      ref={ref}
      aria-label="재생 설정"
      className="player-settings"
      onToggle={(e) => {
        if (e.currentTarget.open) read();
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) close();
      }}
    >
      <div className="p-5 pt-3">
        <header className="flex items-center justify-between border-b border-gray-200 pb-2">
          <h2 className="text-heading-20 font-extrabold">재생 설정</h2>
          <button
            type="button"
            className="grid size-11 place-items-center rounded-xl hover:bg-gray-100"
            aria-label="설정 닫기"
            onClick={close}
          >
            <PlayerIcon name="close" />
          </button>
        </header>
        {ready && (
          <>
            {adjust ? (
              <label className="player-option">
                음량
                <input
                  aria-label="재생 음량"
                  type="range"
                  min={0}
                  max={100}
                  value={Math.round(volume * 100)}
                  onChange={(e) => adjust(e.target.valueAsNumber / 100)}
                  className="ml-auto h-11 w-1/2 accent-brand-600"
                />
                <span className="w-10 text-right tabular-nums">
                  {Math.round(volume * 100)}%
                </span>
              </label>
            ) : (
              <p className="player-option">
                음량은 기기 버튼으로 조절해 주세요.
              </p>
            )}
            {replay && (
              <label className="player-option">
                재생 속도
                <select
                  value={rate}
                  onChange={(e) => {
                    const next = Number(e.target.value);
                    player.current?.setPlaybackRate(next);
                    setRate(next);
                  }}
                >
                  {[0.5, 0.75, 1, 1.25, 1.5, 1.75, 2].map((speed) => (
                    <option key={speed} value={speed}>
                      {speed}배
                    </option>
                  ))}
                </select>
              </label>
            )}
            {levels.length > 1 ? (
              <label className="player-option">
                화질
                <select
                  value={quality}
                  onChange={(e) => {
                    const next = Number(e.target.value);
                    if (next === -1) player.current?.setAutoQualityMode(true);
                    else player.current?.setQuality(levels[next]);
                    choose(next);
                  }}
                >
                  <option value={-1}>자동</option>
                  {levels.map((level, i) => (
                    <option key={i} value={i}>
                      {level.height ? level.height + "p" : level.name}
                    </option>
                  ))}
                </select>
              </label>
            ) : (
              resolution && (
                <p className="player-option">
                  현재 해상도
                  <span className="ml-auto text-gray-500">{resolution}</span>
                </p>
              )
            )}
            {pip && (
              <button
                type="button"
                className="player-option w-full"
                onClick={() => {
                  close();
                  void picture();
                }}
              >
                <PlayerIcon name="pip" />
                {small ? "작은 창 닫기" : "작은 창으로 보기"}
              </button>
            )}
          </>
        )}
        <ShareBroadcast id={id} />
        <button
          type="button"
          className="player-option w-full"
          onClick={() => {
            close();
            reload();
          }}
        >
          <PlayerIcon name="refresh" />
          영상 새로고침
        </button>
        <details className="border-t border-gray-200 text-body-14">
          <summary className="cursor-pointer py-3 font-bold">
            단축키와 터치 조작
          </summary>
          <p>F 전체 화면 · T 넓게 보기 · Esc 돌아가기</p>
          <p>스페이스 또는 K 재생·일시정지 · M 음소거</p>
          <p>위·아래 방향키로 음량 조절</p>
          <p>화면 한 번 탭으로 조작 표시, 가운데 두 번 탭으로 전체 화면 전환</p>
          {replay && (
            <>
              <p>다시보기에서 화면을 길게 누르는 동안 2배속</p>
              <p>좌우 방향키·J·L 또는 영상 양쪽 두 번 탭으로 10초 이동</p>
            </>
          )}
        </details>
      </div>
    </dialog>
  );
}
