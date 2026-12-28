import { useMember } from "../auth/member";
import { LinkButton, PageTitle, Todo } from "../ui/parts";

export function AdminPage() {
  const member = useMember();
  return (
    <>
      <PageTitle
        action={
          member?.role === "ADMIN" && (
            <LinkButton to="/broadcasts/comparison">성과 비교</LinkButton>
          )
        }
      >
        운영
      </PageTitle>
      <Todo flow="플로우 3. 위험한 말이 나오면 방송 끝내기">
        방송 끝내기, 끝난 방송과 이유
      </Todo>
    </>
  );
}
