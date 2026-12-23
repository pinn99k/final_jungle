import { Dialog } from "radix-ui";
import { useState } from "react";
import { type Broadcast, type NewDeal, useCreateDeal } from "../api/broadcasts";
import { type Offer, dealCandidates, offerKey } from "../api/deals";
import { sampleCompany } from "../api/sampleUser";
import { Button } from "./Button";
import { DialogActions, DialogPanel } from "./DialogPanel";
import { SelectField } from "./SelectField";
import { TextField } from "./TextField";
import { dateTime } from "./dateTime";
import { readForm } from "./form";
import { won } from "./won";

export function DealDialog({ broadcasts }: { broadcasts: Broadcast[] }) {
  const [open, setOpen] = useState(false);
  const { mutate, isPending, error, reset } = useCreateDeal();
  const candidates = dealCandidates(broadcasts, sampleCompany);
  return (
    <Dialog.Root
      open={open}
      onOpenChange={(next) => {
        setOpen(next);
        if (next) reset();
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
          <DealForm
            candidates={candidates}
            pending={isPending}
            error={error}
            // 마지막 상품이면 폼이 먼저 사라지므로 창은 여기서 닫는다.
            onCreate={(deal) =>
              mutate(deal, { onSuccess: () => setOpen(false) })
            }
          />
        )}
      </DialogPanel>
    </Dialog.Root>
  );
}

type FormProps = {
  candidates: Offer[];
  pending: boolean;
  error: Error | null;
  onCreate: (deal: NewDeal) => void;
};

function DealForm({ candidates, pending, error, onCreate }: FormProps) {
  const [picked, setPicked] = useState("");
  const target = candidates.find((offer) => offerKey(offer) === picked);

  function submit(form: HTMLFormElement) {
    if (!target) return;
    const read = readForm(form);
    onCreate({
      broadcastId: target.broadcast.id,
      productId: target.product.id,
      price: Number(read("price")),
      quantity: Number(read("quantity")),
    });
  }

  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        submit(event.currentTarget);
      }}
      className="flex flex-col gap-4"
    >
      <SelectField
        label="방송과 상품"
        options={candidates.map((offer) => ({
          value: offerKey(offer),
          label: `${offer.product.name} · ${dateTime(offer.broadcast.startsAt)} ${offer.broadcast.title}`,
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
          max={target?.product.listPrice}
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
      {target && (
        <p className="text-[13px] text-gray-500">
          정가는 {won(target.product.listPrice)}이에요. 딜 가격은 정가를 넘을 수
          없어요.
        </p>
      )}
      {error && (
        <p role="alert" className="text-sm text-danger">
          {error.message}
        </p>
      )}
      <DialogActions>
        <Button type="submit" disabled={pending}>
          만들기
        </Button>
      </DialogActions>
    </form>
  );
}
