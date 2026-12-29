import { AiIcon } from "../ui/icons";
import { SoonNote } from "../ui/Soon";

/**
 * AI 매니저가 놓일 자리. 시청자에게는 채팅의 질문에 답이 붙는다는 것을 알리고, 진행하는 사람에게는 AI가 답하지 못한 질문을
 * 모아 준다.
 */
export function AiManager({ host = false }: { host?: boolean }) {
  return (
    <div
      className={`flex items-center gap-2 border-b border-gray-200 px-4 text-body-14 text-gray-500 ${host ? "min-h-11" : "viewer-ai min-h-8 bg-gray-50 lg:min-h-11"}`}
    >
      <AiIcon className="size-5" />
      {host ? (
        <SoonNote feature="R-402">답할 질문</SoonNote>
      ) : (
        <SoonNote feature="R-401">AI 매니저의 답</SoonNote>
      )}
    </div>
  );
}
