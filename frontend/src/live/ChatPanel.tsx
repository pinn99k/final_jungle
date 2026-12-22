import { Link } from "react-router";
import { useLiveStore } from "./store";

export function ChatPanel() {
  const chats = useLiveStore((state) => state.chats);
  return (
    <section
      aria-label="채팅"
      className="flex min-h-0 flex-1 flex-col bg-dark-panel"
    >
      <ul className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto p-4 text-sm">
        {chats.map((chat) => (
          <li key={chat.id}>
            <b className="mr-2 text-brand-400">{chat.name}</b>
            {chat.text}
          </li>
        ))}
        {chats.length === 0 && (
          <li className="text-dark-muted">아직 채팅이 없어요.</li>
        )}
      </ul>
      <Link
        to="/login"
        className="flex min-h-14 items-center border-t border-dark-line px-4 pb-[env(safe-area-inset-bottom)] text-sm text-dark-muted"
      >
        로그인하고 채팅 쓰기
      </Link>
    </section>
  );
}
