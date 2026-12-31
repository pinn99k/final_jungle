import { useId, useState } from "react";
import type { Gender, OptionalInfo } from "../api/optionalInfo";
import { CATEGORIES } from "../products/categories";
import { Field } from "../ui/Field";
import { toKoreanInput } from "../ui/format";
import { CHOICE, INPUT } from "../ui/input";
import { FOCUS } from "../ui/parts";

/** 동의를 받을 때 꼭 알려야 하는 네 가지. 글을 바꾸면 CONSENT_VERSION도 바꾼다. */
const TERMS = [
  ["목적", "회원별 맞춤 상품 추천"],
  ["항목", "관심사, 출생연도, 성별"],
  ["보관 기간", "회원 탈퇴 또는 동의 철회 시까지"],
];

/** 선택 동의. 처음에는 꺼 둔다. */
export function OptionalInfoConsent({
  agreed,
  onAgree,
}: {
  agreed: boolean;
  onAgree: (agreed: boolean) => void;
}) {
  const id = useId();
  return (
    <div>
      <label className="flex min-h-11 cursor-pointer items-center gap-3 text-body-15 font-bold break-keep">
        <input
          type="checkbox"
          checked={agreed}
          aria-describedby={id}
          onChange={({ target }) => onAgree(target.checked)}
          className={`size-5 shrink-0 accent-brand-600 ${FOCUS}`}
        />
        [선택] 맞춤 상품 추천을 위한 개인정보 수집·이용에 동의해요
      </label>
      <div id={id} className="mt-1 pl-8">
        <OptionalInfoTerms />
      </div>
    </div>
  );
}

export function OptionalInfoTerms() {
  return (
    <div className="text-body-14 break-keep text-gray-500">
      <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1">
        {TERMS.map(([name, about]) => (
          <div key={name} className="contents">
            <dt className="font-bold">{name}</dt>
            <dd>{about}</dd>
          </div>
        ))}
      </dl>
      <p className="mt-2">
        동의하지 않아도 가입하고 이용할 수 있어요. 다만 맞춤 추천은 받을 수
        없어요.
      </p>
    </div>
  );
}

const FIRST_YEAR = 1900;
/** 만 14세 미만은 보호자의 동의가 있어야 해서 받지 않는다. 서버도 같은 해까지만 받는다. */
const MIN_AGE = 14;

/** 관심사, 출생연도, 성별을 고르는 칸. 모두 비워 둘 수 있다. */
export function OptionalInfoFields({
  value,
  onChange,
}: {
  value: OptionalInfo;
  onChange: (value: OptionalInfo) => void;
}) {
  const id = useId();
  const { interests, birthYear, gender } = value;
  const [lastYear] = useState(
    () => Number(toKoreanInput(new Date()).slice(0, 4)) - MIN_AGE,
  );
  const toggle = (name: string) =>
    onChange({
      ...value,
      // 누른 순서가 아니라 보이는 순서로 둔다.
      interests: CATEGORIES.map(([category]) => category).filter(
        (category) => interests.includes(category) !== (category === name),
      ),
    });

  return (
    <div className="grid gap-5">
      <div role="group" aria-labelledby={id}>
        <p id={id} className="text-body-15 font-bold">
          관심사<span className="font-normal text-gray-500"> (선택)</span>
        </p>
        <p className="mt-1 text-caption-13 text-gray-500">
          여러 개 고를 수 있어요.
        </p>
        <div className="mt-2 flex flex-wrap gap-2">
          {CATEGORIES.map(([name]) => (
            <label key={name} className={CHOICE}>
              <input
                type="checkbox"
                checked={interests.includes(name)}
                onChange={() => toggle(name)}
                className="sr-only"
              />
              {name}
            </label>
          ))}
        </div>
      </div>
      <div className="grid grid-cols-2 gap-3">
        <Field label="출생연도" optional>
          <select
            value={birthYear ?? ""}
            onChange={({ target }) =>
              onChange({ ...value, birthYear: Number(target.value) || null })
            }
            className={INPUT}
          >
            <option value="">고르지 않음</option>
            {Array.from({ length: lastYear - FIRST_YEAR + 1 }, (_, back) => (
              <option key={back} value={lastYear - back}>
                {lastYear - back}년
              </option>
            ))}
          </select>
        </Field>
        <Field label="성별" optional>
          <select
            value={gender ?? ""}
            onChange={({ target }) =>
              onChange({
                ...value,
                gender: (target.value || null) as Gender | null,
              })
            }
            className={INPUT}
          >
            <option value="">고르지 않음</option>
            <option value="FEMALE">여성</option>
            <option value="MALE">남성</option>
          </select>
        </Field>
      </div>
    </div>
  );
}
