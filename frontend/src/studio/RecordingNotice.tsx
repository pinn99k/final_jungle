import { useQuery } from "@tanstack/react-query";
import { broadcastQuery } from "../api/queries";

/** 켜기 전에 녹화한다는 것을 알린다. 지우는 날은 AWS 버킷의 수명 주기 규칙과 같아야 한다. */
export function RecordingNotice({ id }: { id: number }) {
  const { data } = useQuery(broadcastQuery(id));
  if (!data?.recorded) return null;
  return (
    <p className="rounded-sm bg-black/80 px-2 py-1">
      녹화되고 7일 뒤 지워져요.
    </p>
  );
}
