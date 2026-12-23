import { Dialog } from "radix-ui";
import type { ReactNode } from "react";
import { Button } from "./Button";

type Props = { title: string; description: ReactNode; children: ReactNode };

// 모든 창의 모양. 좁은 화면은 아래에서, 넓은 화면은 가운데에서 열린다.
export function DialogPanel({ title, description, children }: Props) {
  return (
    <Dialog.Portal>
      <Dialog.Overlay className="fixed inset-0 bg-black/50" />
      <Dialog.Content className="fixed inset-x-0 bottom-0 flex max-h-dvh flex-col gap-4 overflow-y-auto bg-white p-6 text-gray-900 lg:inset-auto lg:top-1/2 lg:left-1/2 lg:w-[480px] lg:-translate-1/2">
        <Dialog.Title className="text-xl font-bold">{title}</Dialog.Title>
        <Dialog.Description>{description}</Dialog.Description>
        {children}
      </Dialog.Content>
    </Dialog.Portal>
  );
}

type ActionsProps = {
  closeLabel?: string;
  /** 오른쪽에 놓는 주 버튼 */
  children: ReactNode;
};

/** 창 아래의 두 버튼. 왼쪽은 늘 창을 닫는다. */
export function DialogActions({
  closeLabel = "돌아가기",
  children,
}: ActionsProps) {
  return (
    <div className="grid grid-cols-2 gap-2">
      <Dialog.Close asChild>
        <Button variant="secondary">{closeLabel}</Button>
      </Dialog.Close>
      {children}
    </div>
  );
}
