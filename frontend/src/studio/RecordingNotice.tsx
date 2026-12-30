import { useQuery } from "@tanstack/react-query";
import { broadcastQuery } from "../api/queries";

/** 켜기 전에 녹화한다는 것을 알린다. 지우는 날은 AWS 버킷의 수명 주기 규칙과 같아야 한다. */
export function RecordingNotice({ id }: { id: number }) {
  const { data } = useQuery(broadcastQuery(id));
  if (!data?.recorded) return null;
  return (
    <p className="rounded-sm bg-white/95 px-2 py-1 font-bold text-brand-600">
      이 방송은 녹화돼요 · 종료 후 최대 7일간 누구나 다시 볼 수 있어요.
    </p>
  );
}
