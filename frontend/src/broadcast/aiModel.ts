import type { Broadcast, BroadcastProduct } from "../api/broadcasts";

// 방송 시작 소식만 받아도 대기하던 시청자와 새로 들어온 시청자가 같은 주소를 쓴다.
export function aiModelUrl(
  broadcast: Pick<Broadcast, "id" | "aiHosted" | "status">,
  product?: Pick<BroadcastProduct, "imageUrl">,
) {
  if (!broadcast.aiHosted || broadcast.status !== "LIVE" || !product) return;
  const match = /^(\/api\/products\/images\/[a-f0-9-]+)\?model=1$/i.exec(
    product.imageUrl,
  );
  if (match) return match[1] + "?format=glb&broadcastId=" + broadcast.id;
}
