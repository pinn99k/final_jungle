import { fetchDemo } from "../api/demo";
import { LinkButton, PageTitle, Todo } from "../ui/parts";
import { useLoad } from "../ui/useLoad";

export function HomePage() {
  const { data: demo } = useLoad(fetchDemo);
  return (
    <>
      <PageTitle>첫 화면</PageTitle>
      <Todo flow="플로우 9. 문장으로 방송 찾기">찾는 칸과 결과</Todo>
      <Todo flow="플로우 1. 방송 켜고 보기">방송 중인 방송 목록</Todo>
      {demo && (
        <LinkButton to={`/broadcasts/${demo.broadcastId}`}>
          시연 방송 들어가기
        </LinkButton>
      )}
    </>
  );
}
