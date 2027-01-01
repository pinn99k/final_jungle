import {
  createContext,
  type ReactNode,
  useCallback,
  useContext,
  useEffect,
  useState,
} from "react";
import { fetchMe, type Member } from "../api/auth";
import { isLeaving, isOnAir, leaveWithoutAsking } from "../app/leaving";
import {
  notifyNicknameChanged,
  watchNicknameChange,
  watchWithdrawal,
} from "./sessionSync";

/** undefined는 아직 확인하는 중, null은 로그인하지 않은 사람. */
type MemberState = Member | null | undefined;

const MemberContext = createContext<MemberState>(undefined);
const RenameContext = createContext<(nickname: string) => void>(() => {});

export function MemberProvider({ children }: { children: ReactNode }) {
  const [member, setMember] = useState<MemberState>();

  useEffect(() => {
    let asked = 0;
    let shown = 0;
    const read = (onFailure: () => void) => {
      const turn = ++asked;
      fetchMe().then(
        (now) => {
          // 탭을 여는 사이나 잇달아 바꿀 때 먼저 물은 답이 늦게 올 수 있다. 나중에 물은 것을 이미 보였으면 버린다.
          if (turn < shown) return;
          shown = turn;
          setMember((old) => {
            if (old === undefined) return now;
            // 계정이 바뀐 것은 세션을 지켜보는 화면이 다룬다. 여기서는 같은 사람의 이름만 맞춘다.
            return old && old.id === now?.id
              ? { ...old, nickname: now.nickname }
              : old;
          });
        },
        () => {
          if (turn >= shown) onFailure();
        },
      );
    };
    // 확인하지 못해도 방송은 로그인 없이 볼 수 있으므로 비로그인으로 시작한다.
    read(() => setMember((old) => old ?? null));
    // 읽지 못하면 전의 이름이 남고, 새로 고치면 맞는다. 저장할 때는 서버가 다시 확인한다.
    const stop = watchNicknameChange(() => read(() => {}));
    // 탈퇴한 사람의 이름과 읽어 둔 것이 남지 않게 다른 탭을 처음부터 연다. 탈퇴한 탭은 이미 옮겨 가는 중이고,
    // 영상을 보내는 탭은 끊지 않는다.
    const stopWithdrawal = watchWithdrawal(() => {
      if (isLeaving() || isOnAir()) return;
      leaveWithoutAsking(() => location.reload());
    });
    return () => {
      stop();
      stopWithdrawal();
      // 개발 모드에서는 이 효과가 두 번 돈다. 먼저 돈 쪽이 물은 것은 답이 와도, 실패해도 쓰지 않는다.
      shown = Infinity;
    };
  }, []);

  const rename = useCallback((nickname: string) => {
    setMember((old) => old && { ...old, nickname });
    notifyNicknameChanged();
  }, []);

  return (
    <RenameContext value={rename}>
      <MemberContext value={member}>{children}</MemberContext>
    </RenameContext>
  );
}

/** 지금 이 화면을 쓰는 사람. 화면을 꾸밀 때만 쓴다. 할 수 있는 일인지는 서버가 다시 확인한다. */
export const useMember = () => useContext(MemberContext);

/** 닉네임을 바꾼 뒤에 이 탭과 다른 탭의 내 정보 메뉴에도 새 이름을 보인다. */
export const useRename = () => useContext(RenameContext);
