import type { MyOrderItem } from "../api/orders";
type Shippable = Omit<MyOrderItem, "shipping"> & {
  shipping?: {
    status: string;
    trackingNumber: string | null;
    carrier: string | null;
  } | null;
};

export function trackingLabels(items: readonly Shippable[]) {
  const codes = new Map<
    string,
    { carrier: string; code: string; itemIds: number[] }
  >();
  for (const { id, shipping } of items) {
    if (shipping?.status !== "SHIPPED" || !shipping.trackingNumber) continue;
    const carrier = shipping.carrier ?? "택배";
    const code = shipping.trackingNumber;
    const key = carrier + "/" + code;
    const label = codes.get(key);
    if (label) label.itemIds.push(id);
    else codes.set(key, { carrier, code, itemIds: [id] });
  }
  return [...codes.values()];
}
export function remaining(until: string, now: number) {
  const seconds = Math.max(0, Math.ceil((Date.parse(until) - now) / 1000));
  if (!Number.isFinite(seconds)) return "";
  return [Math.floor(seconds / 60), seconds % 60]
    .map((value) => String(value).padStart(2, "0"))
    .join(":");
}
