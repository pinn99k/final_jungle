import { Dialog } from "radix-ui";
import { useId, useState } from "react";
import { type BroadcastRequest, useApply } from "../api/requests";
import { Button } from "./Button";
import { DialogPanel } from "./DialogPanel";

export function ApplyDialog({ request }: { request: BroadcastRequest }) {
  const id = useId();
  const [intro, setIntro] = useState("");
  const { mutate, isPending, error } = useApply(request.id);
  return (
    <Dialog.Root>
      <Dialog.Trigger asChild>
        <Button className="w-full">지원하기</Button>
      </Dialog.Trigger>
      <DialogPanel
        title="지원하기"
        description={`${request.company} · ${request.title}`}
      >
        <form
          onSubmit={(event) => {
            event.preventDefault();
            mutate(intro.trim());
          }}
          className="flex flex-col gap-4"
        >
          <div className="flex flex-col gap-2">
            <label htmlFor={id} className="text-sm font-medium">
              자기소개
            </label>
            <textarea
              id={id}
              rows={4}
              value={intro}
              onChange={(event) => setIntro(event.target.value)}
              placeholder="최근 화장품 방송 경력을 적어 주세요."
              className="border border-gray-200 bg-white p-4 text-base"
            />
          </div>
          {error && (
            <p role="alert" className="text-sm text-danger">
              {error.message}
            </p>
          )}
          <div className="grid grid-cols-2 gap-2">
            <Dialog.Close asChild>
              <Button variant="secondary">돌아가기</Button>
            </Dialog.Close>
            <Button type="submit" disabled={!intro.trim() || isPending}>
              지원하기
            </Button>
          </div>
        </form>
      </DialogPanel>
    </Dialog.Root>
  );
}
