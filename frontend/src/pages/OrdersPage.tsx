import { LinkButton, Notice, PageTitle } from "../ui/parts";

/** 내 주문이 놓일 자리(R-807). 아직 목록이 없어 볼 수 없다는 것만 알린다. */
export function OrdersPage() {
  return (
    <>
      <PageTitle>내 주문</PageTitle>
      <Notice action={<LinkButton to="/">방송 보러 가기</LinkButton>}>
        주문 내역은 아직 여기에서 볼 수 없어요.
      </Notice>
    </>
  );
}
