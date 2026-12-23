import { Dialog } from "radix-ui";
import { useState } from "react";
import { type Broadcast, useCreateDeal } from "../api/broadcasts";
import { dealCandidates } from "../api/deals";
import { sampleCompany } from "../api/sampleUser";
import { Button } from "./Button";
import { DialogPanel } from "./DialogPanel";
import { SelectField } from "./SelectField";
import { TextField } from "./TextField";
import { dateTime } from "./dateTime";
import { readForm } from "./form";
import { won } from "./won";

export function DealDialog({ broadcasts }: { broadcasts: Broadcast[] }) {
  const [open, setOpen] = useState(false);
  const [picked, setPicked] = useState("");
  const { mutate, isPending, error } = useCreateDeal();
  const candidates = dealCandidates(broadcasts, sampleCompany);
  const product = candidates[Number(picked || -1)]?.product;

  function submit(form: HTMLFormElement) {
    const read = readForm(form);
    const { broadcast, product } = candidates[Number(read("target"))];
    mutate(
      {
        broadcastId: broadcast.id,
        productId: product.id,
        price: Number(read("price")),
        quantity: Number(read("quantity")),
      },
      { onSuccess: () => setOpen(false) },
    );
  }

  return (
    <Dialog.Root
      open={open}
      onOpenChange={(next) => {
        setOpen(next);
        setPicked("");
      }}
    >
      <Dialog.Trigger asChild>
        <Button>딜 만들기</Button>
      </Dialog.Trigger>
      <DialogPanel
        title="딜 만들기"
        description={
          candidates.length > 0
            ? "방송이 시작하면 이 가격과 수량으로 팔아요."
            : "딜을 만들 상품이 없어요. 방송 의뢰에서 쇼호스트를 선정하면 그 방송의 상품이 여기에 나와요."
        }
      >
        {candidates.length > 0 && (
          <form
            onSubmit={(event) => {
              event.preventDefault();
              submit(event.currentTarget);
            }}
            className="flex flex-col gap-4"
          >
            <SelectField
              label="방송과 상품"
              name="target"
              options={candidates.map(({ broadcast, product }, index) => ({
                value: String(index),
                label: `${product.name} · ${dateTime(broadcast.startsAt)} ${broadcast.title}`,
              }))}
              onChange={(event) => setPicked(event.target.value)}
              required
            />
            <div className="grid grid-cols-2 gap-4">
              <TextField
                label="딜 가격 (원)"
                name="price"
                type="number"
                min={1}
                max={product?.listPrice}
                required
              />
              <TextField
                label="수량 (개)"
                name="quantity"
                type="number"
                min={1}
                required
              />
            </div>
            {product && (
              <p className="text-[13px] text-gray-500">
                정가는 {won(product.listPrice)}이에요. 딜 가격은 정가를 넘을 수
                없어요.
              </p>
            )}
            {error && (
              <p role="alert" className="text-sm text-danger">
                {error.message}
              </p>
            )}
            <div className="grid grid-cols-2 gap-2">
              <Dialog.Close asChild>
                <Button variant="secondary">돌아가기</Button>
              </Dialog.Close>
              <Button type="submit" disabled={isPending}>
                만들기
              </Button>
            </div>
          </form>
        )}
      </DialogPanel>
    </Dialog.Root>
  );
}
