// 손동작 간격이 아니라 상품을 그리기 시작해서 다음 화면을 그릴 수 있을 때까지를 잰다.
// 한 번의 느린 프레임이나 첫 디코딩으로 해상도가 바뀌지 않게 한다.
export function motionResolution() {
  let slow = 0;
  let scale = 1;
  return {
    get scale() {
      return scale;
    },
    sample(elapsed: number) {
      if (elapsed < 34) {
        slow = 0;
        return;
      }
      if (++slow === 3) {
        scale = Math.max(0.5, scale - 0.25);
        slow = 0;
      }
    },
    reset() {
      slow = 0;
      scale = 1;
    },
  };
}
