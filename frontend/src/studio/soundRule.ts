type Known = {
  /** 풀리지 않은 말이 남았는가. */
  caught: boolean;
  /** 이 화면을 연 뒤에 걸린 말이 있는지 서버에서 알아냈는가. */
  read: boolean;
  /** 알아내지 못한 채 30초가 지났는가. */
  gaveUp: boolean;
  /** 이 창이 말을 듣고 있는가. */
  hears: boolean;
  /** 다른 창이라도 말을 듣고 있다고 서버가 답했는가. 답을 못 받았으면 false다. */
  heardElsewhere: boolean;
  /** 서버와의 연결이 끊겼는가. 끊기면 들은 말로 풀려도 알 수 없다. */
  lost: boolean;
};

/**
 * 소리를 꺼야 하는지(soundOff)와, 바로잡는 말을 들을 수 없는지(unsure). 모르는 것은 듣는 것으로 치지 않는다. unsure와
 * unread는 30초 이어지면 소리를 켠다.
 */
export function soundRule(now: Known) {
  const unread = !now.read && !now.gaveUp;
  return {
    unread,
    soundOff: now.caught || unread,
    unsure: now.caught && (now.lost || !(now.hears || now.heardElsewhere)),
  };
}
