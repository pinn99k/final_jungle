import { type KeyboardEvent, useId, useState } from "react";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";

/** 자주 쓰는 것은 눌러서, 없는 것은 적어서 여럿을 고른다. */
export function Choices({
  label,
  optional,
  hint,
  example,
  maxLength,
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
      .split(/[,#]/)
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
          maxLength={maxLength}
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
