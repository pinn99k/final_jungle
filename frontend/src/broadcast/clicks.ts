import { type Click, type Playback, recordClick } from "../api/broadcasts";
import type { OnModelReaction } from "../products/modelReaction";
import type { ApiError } from "../api/client";
import { visitorFor } from "./useViewing";

/** 답을 못 받았을 때 다시 보내기까지 기다리는 시간. 길이가 다시 보내는 횟수다. */
const RETRY_MS = [1_000, 3_000];

/**
 * 장면 객체마다 한 번만 센다. 버퍼링 뒤의 이어짐과 '되돌리기'는 같은 객체를 다시 틀고, 장면 버튼을 다시 누르면 새 객체가
 * 온다.
 */
const viewed = new WeakSet<Playback>();

/** 기다리지 않고 보낸다. 실패해도 손님이 하던 일은 그대로다. */
function send(broadcastId: number, type: Click["type"], productId: number) {
  let click: Click;
  try {
    click = {
      clickId: crypto.randomUUID(),
      visitorId: visitorFor(broadcastId),
      type,
      productId,
    };
  } catch {
    // 번호를 저장하지 못한 채 보내면 누를 때마다 새 사람으로 센다.
    console.warn("브라우저 번호를 만들지 못해 누름을 남기지 않았어요.");
    return;
  }
  const attempt = (retried: number) => {
    recordClick(broadcastId, click).catch(({ code, status }: ApiError) => {
      // 4xx는 다시 보내도 같다. 같은 clickId로 보내야 이미 받은 것이 두 번 남지 않는다.
      if (
        !type.startsWith("MODEL_") &&
        (status === undefined || status >= 500) &&
        retried < RETRY_MS.length
      )
        setTimeout(attempt, RETRY_MS[retried], retried + 1);
      else console.warn("누름을 남기지 못했어요.", code);
    });
  };
  attempt(0);
}

export const modelReporter =
  (broadcastId: number, productId: number): OnModelReaction =>
  (type) =>
    send(broadcastId, type, productId);

export const sendProductClick = (broadcastId: number, productId: number) =>
  send(broadcastId, "PRODUCT_CLICKED", productId);

/** 상품이 없는 '전체 다시보기'는 남기지 않는다. */
export function sendSceneView(broadcastId: number, scene: Playback) {
  if (scene.productId === null || viewed.has(scene)) return;
  viewed.add(scene);
  send(broadcastId, "SCENE_VIEWED", scene.productId);
}
