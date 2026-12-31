/** 토스가 창을 띄우지 않고 자기 화면으로 넘기는 기기인가. 토스 SDK와 똑같이 화면의 폭이 아니라 기기를 본다. */
export const leavesForToss = () =>
  /iPad|iPhone|iPod|Android/i.test(navigator.userAgent);

/**
 * '결제하기' 위에 적는 말. 토스 창이 떠 있는 동안에는 PayDeadline이 마감 시각을 알리지만, 휴대폰은 토스 화면으로 바로
 * 넘어가 읽을 틈이 없으므로 누르기 전에 알린다. 10분은 서버의 OrderService.HOLD와 같다.
 */
export const payGuide = () =>
  [
    "누르면 결제 창이 열려요.",
    leavesForToss() && "10분 안에 결제하지 않으면 취소돼요.",
    "테스트 결제라 실제로 돈이 나가지 않아요.",
  ]
    .filter(Boolean)
    .join(" ");
