import { type KeyboardEvent, useId, useState } from "react";
import type { ProductForm } from "../api/products";
import { Field } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";
import { combosOf, type OptionDraft } from "./options";

const MOST_STOCK = 100_000;

type Combo = ReturnType<typeof combosOf>[number];

/** 파는 색과 크기를 고르고 조합마다 재고를 적는다. 나눠 팔지 않는 종류면 재고 하나만 묻는다. */
export function OptionFields({
  form,
  colors,
  draft,
  onDraft,
}: {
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
          choices={colors}
          chosen={draft.colors}
          onChange={(chosen) => onDraft({ ...draft, colors: chosen })}
        />
      )}
      {form?.sizes && (
        <Choices
          label="크기"
          optional
          hint="파는 크기를 모두 골라 주세요. 하나뿐이면 고르지 않아도 돼요."
          example="예: 95, 100"
          choices={form.sizes}
          chosen={draft.sizes}
          onChange={(chosen) => onDraft({ ...draft, sizes: chosen })}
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
        onChange={({ target }) => write([combo], target.value)}
        className={INPUT}
      />
    </Field>
  );

  if (single) return cell(combos[0], "재고 (개)");
  return (
    <div className="grid gap-5 rounded-xl border border-gray-200 p-5">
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
          className="min-h-12"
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

const CELLS = "grid grid-cols-3 gap-3 md:grid-cols-5";

/** 자주 쓰는 것은 눌러서, 없는 것은 적어서 여럿을 고른다. */
function Choices({
  label,
  optional,
  hint,
  example,
  choices,
  chosen,
  onChange,
}: {
  label: string;
  optional: boolean;
  hint: string;
  example: string;
  choices: string[];
  chosen: string[];
  onChange: (chosen: string[]) => void;
}) {
  const id = useId();
  const [writing, setWriting] = useState("");

  const all = [...new Set([...choices, ...chosen])];
  // 누른 순서가 아니라 보이는 순서로 둔다. 손님에게도 S, M, L 순서로 나온다.
  const toggle = (name: string) =>
    onChange(
      all.filter((other) => chosen.includes(other) !== (other === name)),
    );

  const add = () => {
    const written = writing
      .split(",")
      .map((name) => name.trim())
      .filter(Boolean);
    if (!written.length) return;
    setWriting("");
    onChange([...new Set([...chosen, ...written])]);
  };

  return (
    <div role="group" aria-labelledby={id}>
      <p id={id} className="text-caption-13 font-bold">
        {label}
        {optional && <span className="font-normal text-gray-500"> (선택)</span>}
      </p>
      <p className="text-caption-13 text-gray-500">{hint}</p>
      <div className="mt-2 flex flex-wrap gap-2">
        {all.map((name) => (
          <label
            key={name}
            className="relative flex min-h-11 cursor-pointer items-center rounded-full border border-gray-300 px-4 text-body-14 hover:bg-gray-100 has-checked:border-gray-900 has-checked:bg-gray-900 has-checked:font-bold has-checked:text-white has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-gray-900"
          >
            <input
              type="checkbox"
              checked={chosen.includes(name)}
              onChange={() => toggle(name)}
              className="sr-only"
            />
            {name}
          </label>
        ))}
      </div>
      <div className="mt-2 flex gap-2">
        <input
          aria-label={`${label} 직접 적기`}
          value={writing}
          maxLength={30}
          placeholder={`직접 적기 ${example}`}
          onChange={({ target }) => setWriting(target.value)}
          // 넣기를 누르지 않고 다음 칸으로 가도 적은 것이 빠지지 않게 한다.
          onBlur={add}
          onKeyDown={(event: KeyboardEvent) => {
            if (event.key === "Enter" && !event.nativeEvent.isComposing) add();
          }}
          className={INPUT}
        />
        <Button
          tone="plain"
          disabled={!writing.trim()}
          onClick={add}
          className="mt-1 min-h-12 shrink-0"
        >
          넣기
        </Button>
      </div>
    </div>
  );
}
