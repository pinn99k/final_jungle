import { PageTitle, Todo } from "../ui/parts";

export function LoginPage() {
  return (
    <>
      <PageTitle>로그인</PageTitle>
      <Todo flow="로그인">
        이메일과 비밀번호. 그 전까지는 내 컴퓨터에서 오른쪽 위의 칸으로 누구로
        볼지 고른다
      </Todo>
    </>
  );
}
