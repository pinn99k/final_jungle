/** `npm run dev:sample`로 켰을 때만 참이다. 일반 실행과 배포 빌드에서는 예시 값이 나오지 않는다. */
export const isSample = import.meta.env.MODE === "sample";
