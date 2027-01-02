import { useEffect, useRef, useState } from "react";
import type { Emotion } from "../../api/hostLines";
import type { HostVoice } from "../hostVoice";
import room from "./art/room.webp";
import still from "./art/still.webp";
import { createPuppet, type Puppet } from "./puppet";

/** AI 진행자. 부모 칸을 가득 채운다. 입과 표정은 목소리(voice)가 정하고 여기서는 그리기만 한다. 말이 없으면 숨 쉬며 기다린다. */
export function AiHost({ voice }: { voice: HostVoice | null }) {
  const place = useRef<HTMLDivElement>(null);
  const speaker = useRef(voice);
  const [plain, setPlain] = useState(false);

  // 그리기. 브라우저가 화면을 새로 그릴 때마다 지금 모습을 계산한다.
  useEffect(() => {
    const parent = place.current;
    if (!parent) return;
    // 닫은 캔버스는 다시 쓸 수 없다. 개발 모드의 React는 한 번 닫았다 다시 열어서, 열 때마다 새로 만든다.
    const el = document.createElement("canvas");
    el.className = "absolute inset-0 size-full";
    parent.append(el);
    let puppet: Puppet | null = null;
    let next = 0;
    let before = 0;
    let gone = false;
    let mood: Emotion = "relaxed";
    const fit = () => {
      const scale = Math.min(devicePixelRatio || 1, 2);
      el.width = Math.max(1, Math.round(el.clientWidth * scale));
      el.height = Math.max(1, Math.round(el.clientHeight * scale));
    };
    const watch = new ResizeObserver(fit);
    watch.observe(el);
    fit();
    const loop = (now: number) => {
      next = requestAnimationFrame(loop);
      const dt = before ? (now - before) / 1000 : 1 / 60;
      before = now;
      const said = speaker.current?.now();
      if (said) mood = said.emotion;
      puppet?.draw({
        dt,
        since: said?.at ?? 0,
        speaking: !!said?.sounding,
        level: said?.level ?? 0,
        wide: said?.wide ?? 0,
        emotion: mood,
        gesture: said?.line.gesture ?? "idle",
        noticed: -1,
      });
    };
    createPuppet(el)
      .then((made) => {
        if (gone) return made?.close();
        puppet = made;
        if (made) next = requestAnimationFrame(loop);
        else setPlain(true);
      })
      .catch(() => setPlain(true));
    return () => {
      gone = true;
      cancelAnimationFrame(next);
      watch.disconnect();
      puppet?.close();
      el.remove();
    };
  }, []);

  useEffect(() => {
    speaker.current = voice;
  }, [voice]);

  return (
    <div className="relative size-full overflow-hidden">
      <img
        src={room}
        alt=""
        className="absolute inset-0 size-full object-cover"
      />
      {plain ? (
        <img
          src={still}
          alt="AI 진행자"
          className="absolute inset-0 size-full object-contain object-bottom"
        />
      ) : (
        <div
          ref={place}
          role="img"
          aria-label="AI 진행자"
          className="absolute inset-0"
        />
      )}
    </div>
  );
}
