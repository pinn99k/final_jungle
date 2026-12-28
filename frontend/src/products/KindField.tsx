import { type KeyboardEvent, useRef, useState } from "react";
import { Field } from "../ui/Field";
import { INPUT } from "../ui/input";
import { FOCUS } from "../ui/parts";
import { findKinds, type Kind } from "./findKinds";

/** '목록에 없어요'의 값. */
const NOT_LISTED = "none";

/** 찾은 것 가운데 보여 주는 수. */
const SHOWN = 8;

/**
 * 상품의 종류를 고르는 칸. 분야를 먼저 고르면 그 분야의 종류만 보이고, 이름을 알면 적어서 바로 찾는다. 고른 종류에
 * 따라 아래에서 묻는 것이 달라진다.
 */
export function KindField({
  kinds,
  kind,
  onKind,
}: {
  kinds: Kind[];
  kind: string;
  onKind: (kind: string) => void;
}) {
  const [domain, setDomain] = useState("");
  const [sought, setSought] = useState("");
  const chosen = useRef<HTMLSelectElement>(null);
  const found = findKinds(kinds, sought);
  const domains = [...new Set(kinds.map((choice) => choice.domain))];

  const take = (choice: Kind) => {
    setDomain(choice.domain);
    onKind(String(choice.id));
    setSought("");
    chosen.current?.focus();
  };
  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    // 한글은 엔터로 글자를 맺기도 한다. 그때는 아직 고른 것이 아니다.
    if (event.nativeEvent.isComposing) return;
    if (event.key === "Enter" && found.length) take(found[0]);
    if (event.key === "Escape") setSought("");
  };

  return (
    <>
      <div className="group relative">
        <Field
          label="종류 찾기"
          optional
          hint={
            sought.trim() && kinds.length && !found.length
              ? "찾는 종류가 없어요. 아래에서 분야를 골라 주세요."
              : "이름을 적으면 바로 찾아요. 아래에서 골라도 돼요."
          }
        >
          <input
            value={sought}
            onChange={(event) => setSought(event.target.value)}
            onKeyDown={onKeyDown}
            autoComplete="off"
            maxLength={30}
            placeholder="소파, 딸기, 롱패딩"
            className={INPUT}
          />
        </Field>
        {found.length > 0 && (
          <div
            // 누르는 순간 칸에서 벗어나 닫히면 찾은 것이 눌리지 않는다.
            onMouseDown={(event) => event.preventDefault()}
            className="absolute inset-x-0 top-full z-10 mt-2 hidden rounded-xl bg-white p-2 shadow-float group-focus-within:block"
          >
            <ul>
              {found.slice(0, SHOWN).map((choice) => (
                <li key={choice.id}>
                  <button
                    type="button"
                    onClick={() => take(choice)}
                    className={`flex min-h-11 w-full items-center gap-2 rounded-lg px-3 text-left text-body-15 hover:bg-gray-100 ${FOCUS}`}
                  >
                    {choice.name}
                    <span className="text-body-14 text-gray-500">
                      {choice.domain}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
            {found.length > SHOWN && (
              <p className="px-3 py-2 text-body-14 text-gray-500">
                {found.length - SHOWN}개가 더 있어요. 더 자세히 적어 주세요.
              </p>
            )}
          </div>
        )}
      </div>
      <div className="grid gap-5 md:grid-cols-2">
        <Field label="분야">
          <select
            required
            value={domain}
            onChange={({ target }) => {
              setDomain(target.value);
              onKind(target.value === NOT_LISTED ? NOT_LISTED : "");
            }}
            className={INPUT}
          >
            <option value="" disabled>
              골라 주세요
            </option>
            {domains.map((name) => (
              <option key={name}>{name}</option>
            ))}
            <option value={NOT_LISTED}>목록에 없어요</option>
          </select>
        </Field>
        <Field label="종류">
          <select
            ref={chosen}
            name="kind"
            required
            value={kind}
            onChange={(event) => onKind(event.target.value)}
            className={INPUT}
          >
            <option value="" disabled>
              {domain ? "골라 주세요" : "분야를 먼저 골라 주세요"}
            </option>
            {kinds
              .filter((choice) => choice.domain === domain)
              .map(({ id, name }) => (
                <option key={id} value={id}>
                  {name}
                </option>
              ))}
            {domain && <option value={NOT_LISTED}>목록에 없어요</option>}
          </select>
        </Field>
      </div>
    </>
  );
}
