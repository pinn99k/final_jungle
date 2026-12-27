import { LinkButton } from "../ui/parts";
import { useFromHere } from "./useFromHere";

/** 로그인해야 볼 수 있는 화면에 두는 버튼. */
export function LoginLink() {
  return (
    <LinkButton to="/login" state={useFromHere()} tone="primary">
      로그인
    </LinkButton>
  );
}
