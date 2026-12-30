import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { timelineKeyQuery } from "../api/queries";
import {
  deleteTimelineKey,
  saveTimelineKey,
  readCaptions,
  type Caption,
} from "../api/timeline";
import { elapsed } from "../ui/format";
import { Button, FOCUS } from "../ui/parts";

const inputStyle = `min-h-11 min-w-0 rounded-xl border border-gray-300 bg-white px-3 text-body-15 ${FOCUS}`;

export function TimelineAdmin() {
  const client = useQueryClient();
  const {
    data: active,
    error,
    isFetchedAfterMount,
    refetch,
  } = useQuery(timelineKeyQuery);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  async function change(value?: string) {
    if (
      active &&
      !window.confirm(
        value
          ? "기존 키 대신 새 키를 사용할까요?"
          : "모든 방송의 AI 분석을 중지하고 키 삭제를 예약할까요?",
      )
    )
      return;
    setBusy(true);
    setMessage("");
    try {
      if (value) await saveTimelineKey(value);
      else await deleteTimelineKey();
      setMessage(
        value
          ? "키를 저장했어요."
          : "사용을 중지했어요. AWS에 삭제를 요청한 뒤 7일간 복구할 수 있어요.",
      );
    } catch {
      setMessage("변경을 확인하지 못했어요. 등록 상태를 다시 확인해 주세요.");
    } finally {
      await client.invalidateQueries({ queryKey: timelineKeyQuery.queryKey });
      setBusy(false);
    }
  }
  return (
    <section className="mt-8 border-t border-gray-200 pt-5">
      <h2 className="text-heading-20 font-extrabold">AI 타임라인</h2>
      <div className="mt-4 flex flex-wrap items-center gap-3">
        <h3 className="font-bold">Ollama API 키</h3>
        <span className="text-body-14 font-semibold text-gray-500">
          {error
            ? "상태 확인 실패"
            : !isFetchedAfterMount
              ? "확인 중"
              : active
                ? "등록됨"
                : "미등록"}
        </span>
        {error && (
          <Button tone="plain" onClick={() => refetch()}>
            다시 확인
          </Button>
        )}
      </div>
      <p className="mt-1 text-body-14 text-gray-500">
        키는 AWS Secrets Manager에 보관해요. 등록 후에는 다시 볼 수 없어요.
      </p>
      <form
        className="mt-3 flex max-w-2xl flex-wrap gap-2"
        autoComplete="off"
        onSubmit={(e) => {
          e.preventDefault();
          const field = e.currentTarget.elements.namedItem(
            "credential",
          ) as HTMLInputElement;
          const value = field.value;
          field.value = "";
          if (value) void change(value);
        }}
      >
        <input
          className={inputStyle + " flex-1 basis-52"}
          name="credential"
          aria-label="새 Ollama API 키"
          type="password"
          autoComplete="new-password"
          minLength={16}
          maxLength={480}
          required
          placeholder="새 키 입력"
          disabled={busy || !isFetchedAfterMount || !!error}
        />
        <Button
          type="submit"
          disabled={busy || !isFetchedAfterMount || !!error}
        >
          {active ? "키 교체" : "키 등록"}
        </Button>
        {active && (
          <Button
            tone="plain"
            className="text-danger!"
            disabled={busy}
            onClick={() => change()}
          >
            키 삭제
          </Button>
        )}
      </form>
      <p className="mt-2 text-body-14" role="status">
        {message}
      </p>
      <CaptionAccess />
    </section>
  );
}

function CaptionAccess() {
  const [lines, setLines] = useState<Caption[]>();
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  return (
    <div className="mt-6">
      <h3 className="font-bold">마스킹 자막 조회</h3>
      <p className="mt-1 text-body-14 text-gray-500">
        방송 번호와 조회 사유, 조회자, 시각이 기록돼요. 7일이 지난 자막은 볼 수
        없어요.
      </p>
      <form
        className="mt-3 flex flex-wrap gap-2"
        onChange={() => setLines(undefined)}
        onSubmit={async (e) => {
          e.preventDefault();
          const fields = new FormData(e.currentTarget);
          setBusy(true);
          setFailed(false);
          setLines(undefined);
          try {
            setLines(
              await readCaptions(
                Number(fields.get("broadcast")),
                String(fields.get("reason")),
              ),
            );
          } catch {
            setFailed(true);
          } finally {
            setBusy(false);
          }
        }}
      >
        <input
          disabled={busy}
          name="broadcast"
          className={inputStyle + " w-36"}
          aria-label="방송 번호"
          placeholder="방송 번호"
          type="number"
          min={1}
          required
        />
        <select
          disabled={busy}
          className={inputStyle}
          name="reason"
          aria-label="조회 사유"
          defaultValue=""
          required
        >
          <option value="" disabled>
            조회 사유
          </option>
          <option value="REPORT">신고 확인</option>
          <option value="DISPUTE">분쟁 처리</option>
          <option value="RECOVERY">장애 복구</option>
        </select>
        <Button tone="plain" disabled={busy} type="submit">
          자막 조회
        </Button>
        {lines && (
          <Button tone="plain" onClick={() => setLines(undefined)}>
            자막 닫기
          </Button>
        )}
      </form>
      {failed && (
        <p role="alert">자막을 불러오지 못했어요. 방송 번호를 확인해 주세요.</p>
      )}
      {lines &&
        (lines.length ? (
          <ol className="mt-3 max-h-64 divide-y divide-gray-200 overflow-y-auto">
            {lines.map((line, index) => (
              <li
                key={index}
                className="flex gap-3 py-2 text-body-14 wrap-anywhere"
              >
                <time className="shrink-0 font-bold tabular-nums">
                  {elapsed(line.offsetMs)}
                </time>
                {line.maskedText}
              </li>
            ))}
          </ol>
        ) : (
          <p role="status">보관 중인 자막이 없어요.</p>
        ))}
    </div>
  );
}
