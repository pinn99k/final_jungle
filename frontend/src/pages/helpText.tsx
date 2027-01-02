import type { ReactNode } from "react";
import { Link } from "react-router";
import { OPERATOR } from "../app/operator";
import { FOCUS } from "../ui/parts";

/*
 * 고객센터의 공지와 자주 묻는 것(docs/adr.md #370). 답의 숫자는 아래 서버 상수에서 왔다. 상수를 바꾸면 답도 함께 바꾼다.
 * - 결제해야 하는 10분: OrderService.HOLD
 * - 방송이 끝난 뒤에도 사는 5분: Broadcast.ORDERS_AFTER_END
 * - 다시 보는 7일: ReplayManagement.RETENTION
 * - 임시 계정의 24시간: GuestService.LIFETIME
 */

/** 누르는 자리를 44px로 둔 밑줄 링크. */
const LINK = `inline-flex min-h-11 items-center underline ${FOCUS}`;
/** 글줄 사이에 둘 때는 늘어난 만큼 위아래를 당긴다. */
const INLINE_LINK = `-my-3 ${LINK}`;

/** 최근 것이 위. */
export const NOTICES: { date: string; title: string; body: ReactNode }[] = [
  {
    date: "2027-01-02",
    title: "개인정보 처리방침이 바뀌었어요",
    body: (
      <>
        <p>
          임시 계정을 만들 때 받는 정보와, 24시간이 지나면 지운다는 내용을
          더했어요. 바뀐 처리방침은 1월 2일부터 시행했어요. 시행 7일 전에 알려
          드리기로 했는데 알릴 화면이 없어 지키지 못했어요. 앞으로는 이곳에 먼저
          알릴게요.
        </p>
        <Link to="/privacy" className={LINK}>
          개인정보 처리방침 보기
        </Link>
      </>
    ),
  },
  {
    date: "2027-01-02",
    title: "가입하지 않고 써 볼 수 있어요",
    body: (
      <p>
        방송에서 '채팅하기'나 '바로 구매하기'를 누르면 임시 계정을 시작할 수
        있어요. 24시간이 지나면 사라져요.
      </p>
    ),
  },
  {
    date: "2027-01-02",
    title: "지금은 테스트 결제예요",
    body: <p>실제 돈이 나가지 않고 상품도 배송되지 않아요.</p>,
  },
];

export const QUESTIONS: { question: string; answer: ReactNode }[] = [
  {
    question: "정말 돈이 나가나요?",
    answer: (
      <p>
        아니요. 지금은 테스트 결제라 결제 창에서 승인돼도 실제 돈은 나가지
        않아요.
      </p>
    ),
  },
  {
    question: "상품이 실제로 오나요?",
    answer: (
      <p>
        아니요. 주문과 배송 상태는 볼 수 있지만 상품은 실제로 배송되지 않아요.
      </p>
    ),
  },
  {
    question: "가입하지 않고 살 수 있나요?",
    answer: (
      <p>
        네. 방송에서 상품의 '구매'를 누르고 '바로 구매하기'를 누르면 임시
        계정으로 살 수 있어요. 이용약관과 만 14세 이상만 확인해요.
      </p>
    ),
  },
  {
    question: "임시 계정은 언제 사라지나요?",
    answer: (
      <p>
        만든 때부터 24시간이 지나면 사라져요. 결제나 환불이 끝나지 않았으면 끝난
        뒤에 사라져요. 로그아웃하면 그 계정과 주문을 다시 볼 수 없어요.
      </p>
    ),
  },
  {
    question: "결제는 언제까지 해야 하나요?",
    answer: (
      <p>
        주문한 뒤 10분 안에 결제해 주세요. 시간이 지나면 주문이 취소되고, 잡아
        둔 상품은 다른 분이 살 수 있어요.
      </p>
    ),
  },
  {
    question: "주문을 취소할 수 있나요?",
    answer: (
      <p>
        기업이 상품을 보내기 전이면 '
        <Link to="/orders" className={INLINE_LINK}>
          내 주문
        </Link>
        '에서 전부 또는 일부를 취소할 수 있어요. 취소한 금액은 결제한 방법으로
        돌려드려요.
      </p>
    ),
  },
  {
    question: "방송이 끝나도 살 수 있나요?",
    answer: (
      <p>
        보던 방송에서는 끝난 뒤 5분까지 살 수 있어요. 그 뒤에는 상품 화면에서
        장바구니에 담아 살 수 있어요.
      </p>
    ),
  },
  {
    question: "지난 방송은 언제까지 볼 수 있나요?",
    answer: (
      <p>
        방송이 끝난 뒤 7일까지 다시 볼 수 있어요. 녹화가 없거나 운영자가 끝낸
        방송, 비공개로 바뀌거나 지워진 방송은 볼 수 없어요.
      </p>
    ),
  },
  {
    question: "상품은 누가 파나요?",
    answer: (
      <p>
        상품마다 적힌 기업이 팔아요. {OPERATOR}는 상품을 직접 팔지 않아요.
        상품이 궁금하면 상품 화면의 '문의'에서 그 기업에 물어볼 수 있어요.
      </p>
    ),
  },
  {
    question: "탈퇴하면 무엇이 지워지나요?",
    answer: (
      <>
        <p>
          이메일, 닉네임, 비밀번호, 장바구니, 배송지처럼 누구인지 알 수 있는
          정보를 지워요. 주문과 결제 기록은 5년 동안 남고, 채팅은 '탈퇴한
          회원'이라는 이름으로 남아요.
        </p>
        <Link to="/privacy" className={LINK}>
          자세한 것은 개인정보 처리방침
        </Link>
      </>
    ),
  },
];
