import { type QueryClient, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { useMatch } from "react-router";
import { logout, type Member } from "../api/auth";
import { endBroadcast, type MyBroadcast } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { broadcastQuery, myBroadcastsQuery } from "../api/queries";
import { Button } from "../ui/parts";

/**
 * 로그아웃. 켜 둔 방송이 있으면 먼저 묻는다. 로그인이 풀려도 방송은 끝나지 않는데, 풀린 뒤에는 끝낼 수도 없다.
 */
export function LogoutButton({
  member,
  className,
}: {
  member: Member;
  className: string;
}) {
  const queries = useQueryClient();
  const studio = useMatch("/studio/:id");
  const opener = useRef<HTMLButtonElement>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  // 물을 것이 있을 때만 있다. "unknown"은 켜 둔 방송이 있는지 읽지 못한 것이다.
  const [asked, setAsked] = useState<MyBroadcast[] | "unknown">();
  const live = Array.isArray(asked) ? asked : [];
  const unknown = asked === "unknown";
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const [expired, setExpired] = useState(false);

  // 버튼을 누를 수 있게 된 뒤에 열어야 초점이 첫 버튼으로 간다.
  useEffect(() => {
    if (asked && !busy && !dialog.current?.open) {
      dialog.current?.showModal();
    }
  }, [asked, busy]);

  const run = async (work: () => Promise<void>, failure: string) => {
    setBusy(true);
    setError(undefined);
    try {
      await work();
    } catch (reason) {
      // 창이 떠 있는 사이 다른 창에서 로그아웃했다. 다시 눌러도 되지 않는다.
      const gone = (reason as ApiError).code === "UNAUTHORIZED";
      setExpired(gone);
      setError(
        gone ? "로그인이 풀렸어요. 다시 로그인해 방송을 끝내 주세요." : failure,
      );
    }
    setBusy(false);
  };

  const leave = async () => {
    await logout();
    // 내 주문 같은 것이 화면에 남지 않고 웹소켓도 새로 잇도록 처음부터 연다.
    location.reload();
  };

  const ask = () =>
    run(async () => {
      // 읽지 못했다고 로그아웃을 막지는 않는다. 함께 쓰는 컴퓨터에 로그인을 남기고 떠나게 된다.
      const mine = await hosting(queries, member).catch(
        () => "unknown" as const,
      );
      if (mine !== "unknown" && mine.length === 0) return leave();
      if (mine === "unknown" && unknown) setError("아직 확인하지 못했어요.");
      setAsked(mine);
    }, "로그아웃하지 못했어요. 다시 눌러 주세요.");

  const endAndLeave = () =>
    run(async () => {
      for (const { id } of live) {
        await endBroadcast(id);
        // 진행 화면이 끝난 것을 알아야, 새로 열 때 브라우저가 '나갈까요?'라고 막지 않는다.
        await queries.invalidateQueries(broadcastQuery(id));
      }
      await leave();
    }, "방송을 끝내고 로그아웃하지 못했어요. 다시 눌러 주세요.");

  // 이 창에서 보내고 있는 방송은 켜 둔 채 나가면 시청자의 영상이 멈춘다.
  const sendingHere = live.some(({ id }) => studio?.params.id === `${id}`);
  const alert = error && (
    <p
      role="alert"
      className="w-full pb-2 text-right text-body-14 text-danger dark:text-dark-danger"
    >
      {error}
    </p>
  );
  return (
    <>
      <button
        ref={opener}
        type="button"
        className={className}
        onClick={ask}
        disabled={busy}
      >
        로그아웃
      </button>
      {!asked && alert}
      <dialog
        ref={dialog}
        aria-labelledby="logout-title"
        onClose={() => {
          setAsked(undefined);
          setError(undefined);
          setExpired(false);
          // 여는 동안 버튼이 꺼져 있어서 브라우저가 돌려보낼 곳을 모른다.
          opener.current?.focus();
        }}
        // 끝내는 중에 닫으면 로그아웃되는 것을 모르고 놀란다.
        onCancel={(event) => busy && event.preventDefault()}
        onClick={({ target, currentTarget }) =>
          !busy && target === currentTarget && currentTarget.close()
        }
        className="m-auto max-w-120 bg-white text-gray-900 shadow-float backdrop:bg-black/45 dark:bg-dark-panel dark:text-dark-text dark:backdrop:bg-black/60"
      >
        <div className="p-6">
          <h2 id="logout-title" className="mb-2 text-heading-20 font-bold">
            {unknown
              ? "켜 둔 방송이 있는지 확인하지 못했어요"
              : "방송을 끝내고 로그아웃할까요?"}
          </h2>
          {!unknown && (
            <ul className="mb-2 text-body-15 font-bold wrap-anywhere">
              {live.map(({ id, title }) => (
                <li key={id}>{title}</li>
              ))}
            </ul>
          )}
          <p className="mb-6 text-body-14 break-keep">
            {unknown
              ? "켜 둔 방송이 있으면 로그아웃해도 켜진 채로 남아요."
              : "로그아웃만 하면 방송이 켜진 채로 남아요. 끝난 방송은 다시 켤 수 없어요."}
            {!unknown &&
              !sendingHere &&
              " 다른 기기에서 방송하고 있을 때만 켜 둔 채 로그아웃하세요."}
          </p>
          {alert}
          <div className="flex flex-wrap justify-end gap-2">
            <Button
              tone="plain"
              disabled={busy}
              onClick={() => dialog.current?.close()}
            >
              취소
            </Button>
            {!sendingHere && (
              <Button
                tone="plain"
                disabled={busy}
                onClick={() =>
                  run(leave, "로그아웃하지 못했어요. 다시 눌러 주세요.")
                }
              >
                {unknown ? "그래도 로그아웃" : "켜 둔 채 로그아웃"}
              </Button>
            )}
            {unknown ? (
              <Button disabled={busy} onClick={ask}>
                다시 확인하기
              </Button>
            ) : expired ? (
              <Button onClick={() => location.assign("/login")}>
                다시 로그인하기
              </Button>
            ) : (
              <Button tone="danger" disabled={busy} onClick={endAndLeave}>
                끝내고 로그아웃
              </Button>
            )}
          </div>
        </div>
      </dialog>
    </>
  );
}

/** 이 사람이 진행하면서 켜 둔 방송. 다른 창이나 기기에서 켰을 수 있어 서버에 새로 묻는다. */
async function hosting(queries: QueryClient, { id, role }: Member) {
  if (role !== "SHOWHOST" && role !== "COMPANY") return [];
  try {
    const mine = await queries.fetchQuery({
      ...myBroadcastsQuery,
      staleTime: 0,
    });
    return mine.filter(
      ({ status, hostId }) => status === "LIVE" && hostId === id,
    );
  } catch (error) {
    // 이미 풀린 로그인이면 물을 것 없이 화면만 새로 연다.
    if ((error as ApiError).code === "UNAUTHORIZED") return [];
    throw error;
  }
}
