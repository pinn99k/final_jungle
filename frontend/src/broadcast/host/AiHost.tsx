import { useEffect, useRef, useState } from "react";
import type { HostLine } from "../../api/hostLines";
import room from "./art/room.webp";
import still from "./art/still.webp";
import { fromSound, fromText, lipsAt, type Lips } from "./lips";
import { createPuppet, type Puppet } from "./puppet";

type Speech = { lips: Lips; line: HostLine };

/**
 * AI 진행자. 부모 칸을 가득 채운다. 소리는 AiHostStage가 틀고, 여기서는 움직이기만 한다.
 * 한마디가 바뀌면 하던 말을 끊고 새로 말하고, null이면 숨 쉬며 기다린다.
 */
export function AiHost({
  line,
  noticedAt = null,
}: {
  line: HostLine | null;
  muted: boolean;
  /** 손님의 글을 알아챈 때(ms). 바뀌면 하던 말을 이어 가며 채팅 쪽을 힐끗 본다. */
  noticedAt?: number | null;
}) {
  const place = useRef<HTMLDivElement>(null);
  const speech = useRef<Speech | null>(null);
  const noticed = useRef(noticedAt);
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
      const said = speech.current;
      const since = said ? (Date.now() - said.line.startedAt) / 1000 : 0;
      const speaking = !!said && since >= 0 && since < said.lips.seconds;
      puppet?.draw({
        dt,
        since,
        speaking,
        ...(speaking ? lipsAt(said.lips, since) : { level: 0, wide: 0 }),
        emotion: said?.line.emotion ?? "relaxed",
        gesture: speaking ? said.line.gesture : "idle",
        noticed: noticed.current ? (Date.now() - noticed.current) / 1000 : -1,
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
    noticed.current = noticedAt;
  }, [noticedAt]);

  // 새 한마디를 받으면 입을 언제 얼마나 벌릴지 정한다.
  const id = line?.id;
  useEffect(() => {
    if (!line) {
      speech.current = null;
      return;
    }
    let over = false;
    speech.current = {
      line,
      lips: fromText(line.text, line.durationMs / 1000),
    };
    // 소리 파일이 있으면 받는 대로 소리에 맞춘 입으로 바꾼다. 못 받으면 글자에 맞춘 입을 그대로 쓴다.
    if (line.audioUrl)
      lipsOf(line.audioUrl).then(
        (lips) => {
          if (!over) speech.current = { line, lips };
        },
        () => {},
      );
    return () => {
      over = true;
    };
    // 같은 말을 다시 읽어 와도 처음부터 다시 하지 않게 번호로만 가린다.
    // oxlint-disable-next-line react-hooks/exhaustive-deps
  }, [id]);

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

async function lipsOf(url: string) {
  const answer = await fetch(url);
  if (!answer.ok) throw new Error(`소리 ${answer.status}`);
  // 소리를 내지 않고 풀기만 하므로, 손님이 화면을 누르기 전에도 된다.
  const sound = await new OfflineAudioContext(1, 1, 24_000).decodeAudioData(
    await answer.arrayBuffer(),
  );
  return fromSound(sound.getChannelData(0), sound.sampleRate);
}
