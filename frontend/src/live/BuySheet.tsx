import { Dialog } from "radix-ui";
import type { Product } from "../api/products";
import { Button } from "../components/Button";
import { Price } from "../components/Price";
import { useLiveStore } from "./store";

// 모바일은 아래에서, PC는 가운데에서 열린다. 주문 API는 아직 연결하지 않았다.
export function BuySheet({ product }: { product: Product }) {
  const markPurchased = useLiveStore((state) => state.markPurchased);
  return (
    <Dialog.Root>
      <Dialog.Trigger asChild>
        <Button>바로 구매</Button>
      </Dialog.Trigger>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 bg-black/50" />
        <Dialog.Content className="fixed inset-x-0 bottom-0 flex flex-col gap-4 bg-white p-6 text-gray-900 lg:inset-auto lg:top-1/2 lg:left-1/2 lg:w-[480px] lg:-translate-1/2">
          <Dialog.Title className="text-xl font-bold">바로 구매</Dialog.Title>
          <Dialog.Description>{product.name}</Dialog.Description>
          <Price product={product} />
          <div className="grid grid-cols-2 gap-2">
            <Dialog.Close asChild>
              <Button variant="secondary">닫기</Button>
            </Dialog.Close>
            <Dialog.Close asChild>
              <Button onClick={markPurchased}>모의 결제</Button>
            </Dialog.Close>
          </div>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
