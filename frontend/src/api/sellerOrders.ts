import { fetchMe, tokenOf } from "./auth";
import { ApiError, csrfHeader, get, put, readCsrfCookie } from "./client";
import { readMyOrdersWithGuard } from "../order/myOrdersGuard";

export type SellerStatus = "NEW" | "PREPARING" | "SHIPPED" | "CANCELED";
export type SellerOrder = {
  id: number;
  orderedAt: string;
  status: SellerStatus;
  subtotal: number;
  canceledAmount: number;
  preparedAt: string | null;
  shippedAt: string | null;
  carrier: string | null;
  trackingNumber: string | null;
  items: {
    id: number;
    name: string;
    optionName: string | null;
    unitPrice: number;
    quantity: number;
    canceledQuantity: number;
  }[];
};

export type Parcel = { carrier: string; trackingNumber: string };

export function fetchSellerOrders(
  companyId: number,
  session: string | undefined,
  status: SellerStatus,
  before: number | null,
  signal: AbortSignal,
) {
  const page = before === null ? "" : "&before=" + before;
  return readMyOrdersWithGuard(
    companyId,
    {
      readToken: readCsrfCookie,
      ensureToken: async () =>
        (await csrfHeader())["X-XSRF-TOKEN"] || undefined,
      fetchMe,
      fetchPage: (signal) =>
        get<{ orders: SellerOrder[]; nextBefore: number | null }>(
          "/seller/orders?status=" + status + page,
          signal,
        ),
      createError: (code, message) => new ApiError(code, message),
    },
    { expectedToken: session, signal },
  );
}

export async function updateShipment(
  companyId: number,
  order: SellerOrder,
  parcel?: Parcel,
) {
  const token = await tokenOf(companyId);
  const path = "/seller/orders/" + order.id;
  if (!parcel) return put<SellerOrder>(path + "/prepare", undefined, token);
  const items = order.items
    .filter((i) => i.quantity > i.canceledQuantity)
    .map((i) => ({
      orderItemId: i.id,
      quantity: i.quantity - i.canceledQuantity,
    }));
  return put<SellerOrder>(path + "/shipment", { ...parcel, items }, token);
}
