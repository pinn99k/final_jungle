import { type KeyboardEvent, useId } from "react";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";
import { splitWritten } from "./tags";

/** 자주 쓰는 것은 눌러서, 없는 것은 적어서 여럿을 고른다. */
export function Choices({
  label,
  optional,
  hint,
  example,
  maxLength,
  name,
  writing,
  onWrite,
  choices,
  chosen,
  onChange,
}: {
  label: string;
  optional: boolean;
  hint: string;
  example: string;
  /** 직접 적는 칸의 글자 수. */
  maxLength: number;
  name: string;
  /** 아직 넣지 않은 옵션이 있으면 필수 정보 작성이 끝나지 않았다. */
  writing: string;
  onWrite: (next: string) => void;
  choices: string[];
  chosen: string[];
  onChange: (chosen: string[]) => void;
}) {
  const id = useId();

  const all = [...new Set([...choices, ...chosen])];
  // 누른 순서가 아니라 보이는 순서로 둔다. 손님에게도 S, M, L 순서로 나온다.
  const toggle = (name: string) =>
    onChange(
      all.filter((other) => chosen.includes(other) !== (other === name)),
    );

  const add = () => {
    const written = splitWritten(writing);
    if (!written.length) return;
    onWrite("");
    onChange([...new Set([...chosen, ...written])]);
  };

  return (
    <div role="group" aria-labelledby={id}>
      <p id={id} className="text-body-15 font-bold">
        {label}
        {optional && <span className="font-normal text-gray-500"> (선택)</span>}
      </p>
      <p className="mt-1 text-caption-13 text-gray-500">{hint}</p>
      <div className="mt-2 flex flex-wrap gap-2">
        {all.map((name) => (
          <label
            key={name}
            className="relative flex min-h-11 cursor-pointer items-center max-w-full rounded-xl border border-gray-200 px-4 text-body-14 font-semibold wrap-anywhere hover:bg-gray-100 has-checked:border-apricot has-checked:bg-brand-50 has-checked:font-bold has-checked:text-brand-600 has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-gray-900"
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
          name={name}
          value={writing}
          maxLength={maxLength}
          placeholder={`직접 적기 ${example}`}
          onChange={({ target }) => onWrite(target.value)}
          onKeyDown={(event: KeyboardEvent) => {
            if (event.key === "Enter" && !event.nativeEvent.isComposing) add();
          }}
          className={INPUT}
        />
        <Button
          tone="plain"
          disabled={!writing.trim()}
          onClick={add}
          className="mt-2 min-h-12 shrink-0"
        >
          넣기
        </Button>
      </div>
    </div>
  );
}
