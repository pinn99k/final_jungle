import { Button } from "../components/Button";
import { TextField } from "../components/TextField";

// 로그인 API(#95)가 정해지면 버튼을 켜고 제출과 실패 안내를 연결한다.
export function LoginPage() {
  return (
    <section className="flex justify-center p-4 lg:py-16">
      <form
        onSubmit={(event) => event.preventDefault()}
        className="flex w-full max-w-[440px] flex-col gap-6 border border-gray-200 p-6 lg:p-8"
      >
        <h1 className="text-2xl font-bold">로그인</h1>
        <TextField label="이메일" type="email" autoComplete="username" />
        <TextField
          label="비밀번호"
          type="password"
          autoComplete="current-password"
        />
        <Button type="submit" disabled>
          로그인 (준비 중)
        </Button>
      </form>
    </section>
  );
}
