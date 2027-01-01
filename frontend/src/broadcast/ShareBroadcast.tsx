import { useState } from "react";
import { PlayerIcon } from "./PlayerIcons";

/** 재생 목록이나 진행자 화면의 주소를 공유하지 않는다. */
export function ShareBroadcast({ id }: { id: number }) {
  const [result, setResult] = useState<"copied" | "manual">();
  const url = new URL("/api/broadcasts/" + id + "/share", location.origin).href;
  async function share() {
    setResult(undefined);
    if (navigator.share) {
      try {
        await navigator.share({ url });
        return;
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError")
          return;
      }
    }
    try {
      await navigator.clipboard.writeText(url);
      setResult("copied");
    } catch {
      setResult("manual");
    }
  }
  return (
    <div>
      <button className="player-option w-full" type="button" onClick={share}>
        <PlayerIcon name="share" />
        방송 공유
      </button>
      {result === "copied" && (
        <p role="status" className="text-body-14 text-brand-600">
          방송 주소를 복사했어요.
        </p>
      )}
      {result === "manual" && (
        <label className="block text-body-14">
          주소를 직접 복사해 주세요
          <input
            readOnly
            value={url}
            onFocus={(e) => e.target.select()}
            className="block min-h-11 w-full"
          />
        </label>
      )}
    </div>
  );
}
