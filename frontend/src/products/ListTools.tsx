import { type FormEvent, useId, useRef, useState } from "react";
import { useSearchParams } from "react-router";
import type { ProductSort } from "../api/products";
import { Field } from "../ui/Field";
import { CloseIcon, NextIcon } from "../ui/icons";
import { INPUT } from "../ui/input";
import { Button, FOCUS, LinkButton } from "../ui/parts";
import {
  HIGHEST_PRICE,
  PRICE_RANGES,
  type PriceRange,
  rangeName,
  readChoices,
  readPrice,
  SORTS,
  type Sorts,
  withChoices,
} from "./listChoices";
import { SHEET, SHEET_BODY, SHEET_SCROLL, SheetHeader } from "./SheetHeader";

/** 상품 목록 바로 위의 한 줄. 왼쪽에서 가격을, 오른쪽에서 순서를 고른다. 고른 것은 주소에 담는다. */
export function ListTools({ sorts = SORTS }: { sorts?: Sorts }) {
  const [params, setParams] = useSearchParams();
  const basic = sorts[0][0];
  const { sort = basic, ...price } = readChoices(params, sorts);
  const change = (chosen: Parameters<typeof withChoices>[1]) =>
    // 종류를 고를 때(ChoiceChips)처럼 보던 자리에서 상품만 바꾼다.
    setParams((before) => withChoices(before, chosen), {
      replace: true,
      preventScrollReset: true,
    });

  return (
    <div className="mb-4 flex items-center justify-between gap-3">
      <PriceFilter price={price} onChoose={change} />
      <label className="relative flex shrink-0 items-center">
        <span className="sr-only">상품 순서</span>
        <select
          value={sort}
          onChange={({ target }) =>
            change({
              sort:
                target.value === basic
                  ? undefined
                  : (target.value as ProductSort),
            })
          }
          // 글자가 16px보다 작으면 아이폰이 고를 때 화면을 확대한다.
          className={`min-h-11 cursor-pointer appearance-none rounded-lg bg-transparent pr-8 pl-3 text-right text-base font-bold hover:bg-gray-100 md:text-body-15 ${FOCUS}`}
        >
          {sorts.map(([value, name]) => (
            <option key={value} value={value}>
              {name}
            </option>
          ))}
        </select>
        <NextIcon className="pointer-events-none absolute right-2 size-4 rotate-90" />
      </label>
    </div>
  );
}

/** 고른 가격의 상품이 없을 때 가격만 되돌리는 버튼. */
export function AllPrices() {
  const [params] = useSearchParams();
  const all = { minPrice: undefined, maxPrice: undefined };
  return (
    <LinkButton to={`?${withChoices(params, all)}`} replace preventScrollReset>
      모든 가격 보기
    </LinkButton>
  );
}

function PriceFilter({
  price,
  onChoose,
}: {
  price: PriceRange;
  onChoose: (price: PriceRange) => void;
}) {
  const title = useId();
  const dialog = useRef<HTMLDialogElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const [timesOpened, setTimesOpened] = useState(0);
  const { minPrice, maxPrice } = price;
  const isChosen = minPrice !== undefined || maxPrice !== undefined;
  const name = isChosen ? rangeName(price) : "가격";

  const choose = ({ minPrice, maxPrice }: PriceRange) => {
    dialog.current?.close();
    onChoose({ minPrice, maxPrice });
  };
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const written = new FormData(event.currentTarget);
    const [least, most] = ["least", "most"].map((name) =>
      // 숫자 칸은 1e5도 받는다.
      readPrice(String(Number(written.get(name)))),
    );
    // 두 칸을 거꾸로 적어도 그 사이의 상품을 보여 준다.
    const isReversed =
      least !== undefined && most !== undefined && least > most;
    choose(
      isReversed
        ? { minPrice: most, maxPrice: least }
        : { minPrice: least, maxPrice: most },
    );
  };

  return (
    <div className="flex min-w-0 items-center">
      <button
        ref={button}
        type="button"
        aria-haspopup="dialog"
        aria-label={isChosen ? `가격 ${name}` : undefined}
        onClick={() => {
          setTimesOpened((times) => times + 1);
          dialog.current?.showModal();
        }}
        className={`inline-flex min-h-11 min-w-0 items-center gap-1.5 rounded-full border bg-white px-4 text-body-15 font-semibold hover:bg-gray-100 ${isChosen ? "border-gray-900" : "border-gray-300"} ${FOCUS}`}
      >
        <span className="truncate">{name}</span>
        {!isChosen && <NextIcon className="size-4 rotate-90" />}
      </button>
      {isChosen && (
        <button
          type="button"
          aria-label="가격 조건 지우기"
          onClick={() => {
            choose({});
            // 이 버튼은 사라진다. 키보드로 쓰던 사람이 자리를 잃지 않게 한다.
            button.current?.focus();
          }}
          className={`grid size-11 shrink-0 place-items-center rounded-full text-gray-500 hover:bg-gray-100 hover:text-gray-900 ${FOCUS}`}
        >
          <CloseIcon className="size-4" />
        </button>
      )}
      <dialog
        ref={dialog}
        aria-labelledby={title}
        onClick={({ target, currentTarget }) =>
          target === currentTarget && currentTarget.close()
        }
        className={`${SHEET} md:max-w-120`}
      >
        <div className={SHEET_BODY}>
          <SheetHeader
            id={title}
            title="가격"
            onClose={() => dialog.current?.close()}
          />
          <div className={SHEET_SCROLL}>
            <ul className="grid grid-cols-2 gap-2 md:grid-cols-3">
              {PRICE_RANGES.map(([name, range]) => (
                <li key={name}>
                  <button
                    type="button"
                    aria-pressed={
                      isChosen &&
                      range.minPrice === minPrice &&
                      range.maxPrice === maxPrice
                    }
                    onClick={() => choose(range)}
                    className={`min-h-11 w-full rounded-xl border border-gray-300 text-body-15 font-semibold hover:bg-gray-100 aria-pressed:border-gray-900 aria-pressed:font-extrabold ${FOCUS}`}
                  >
                    {name}
                  </button>
                </li>
              ))}
            </ul>
            {/* 적다가 닫은 것은 버리고, 열 때마다 지금 걸린 가격에서 고치게 한다. */}
            <form
              key={timesOpened}
              onSubmit={submit}
              className="mt-6 grid gap-4"
            >
              <div className="grid grid-cols-2 gap-3">
                <PriceField
                  label="얼마부터"
                  name="least"
                  defaultValue={minPrice}
                />
                <PriceField
                  label="얼마까지"
                  name="most"
                  defaultValue={maxPrice}
                />
              </div>
              <Button type="submit" className="min-h-12">
                이 가격으로 보기
              </Button>
            </form>
          </div>
        </div>
      </dialog>
    </div>
  );
}

function PriceField(props: {
  label: string;
  name: string;
  defaultValue?: number;
}) {
  const { label, ...input } = props;
  return (
    <Field label={label}>
      <input
        {...input}
        type="number"
        inputMode="numeric"
        min={1}
        max={HIGHEST_PRICE}
        placeholder="원"
        className={INPUT}
      />
    </Field>
  );
}
