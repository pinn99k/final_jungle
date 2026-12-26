import type { FC } from "react";
import type { Broadcast } from "../api/broadcasts";
import type { Live } from "../live/useLive";
import { Todo } from "../ui/parts";

type Props = { broadcast: Broadcast; live: Live };

/** 상품 자리. */
export const ProductArea: FC<Props> = () => (
  <section aria-label="상품">
    <Todo flow="플로우 4. 방송 보면서 사기">
      상품 정보, 남은 수량, 구매 버튼
    </Todo>
    <Todo flow="플로우 7. 손동작으로 방송 진행하기">
      쇼호스트가 넘기면 지금 소개하는 상품이 바뀌기
    </Todo>
  </section>
);
