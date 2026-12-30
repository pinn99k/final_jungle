import { useContext } from "react";
import type { WarningRecord } from "../api/admin";
import type { ReleasedBy } from "../api/broadcasts";
import { koreanTime } from "../ui/format";
import { FOCUS } from "../ui/parts";

import { WarningContext } from "./warningRecords";
const KIND: Record<WarningRecord["kind"], string> = { PROFANITY: "비속어" };

const RELEASED: Record<ReleasedBy, string> = {
  CORRECTED: "바로잡아서 풀림",
  HOST: "쇼호스트가 직접 풂",
  LOST: "말을 들을 수 없어 저절로 풀림",
  ENDED: "방송이 끝남",
};

/** 이 방송에서 소리를 끄게 한 말. 쇼호스트가 직접 푼 것이 잦으면 운영자가 방송을 끝낼지 정한다. */
export function Warnings({
  broadcastId,
  className = "",
}: {
  broadcastId: number;
  className?: string;
}) {
  const records = useContext(WarningContext);
  if (!records) return null;
  const mine = records.get(broadcastId) ?? [];
  if (mine.length === 0) return null;
  return (
    <details className={`mt-1 basis-full text-body-14 ${className}`}>
      <summary className={`min-h-11 cursor-pointer py-2.5 ${FOCUS}`}>
        걸린 말 {mine.length}번
        {mine.some((each) => !each.releasedAt) && (
          <b className="ml-2 text-danger">지금 소리가 꺼져 있어요</b>
        )}
      </summary>
      <ul className="grid gap-1">
        {mine.map((each, index) => (
          <li key={index}>
            {koreanTime(each.spokenAt)} · {KIND[each.kind]} “{each.word}” ·{" "}
            {each.releasedAt && each.releasedBy
              ? `${koreanTime(each.releasedAt)}에 ${RELEASED[each.releasedBy]}`
              : "아직 풀리지 않음"}
          </li>
        ))}
      </ul>
    </details>
  );
}
