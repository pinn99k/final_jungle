import type { ReactNode } from "react";
import { useLiveStore } from "./store";

type Props = {
  /** 입력 자리. 볼 수만 있는 화면이면 비운다. */
  footer?: ReactNode;
};

export function ChatPanel({ footer }: Props) {
  const chats = useLiveStore((state) => state.chats);
  return (
    <section
      aria-label="채팅"
      className="flex min-h-0 flex-1 flex-col bg-dark-panel"
    >
      <ul className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto p-4 text-sm">
        {chats.map((chat) => (
          <li key={chat.id} className="break-words">
            <b className="mr-2 text-brand-400">{chat.name}</b>
            {chat.text}
          </li>
        ))}
        {chats.length === 0 && (
          <li className="text-dark-muted">아직 채팅이 없어요.</li>
        )}
      </ul>
      {footer && (
        <div className="flex min-h-14 items-center border-t border-dark-line px-4 pb-[env(safe-area-inset-bottom)] text-sm text-dark-muted">
          {footer}
        </div>
      )}
    </section>
  );
}
