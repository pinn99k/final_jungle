import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { logout, type Member } from "../api/auth";
import {
  endBroadcast,
  fetchMyBroadcasts,
  type MyBroadcast,
} from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { broadcastQuery } from "../api/queries";
import { Button } from "../ui/parts";
import { leaveWithoutAsking, sendingBroadcast } from "./leaving";

/**
 * 물을 것. 목록은 켜 둔 방송이고, 다 끝냈으면 비어 있다. "unknown"은 읽지 못한 것, "gone"은 다른 창에서 로그인이
 * 풀렸거나 다른 계정으로 바뀐 것이다. "guest"는 다시 들어올 수 없는 임시 계정(#485)이다.
 */
type Asked = MyBroadcast[] | "unknown" | "gone" | "guest";

/** 로그인이 풀렸거나, 지금 로그인한 사람의 방송이 아니라는 답. */
const NOT_MINE = new Set(["UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND"]);

/**
 * 로그아웃. 임시 계정이거나 켜 둔 방송이 있으면 먼저 묻는다. 로그인이 풀려도 방송은 끝나지 않는데, 풀린 뒤에는 끝낼 수도 없다.
 */
export function LogoutButton({
  member,
  className,
}: {
  member: Member;
  className: string;
}) {
  const queries = useQueryClient();
  const opener = useRef<HTMLButtonElement>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const [asked, setAsked] = useState<Asked>();
  const live = Array.isArray(asked) ? asked : [];
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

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
    } catch {
      setError(failure);
    }
    setBusy(false);
  };

  const leave = async () => {
    await logout();
    // 내 주문 같은 것이 화면에 남지 않고 웹소켓도 새로 잇도록 처음부터 연다.
    leaveWithoutAsking(() => location.reload());
  };

  const ask = () =>
    run(async () => {
      if (member.expiresAt) return setAsked("guest");
      const all = await hosting(member);
      // 방송은 끝나도 목록에 남는다. 진행 중인 방송이 아예 없으면 다른 계정으로 바뀐 것이다.
      const here = sendingBroadcast();
      if (
        Array.isArray(all) &&
        all.some(({ id, status }) => id === here && status === "SCHEDULED")
      ) {
        setError("방송 시작 여부를 확인한 뒤 다시 눌러 주세요.");
        return;
      }
      const lost =
        Array.isArray(all) && here && !all.some(({ id }) => id === here);
      const mine = Array.isArray(all)
        ? all.filter(({ status }) => status === "LIVE")
        : all;
      if (here && (mine === "gone" || lost)) return setAsked("gone");
      // 이미 풀린 로그인이면 물을 것 없이 화면만 새로 연다.
      if (mine === "gone" || mine.length === 0) {
        if (asked) setAsked([]);
        return leave();
      }
      if (mine === "unknown" && asked === "unknown") {
        setError("아직 확인하지 못했어요.");
      }
      setAsked(mine);
    }, "로그아웃하지 못했어요. 다시 눌러 주세요.");

  const endAndLeave = () =>
    run(async () => {
      for (const [index, { id }] of live.entries()) {
        try {
          await endBroadcast(id);
        } catch (reason) {
          // 다시 눌러도 되지 않는다.
          if (NOT_MINE.has((reason as ApiError).code)) return setAsked("gone");
          throw reason;
        }
        // 뒤의 것이 실패하면 남은 것만 다시 묻는다.
        setAsked(live.slice(index + 1));
        await queries.invalidateQueries(broadcastQuery(id));
      }
      await leave();
    }, "끝까지 하지 못했어요. 다시 눌러 주세요.");

  const current = sendingBroadcast();
  const sendingHere = live.some(({ id }) => id === current);
  const { title, body } = words(asked, sendingHere, current !== undefined);
  const alert = error && (
    <p role="alert" className="w-full pb-2 text-right text-body-14 text-danger">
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
        aria-busy={busy}
      >
        로그아웃
      </button>
      {!asked && error && <div className="px-3">{alert}</div>}
      <dialog
        ref={dialog}
        aria-labelledby="logout-title"
        onClose={() => {
          // 로그인이 풀렸는데 이름과 개인 화면이 남지 않게 한다. 영상을 보내는 중이면 멈추지 않게 둔다.
          if (asked === "gone" && !sendingBroadcast()) return location.reload();
          setAsked(undefined);
          setError(undefined);
          // 여는 동안 버튼이 꺼져 있어서 브라우저가 돌려보낼 곳을 모른다.
          opener.current?.focus();
        }}
        // 끝내는 중에 닫으면 로그아웃되는 것을 모르고 놀란다.
        onCancel={(event) => busy && event.preventDefault()}
        onClick={({ target, currentTarget }) =>
          !busy && target === currentTarget && currentTarget.close()
        }
        className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-2xl bg-white text-gray-900 shadow-float backdrop:bg-black/45"
      >
        <div className="p-6">
          <h2 id="logout-title" className="mb-2 text-heading-20 font-bold">
            {title}
          </h2>
          {live.length > 0 && (
            <ul className="mb-2 text-body-15 font-bold wrap-anywhere">
              {live.map(({ id, title }) => (
                <li key={id}>{title}</li>
              ))}
            </ul>
          )}
          <p aria-live="polite" className="mb-6 text-body-14 break-keep">
            {body}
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
            {asked === "gone" ? (
              <Button
                onClick={() =>
                  leaveWithoutAsking(() => location.assign("/login"))
                }
              >
                다시 로그인하기
              </Button>
            ) : (
              <>
                {!sendingHere && (
                  <Button
                    tone="plain"
                    disabled={busy}
                    onClick={() =>
                      run(leave, "로그아웃하지 못했어요. 다시 눌러 주세요.")
                    }
                  >
                    {live.length > 0
                      ? "켜 둔 채 로그아웃"
                      : asked === "unknown"
                        ? "그래도 로그아웃"
                        : "로그아웃"}
                  </Button>
                )}
                {asked === "unknown" && (
                  <Button disabled={busy} onClick={ask}>
                    다시 확인하기
                  </Button>
                )}
                {live.length > 0 && (
                  <Button tone="danger" disabled={busy} onClick={endAndLeave}>
                    끝내고 로그아웃
                  </Button>
                )}
              </>
            )}
          </div>
        </div>
      </dialog>
    </>
  );
}

function words(asked: Asked | undefined, sendingHere: boolean, onAir: boolean) {
  if (asked === "guest") {
    return {
      title: "임시 계정에서 로그아웃할까요?",
      body: "로그아웃하면 이 계정으로 다시 들어올 수 없고, 주문도 볼 수 없어요.",
    };
  }
  if (asked === "gone") {
    return {
      title: "로그인이 풀렸거나 다른 계정으로 바뀌었어요",
      body: onAir
        ? "이 방송은 아직 켜져 있어요. 다시 로그인해 끝내 주세요. 로그인하러 가면 시청자의 영상이 멈춰요."
        : "켜 둔 방송이 있으면 켜진 채로 남아 있어요. 다시 로그인해 끝내 주세요.",
    };
  }
  if (asked === "unknown") {
    return {
      title: "켜 둔 방송이 있는지 확인하지 못했어요",
      body: onAir
        ? "로그아웃하면 시청자의 영상이 멈추고 방송은 켜진 채로 남아요."
        : "켜 둔 방송이 있으면 로그아웃해도 켜진 채로 남아요.",
    };
  }
  if (asked?.length === 0) {
    return { title: "켜 둔 방송이 없어요", body: "이제 로그아웃할 수 있어요." };
  }
  const body =
    "로그아웃만 하면 방송이 켜진 채로 남아요. 끝난 방송은 다시 켤 수 없어요.";
  return {
    title: "방송을 끝내고 로그아웃할까요?",
    body: sendingHere
      ? body
      : `${body} 다른 기기에서 방송하고 있을 때만 켜 둔 채 로그아웃하세요.`,
  };
}

/** 이 사람이 진행하는 방송. AI가 진행하는 방송은 로그아웃해도 이어지므로 뺀다. 끝난 것도 들어 있다. 다른 창이나 기기에서 켰을 수 있어 서버에 새로 묻는다. */
async function hosting({ id, role }: Member): Promise<Asked> {
  if (role !== "SHOWHOST" && role !== "COMPANY") return [];
  try {
    // 진행 화면과 같은 보관함을 쓰지 않는다. 실패가 그 화면에 전해지지 않게 하고, 거듭 다시 읽느라 늦지 않게 한다.
    const mine = await fetchMyBroadcasts();
    return mine.filter(({ hostId, ai }) => hostId === id && !ai);
  } catch (error) {
    // 읽지 못했다고 로그아웃을 막지는 않는다. 함께 쓰는 컴퓨터에 로그인을 남기고 떠나게 된다.
    return NOT_MINE.has((error as ApiError).code) ? "gone" : "unknown";
  }
}
