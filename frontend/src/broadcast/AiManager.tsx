import { AiIcon } from "../ui/icons";
import { SoonNote } from "../ui/Soon";

/** AI 매니저가 놓일 자리. 진행하는 사람에게 AI가 답하지 못한 질문을 모아 준다. */
export function AiManager() {
  return (
    <div className="flex min-h-11 items-center gap-2 border-b border-dark-line px-4 text-body-14 text-dark-muted">
      <AiIcon className="size-5" />
      <SoonNote feature="R-402">답할 질문</SoonNote>
    </div>
  );
}
