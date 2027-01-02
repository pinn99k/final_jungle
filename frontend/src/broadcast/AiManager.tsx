import { AiIcon } from "../ui/icons";
import { SoonNote } from "../ui/Soon";

/** 판매자 문의함은 송출 제어판에서 기업에만 보인다. */
export function AiManager({ host = false }: { host?: boolean }) {
  if (host) return null;
  return (
    <div className="ai-unavailable viewer-ai flex min-h-8 items-center px-4 text-body-14 text-gray-500 lg:min-h-10">
      <AiIcon className="size-4" />
      <SoonNote feature="R-401">AI 답변 준비 중</SoonNote>
    </div>
  );
}
