import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { fetchMe } from "../api/auth";
import { ADDRESSES_KEY, addressesQuery } from "../api/queries";
import { isLeaving } from "../app/leaving";
import { watchSessionChange } from "../auth/sessionSync";

/**
 * 이 사람의 배송지. 다른 탭에서 로그인한 사람이 바뀌었거나 로그인이 풀렸으면 lost에 까닭이 있고, 앞서 받은 것도 주지 않는다.
 *
 * @param memberId 소비자가 아니면 null. 읽지 않는다
 */
export function useAddresses(memberId: number | null) {
  const client = useQueryClient();
  /** 다른 탭에서 로그인이나 로그아웃을 했다. 어느 쪽인지는 서버에 물어 안다. */
  const [changed, setChanged] = useState<
    "checking" | "UNAUTHORIZED" | "FORBIDDEN"
  >();
  const asked = useRef(0);
  const { data, error, refetch } = useQuery({
    ...addressesQuery(memberId ?? 0),
    enabled: memberId !== null && changed === undefined,
  });
  useEffect(
    () =>
      watchSessionChange(() => {
        if (isLeaving()) return;
        // 묻는 동안에도 앞사람의 주소는 바로 숨긴다.
        setChanged("checking");
        void client.cancelQueries({ queryKey: ADDRESSES_KEY });
        client.removeQueries({ queryKey: ADDRESSES_KEY });
        const ask = ++asked.current;
        // 묻지 못했으면 새로 고치면 풀리는 '바뀌었다'로 알린다.
        void fetchMe()
          .then((me): "UNAUTHORIZED" | "FORBIDDEN" =>
            me === null ? "UNAUTHORIZED" : "FORBIDDEN",
          )
          .catch((error: unknown) => {
            console.warn("로그인한 사람을 확인하지 못했어요.", error);
            return "FORBIDDEN" as const;
          })
          .then((found) => {
            if (ask === asked.current) {
              setChanged(found);
            }
          });
      }),
    [client],
  );
  const code = error?.code;
  const lost =
    changed === "checking"
      ? undefined
      : (changed ??
        (code === "UNAUTHORIZED" || code === "FORBIDDEN" ? code : undefined));
  return {
    addresses: changed || lost || memberId === null ? undefined : data,
    error,
    refetch,
    lost,
  };
}
