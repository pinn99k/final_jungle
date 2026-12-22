import { Dialog } from "radix-ui";
import type { ReactNode } from "react";
import { Button } from "./Button";
import { DialogPanel } from "./DialogPanel";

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
      <DialogPanel title={title} description={description}>
        <div className="grid grid-cols-2 gap-2">
          <Dialog.Close asChild>
            <Button variant="secondary">돌아가기</Button>
          </Dialog.Close>
          <Dialog.Close asChild>
            <Button onClick={onConfirm}>{confirmLabel}</Button>
          </Dialog.Close>
        </div>
      </DialogPanel>
    </Dialog.Root>
  );
}
