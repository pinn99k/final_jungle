import { useState } from "react";
import type { ProductForm } from "../api/products";
import { Field } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";
import { Choices } from "./Choices";
import { MOST_STOCK } from "./optionChoice";
import { choose, combosOf, type OptionDraft, sizesOf } from "./options";

type Combo = ReturnType<typeof combosOf>[number];

/** 파는 색과 크기를 고르고 조합마다 재고를 적는다. 나눠 팔지 않는 종류면 재고 하나만 묻는다. */
export function OptionFields({
  form,
  colors,
  draft,
  onDraft,
  writing,
  onWrite,
}: {
  writing: { colors: string; sizes: string };
  onWrite: (next: { colors: string; sizes: string }) => void;
  /** 종류를 고르기 전에는 없다. */
  form: ProductForm | undefined;
  /** 눌러 고를 색. */
  colors: string[];
  draft: OptionDraft;
  onDraft: (draft: OptionDraft) => void;
}) {
  return (
    <>
      {form?.color && (
        <Choices
          label={form.color.label}
          optional={!form.color.required}
          hint="파는 색을 모두 골라 주세요."
          example="예: 차콜, 오트밀"
          maxLength={30}
          name="newColors"
          writing={writing.colors}
          onWrite={(colors) => onWrite({ ...writing, colors })}
          choices={colors}
          chosen={draft.colors}
          onChange={(colors) => onDraft(choose(form, draft, { colors }))}
        />
      )}
      {form?.sizes && (
        <Choices
          label="크기"
          optional
          hint="파는 크기를 모두 골라 주세요. 하나뿐이면 고르지 않아도 돼요."
          example="예: 95, 100"
          maxLength={30}
          name="newSizes"
          writing={writing.sizes}
          onWrite={(sizes) => onWrite({ ...writing, sizes })}
          choices={form.sizes}
          chosen={sizesOf(form, draft)}
          onChange={(sizes) =>
            onDraft(
              choose(form, draft, { sizes, sizesFrom: String(form.sizes) }),
            )
          }
        />
      )}
      <Stocks form={form} draft={draft} onDraft={onDraft} />
    </>
  );
}

function Stocks({
  form,
  draft,
  onDraft,
}: {
  form: ProductForm | undefined;
  draft: OptionDraft;
  onDraft: (draft: OptionDraft) => void;
}) {
  const [all, setAll] = useState("");
  const combos = combosOf(form, draft);
  const single = combos.length === 1;
  const write = (written: Combo[], stock: string) =>
    onDraft({
      ...draft,
      stocks: {
        ...draft.stocks,
        ...Object.fromEntries(written.map(({ key }) => [key, stock])),
      },
    });

  const cell = (combo: Combo, label: string) => (
    <Field key={combo.key} label={label}>
      <input
        type="number"
        inputMode="numeric"
        required={single}
        min={single ? 1 : 0}
        max={MOST_STOCK}
        value={combo.stock}
        // 색 버튼과 이름이 같고, 색이 둘이면 'M' 칸도 둘이다. 소리로 들어도 어느 칸인지 알게 한다.
        aria-label={
          single
            ? undefined
            : [combo.color, combo.size, "재고"].filter(Boolean).join(" ")
        }
        onChange={({ target }) => write([combo], target.value)}
        className={INPUT}
      />
    </Field>
  );

  if (single) return cell(combos[0], "재고 (개)");
  return (
    <div className="grid gap-5 rounded-2xl bg-gray-50 p-4 md:p-6">
      <div>
        <h3 className="text-title-16 font-bold">재고 (개)</h3>
        <p className="mt-1 text-body-14 text-gray-500">
          비워 둔 것은 팔지 않아요. 0을 적으면 품절로 올라가요.
        </p>
      </div>
      <div className="flex items-end gap-2">
        <div className="w-40">
          <Field label="모두 같은 수로">
            <input
              type="number"
              inputMode="numeric"
              min={0}
              max={MOST_STOCK}
              value={all}
              onChange={({ target }) => setAll(target.value)}
              className={INPUT}
            />
          </Field>
        </div>
        <Button
          tone="plain"
          disabled={!all}
          className="min-h-12 shrink-0"
          onClick={() => write(combos, all)}
        >
          채우기
        </Button>
      </div>
      {combos[0].size === null ? (
        <div className={CELLS}>
          {combos.map((combo) => cell(combo, combo.color ?? ""))}
        </div>
      ) : (
        [...new Set(combos.map(({ color }) => color))].map((color) => (
          <div key={color}>
            {color && <h4 className="mb-2 text-body-15 font-bold">{color}</h4>}
            <div className={CELLS}>
              {combos
                .filter((combo) => combo.color === color)
                .map((combo) => cell(combo, combo.size ?? ""))}
            </div>
          </div>
        ))
      )}
    </div>
  );
}

const CELLS = "grid grid-cols-2 gap-3 min-[26rem]:grid-cols-3 lg:grid-cols-4";
