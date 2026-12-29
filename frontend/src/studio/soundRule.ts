type Known = {
  /** 풀리지 않은 말이 남았는가. */
  caught: boolean;
  /** 말을 듣지 않는 서버라고 확인했는가. 아직 모르거나 읽지 못했으면 false다. */
  speechOff: boolean;
  /** 걸린 말이 있는지 다시 알아내야 하게 된 때. 화면을 열었거나, 실시간 연결이나 영상을 다시 이은 때다. */
  askedAt: number;
  /** 마지막으로 알아낸 때. 없으면 0. */
  readAt: number;
  /** 알아내지 못한 채 30초가 지나 포기한 때. 없으면 0. */
  gaveUpAt: number;
  /** 이 창이 말을 듣고 있는가. */
  hears: boolean;
  /** 다른 창이라도 말을 듣고 있다고 서버가 답했는가. 답을 못 받았으면 false다. */
  heardElsewhere: boolean;
  /** 서버와의 연결이 끊겼는가. 끊기면 들은 말로 풀려도 알 수 없다. */
  lost: boolean;
};

/** 다시 이은 뒤로 아직 알아내지 못했는가. 끊긴 사이의 소식은 놓쳤으므로 그 전에 읽은 것은 믿지 않는다. */
export const mustRead = (askedAt: number, readAt: number) => readAt <= askedAt;

/**
 * 소리를 꺼야 하는지(soundOff)와, 바로잡는 말을 들을 수 없는지(unsure). 모르는 것은 듣는 것으로 치지 않는다. unsure와
 * unread는 30초 이어지면 소리를 켠다.
 */
export function soundRule(now: Known) {
  // 말을 듣지 않는 서버에서는 걸릴 말이 없으니 알아내지 못해도 끄지 않는다.
  const unread =
    !now.speechOff &&
    mustRead(now.askedAt, now.readAt) &&
    now.gaveUpAt <= now.askedAt;
  return {
    unread,
    soundOff: now.caught || unread,
    unsure: now.caught && (now.lost || !(now.hears || now.heardElsewhere)),
  };
}
