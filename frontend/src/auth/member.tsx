import {
  createContext,
  type ReactNode,
  useContext,
  useEffect,
  useState,
} from "react";
import { fetchMe, type Member } from "../api/auth";

/** undefined는 아직 확인하는 중, null은 로그인하지 않은 사람. */
type MemberState = Member | null | undefined;

const MemberContext = createContext<MemberState>(undefined);

export function MemberProvider({ children }: { children: ReactNode }) {
  const [member, setMember] = useState<MemberState>();

  useEffect(() => {
    // 확인하지 못해도 방송은 로그인 없이 볼 수 있으므로 비로그인으로 시작한다.
    fetchMe().then(setMember, () => setMember(null));
  }, []);

  return <MemberContext value={member}>{children}</MemberContext>;
}

/** 지금 이 화면을 쓰는 사람. 화면을 꾸밀 때만 쓴다. 할 수 있는 일인지는 서버가 다시 확인한다. */
export const useMember = () => useContext(MemberContext);
