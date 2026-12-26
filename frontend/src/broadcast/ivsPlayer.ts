// amazon-ivs-player는 옛 방식(CommonJS)이라 import()로 바로 부르면 이름이 default 아래로 숨는다. 여기서 꺼내 둔다.
export {
  create,
  isPlayerSupported,
  PlayerEventType,
  PlayerState,
} from "amazon-ivs-player";
