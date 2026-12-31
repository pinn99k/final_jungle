/** 토스 창을 열어 둔 주문. */
export type Opened = {
  /** 결제 번호. 토스에는 주문 번호로 보낸다. */
  id: string;
  /** 주문의 요청 번호. */
  requestId: string;
  /** 결제하러 떠난 화면의 주소. */
  from: string;
  /** 토스에서 결제 화면으로 돌아왔다. 뒤로 온 것이 아니다. */
  returned?: boolean;
};

const KEY = "openedPayment";

/**
 * 토스 창을 열기 직전에 남기고, 창에서 돌아오면 지운다. 휴대폰에서는 토스로 화면이 넘어가므로 여기 말고는 기억할 곳이 없다.
 * 남아 있는 채로 우리 화면이 다시 열렸으면 결제하지 않고 뒤로 온 것이다.
 */
export function keepOpened(opened: Opened) {
  try {
    sessionStorage.setItem(KEY, JSON.stringify(opened));
  } catch (error) {
    console.warn("결제하던 주문을 탭에 남기지 못했어요.", error);
  }
}

export function openedPayment(): Opened | undefined {
  try {
    const saved: unknown = JSON.parse(sessionStorage.getItem(KEY) ?? "null");
    if (saved && typeof saved === "object" && "id" in saved) {
      return saved as Opened;
    }
  } catch (error) {
    console.warn("결제하던 주문을 읽지 못했어요.", error);
  }
}

/** 이 주문을 결제하다 창에서 돌아오지 않았는가. */
export function isLeftOpen(requestId: string) {
  const opened = openedPayment();
  return opened?.requestId === requestId && !opened.returned;
}

/** 돌아온 것만 적고 지우지 않는다. 결과를 알기 전에 새로 고쳐도 무엇을 어디서 결제하던 것인지 안다. */
export function markReturned(opened: Opened) {
  keepOpened({ ...opened, returned: true });
}

export function dropOpened() {
  try {
    sessionStorage.removeItem(KEY);
  } catch (error) {
    console.warn("결제하던 주문을 지우지 못했어요.", error);
  }
}
