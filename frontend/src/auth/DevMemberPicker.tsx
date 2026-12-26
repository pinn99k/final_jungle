import type { ChangeEvent } from "react";
import type { Role } from "../api/auth";
import type { Demo } from "../api/demo";
import { useMember } from "./member";

const ROLE: Record<Role, string> = {
  BUYER: "소비자",
  SHOWHOST: "쇼호스트",
  COMPANY: "기업",
  ADMIN: "운영자",
};

/** 로그인이 만들어질 때까지 쓰는 임시 선택. 내 컴퓨터에서만 보인다. 로그인을 만들면 이 파일을 지운다. */
export function DevMemberPicker({ members }: Pick<Demo, "members">) {
  const member = useMember();

  const choose = (event: ChangeEvent<HTMLSelectElement>) => {
    const id = event.target.value;
    document.cookie = `DEV_MEMBER=${id}; path=/; SameSite=Lax${id ? "" : "; max-age=0"}`;
    // 웹소켓도 새 사람으로 다시 잇도록 화면을 처음부터 연다.
    location.reload();
  };

  return (
    <select
      aria-label="누구로 볼까요"
      value={member?.id ?? ""}
      onChange={choose}
      className="min-h-11 rounded-lg border border-neutral-300 bg-white px-2 text-base"
    >
      <option value="">로그인 안 함</option>
      {members.map(({ id, nickname, role }) => (
        <option key={id} value={id}>
          {nickname} ({ROLE[role]})
        </option>
      ))}
    </select>
  );
}
