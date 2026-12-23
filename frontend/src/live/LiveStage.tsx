import { RefreshCw } from "lucide-react";
import type { ReactNode } from "react";
import { dateTime } from "../components/dateTime";
import type { LivePhase } from "./phase";

type Props = { phase: LivePhase; startsAt?: string };

// 영상이 들어가는 자리. 영상을 보여 줄 수 없는 상태에서는 이유를 대신 보여 준다.
export function LiveStage({ phase, startsAt }: Props) {
  return (
    <div
      role="status"
      className="flex aspect-video max-h-[45dvh] w-full items-center justify-center bg-black p-4 text-center lg:aspect-auto lg:max-h-none lg:min-h-0 lg:flex-1"
    >
      {phase === "live" && (
        <p className="text-sm text-dark-muted">영상 자리 (IVS 플레이어)</p>
      )}
      {phase === "before" && (
        <Message title={startsAt ? dateTime(startsAt) : "방송 전이에요"}>
          시간이 되면 이 화면에서 방송이 시작돼요.
        </Message>
      )}
      {phase === "lost" && (
        <Message
          icon={<RefreshCw size={24} strokeWidth={1.5} aria-hidden />}
          title="방송 연결이 잠시 끊겼어요"
        >
          다시 연결하는 중이에요. 이 화면에서 기다려 주세요.
        </Message>
      )}
      {phase === "ended" && (
        <Message title="방송이 끝났어요">
          소개한 상품은 상품 상세에서 볼 수 있어요.
        </Message>
      )}
    </div>
  );
}

type MessageProps = { icon?: ReactNode; title: string; children: ReactNode };

function Message({ icon, title, children }: MessageProps) {
  return (
    <div className="flex flex-col items-center gap-2">
      {icon}
      <p className="text-xl font-bold lg:text-2xl">{title}</p>
      <p className="text-sm text-dark-muted">{children}</p>
    </div>
  );
}
