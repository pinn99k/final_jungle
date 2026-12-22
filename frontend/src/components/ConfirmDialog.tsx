import { Dialog } from "radix-ui";
import type { ReactNode } from "react";
import { Button } from "./Button";

type Props = {
  trigger: ReactNode;
  title: string;
  description: string;
  confirmLabel: string;
  onConfirm: () => void;
};

// 주문 취소, 방송 종료처럼 되돌리기 어려운 동작 앞에 한 번 더 묻는다.
export function ConfirmDialog({
  trigger,
  title,
  description,
  confirmLabel,
  onConfirm,
}: Props) {
  return (
    <Dialog.Root>
      <Dialog.Trigger asChild>{trigger}</Dialog.Trigger>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 bg-black/50" />
        <Dialog.Content className="fixed inset-x-0 bottom-0 flex flex-col gap-4 bg-white p-6 text-gray-900 lg:inset-auto lg:top-1/2 lg:left-1/2 lg:w-[480px] lg:-translate-1/2">
          <Dialog.Title className="text-xl font-bold">{title}</Dialog.Title>
          <Dialog.Description>{description}</Dialog.Description>
          <div className="grid grid-cols-2 gap-2">
            <Dialog.Close asChild>
              <Button variant="secondary">돌아가기</Button>
            </Dialog.Close>
            <Dialog.Close asChild>
              <Button onClick={onConfirm}>{confirmLabel}</Button>
            </Dialog.Close>
          </div>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
