import {
  createContext,
  type ReactNode,
  useCallback,
  useContext,
  useEffect,
  useRef,
  useState,
} from "react";
import { fetchMe, type Member } from "../api/auth";
import { notifyNicknameChanged, watchNicknameChange } from "./sessionSync";

/** undefined는 아직 확인하는 중, null은 로그인하지 않은 사람. */
type MemberState = Member | null | undefined;

const MemberContext = createContext<MemberState>(undefined);
const RenameContext = createContext<(nickname: string) => void>(() => {});

export function MemberProvider({ children }: { children: ReactNode }) {
  const [member, setMember] = useState<MemberState>();

  useEffect(() => {
    // 확인하지 못해도 방송은 로그인 없이 볼 수 있으므로 비로그인으로 시작한다.
    fetchMe().then(setMember, () => setMember(null));
  }, []);

  const latest = useRef(0);
  useEffect(
    () =>
      watchNicknameChange(() => {
        const turn = ++latest.current;
        fetchMe().then(
          (now) => {
            // 두 탭에서 잇달아 바꾸면 먼저 물은 답이 늦게 올 수 있다. 마지막에 물은 것만 쓴다.
            if (turn !== latest.current || !now) return;
            // 계정이 바뀐 것은 세션을 지켜보는 화면이 다룬다. 여기서는 같은 사람의 이름만 맞춘다.
            setMember((old) =>
              old?.id === now.id ? { ...old, nickname: now.nickname } : old,
            );
          },
          // 읽지 못하면 전의 이름이 남고, 새로 고치면 맞는다. 저장할 때는 서버가 다시 확인한다.
          () => {},
        );
      }),
    [],
  );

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
