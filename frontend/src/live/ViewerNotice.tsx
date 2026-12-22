import { useLiveStore } from "./store";

// 같은 안내라도 구매한 사람에게는 정정, 아직 안 산 사람에게는 주의로 보인다.
export function ViewerNotice() {
  const alert = useLiveStore((state) => state.alert);
  const purchased = useLiveStore((state) => state.purchased);
  if (!alert) return null;
  return (
    <section
      role="status"
      className="flex flex-col gap-1 bg-dark-warning-soft p-4 text-sm"
    >
      <h2 className="font-bold text-dark-warning">
        {purchased ? "정정 안내" : "주의 안내"}
      </h2>
      <p>{purchased ? alert.buyerMessage : alert.viewerMessage}</p>
    </section>
  );
}
