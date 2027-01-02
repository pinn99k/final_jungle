let leaving = false;

/**
 * 창을 옮기면서 진행 화면의 '나갈까요?'를 묻지 않게 한다. 로그인이 풀린 뒤에 거기서 취소하면 로그인한 화면과 카메라가
 * 그대로 남는다.
 */
export function leaveWithoutAsking(move: () => void) {
  leaving = true;
  move();
}

export const isLeaving = () => leaving;

let sendingId: number | undefined;

/** AI 진행 화면의 주소에는 방송 번호가 없어, 송출 중인 화면이 직접 번호를 알려 준다. */
export function registerBroadcast(id: number) {
  sendingId = id;
  return () => {
    if (sendingId === id) sendingId = undefined;
  };
}

export const sendingBroadcast = () => sendingId;
export const isOnAir = () => sendingId !== undefined;
