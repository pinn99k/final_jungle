import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useRef } from "react";
import { setSpeechEnabled } from "../api/admin";
import { speechSettingsQuery } from "../api/queries";
import { Button, FOCUS } from "../ui/parts";

export function SpeechControl() {
  const queries = useQueryClient();
  const { data, error, refetch } = useQuery(speechSettingsQuery);
  const saving = useRef(false);
  const change = useMutation({
    mutationFn: setSpeechEnabled,
    networkMode: "always",
    onSuccess: async (saved) => {
      await queries.cancelQueries(speechSettingsQuery);
      queries.setQueryData(speechSettingsQuery.queryKey, saved);
    },
    // 저장한 뒤 응답만 잃었을 수도 있다.
    onSettled: async () => {
      try {
        await queries.invalidateQueries(speechSettingsQuery);
      } finally {
        saving.current = false;
      }
    },
  });

  return (
    <section
      aria-labelledby="speech-title"
      className="mb-6 flex min-h-20 items-center justify-between gap-4 border-y border-gray-200 py-3"
    >
      <div className="min-w-0 break-keep">
        <h2 id="speech-title" className="text-title-16 font-bold">
          전체 방송 음성 욕설 감지
        </h2>
        <p
          id="speech-detail"
          role="status"
          className="mt-1 text-body-14 text-gray-500"
        >
          {error
            ? "설정을 확인하지 못했어요. 다시 불러와 주세요."
            : !data
              ? "설정을 불러오는 중이에요."
              : !data.serverEnabled
                ? "서버의 음성 인식이 꺼져 있어요. 지금은 설정만 저장돼요."
                : data.enabled
                  ? "진행 중인 방송과 새 방송에서 심한 욕설을 감지하면 시청자에게 나가는 소리를 잠시 꺼요."
                  : "진행 중인 방송과 새 방송 모두 음성을 검사하지 않아요."}
        </p>
        {change.isError && (
          <p role="alert" className="mt-1 text-body-14 text-danger">
            변경 결과를 확인하지 못했어요. 현재 설정을 확인하고 다시 시도해
            주세요.
          </p>
        )}
      </div>
      {error ? (
        <Button
          tone="plain"
          className="shrink-0 px-3!"
          onClick={() => refetch()}
        >
          다시 불러오기
        </Button>
      ) : (
        data && (
          <button
            type="button"
            role="switch"
            aria-labelledby="speech-title"
            aria-describedby="speech-detail"
            aria-checked={data.enabled}
            aria-busy={change.isPending}
            disabled={change.isPending}
            onClick={() => {
              if (saving.current) return;
              saving.current = true;
              change.mutate(!data.enabled);
            }}
            className={`group flex min-h-11 min-w-30 shrink-0 cursor-pointer items-center justify-end gap-2 rounded-xl px-2 text-body-14 font-bold hover:bg-gray-50 disabled:cursor-wait disabled:opacity-60 ${FOCUS}`}
          >
            {change.isPending ? "저장 중" : data.enabled ? "켜짐" : "꺼짐"}
            <span
              aria-hidden
              className="flex h-6 w-11 items-center rounded-full bg-gray-500 p-1 group-aria-checked:bg-brand-600"
            >
              <span className="size-4 rounded-full bg-white group-aria-checked:translate-x-5 motion-safe:transition-transform" />
            </span>
          </button>
        )
      )}
    </section>
  );
}
