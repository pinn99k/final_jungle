import { PageTitle, Todo } from "../ui/parts";

/** 쇼호스트와 기업이 자기 방송을 고르는 화면. */
export function StudioPage() {
  return (
    <>
      <PageTitle>내 방송</PageTitle>
      <Todo flow="플로우 1. 방송 켜고 보기">
        내가 맡은 방송 목록. 누르면 방송 진행 화면으로 간다
      </Todo>
      <Todo flow="플로우 10. 상품 올리고 방송 예약하기">방송 예약</Todo>
    </>
  );
}
