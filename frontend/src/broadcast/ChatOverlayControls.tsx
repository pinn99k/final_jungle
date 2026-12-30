import { useEffect, useId, useRef, useState } from "react";
import { NextIcon } from "../ui/icons";
import type { useChatOverlay } from "./useChatOverlay";
import "./chatOverlay.css";

type Controls = ReturnType<typeof useChatOverlay>;

export function ChatOverlayControls({ chat }: { chat: Controls }) {
  const id = useId();
  const box = useRef<HTMLDivElement>(null);
  const opener = useRef<HTMLButtonElement>(null);
  const [open, setOpen] = useState(false);
  const { settings, change } = chat;
  const { enabled, side, size, opacity } = settings;

  useEffect(() => {
    if (!open) return;
    const outside = (event: PointerEvent) => {
      if (!box.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("pointerdown", outside);
    return () => document.removeEventListener("pointerdown", outside);
  }, [open]);

  return (
    <div
      className="screen-chat-controls"
      ref={box}
      onBlur={({ currentTarget, relatedTarget }) => {
        if (relatedTarget && !currentTarget.contains(relatedTarget))
          setOpen(false);
      }}
      onKeyDown={(event) => {
        if (event.key === "Escape" && open) {
          event.stopPropagation();
          setOpen(false);
          opener.current?.focus();
        }
      }}
    >
      <button
        type="button"
        className="screen-chat-toggle"
        title={enabled ? "화면 채팅 끄기" : "영상 위에 채팅 띄우기"}
        aria-pressed={enabled}
        onClick={() => {
          change({ enabled: !enabled });
          setOpen(false);
        }}
      >
        <svg
          width="21"
          height="21"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.8"
          strokeLinecap="round"
          strokeLinejoin="round"
          aria-hidden="true"
        >
          <path d="M6.5 18H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2h-7l-5.5 3.5V18Z" />
          <path d="M7.5 9h9m-9 4H13" />
        </svg>
        <span>화면 채팅</span>
      </button>
      <button
        type="button"
        className="screen-chat-options"
        ref={opener}
        aria-label="화면 채팅 설정"
        title="화면 채팅 설정"
        aria-controls={open ? id : undefined}
        aria-expanded={open}
        onClick={() => setOpen(!open)}
      >
        <NextIcon className={open ? "size-4 -rotate-90" : "size-4 rotate-90"} />
      </button>
      {open && (
        <section
          id={id}
          aria-label="화면 채팅 설정"
          className="screen-chat-settings"
        >
          <label className="screen-chat-enable">
            <span>영상 위에 채팅 표시</span>
            <input
              type="checkbox"
              role="switch"
              checked={enabled}
              onChange={(event) => change({ enabled: event.target.checked })}
            />
          </label>
          <fieldset>
            <legend>위치</legend>
            <div>
              {(
                [
                  ["left", "왼쪽"],
                  ["right", "오른쪽"],
                ] as const
              ).map(([value, label]) => (
                <label key={value}>
                  <input
                    type="radio"
                    name={id + "-side"}
                    checked={side === value}
                    onChange={() => change({ side: value })}
                  />
                  {label}
                </label>
              ))}
            </div>
          </fieldset>
          <fieldset>
            <legend>글자 크기</legend>
            <div>
              {(
                [
                  ["small", "작게"],
                  ["medium", "보통"],
                  ["large", "크게"],
                ] as const
              ).map(([value, label]) => (
                <label key={value}>
                  <input
                    type="radio"
                    name={id + "-size"}
                    checked={size === value}
                    onChange={() => change({ size: value })}
                  />
                  {label}
                </label>
              ))}
            </div>
          </fieldset>
          <label className="screen-chat-opacity">
            <span>배경 진하기</span>
            <output aria-hidden="true">{opacity}%</output>
            <input
              type="range"
              min="0"
              max="100"
              step="5"
              aria-label="배경 진하기"
              aria-valuetext={opacity + "%"}
              value={opacity}
              onChange={(event) =>
                change({ opacity: event.target.valueAsNumber })
              }
            />
          </label>
        </section>
      )}
    </div>
  );
}
