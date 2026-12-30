import { type FormEvent, useEffect, useId, useRef, useState } from "react";
import type { Story } from "../api/aiBroadcasts";
import { FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { NextIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import { BLANKS, groupStories, linesOf, sourceOf, withPrice } from "./script";
import { type ScriptProduct, ScriptProductMark } from "./ScriptProduct";

/** 임시. */
const MAX_WORDS = 400;

/** 고치거나 뺀 것. */
export type StoryChange = Partial<Pick<Story, "examples" | "removed">>;

type Props = {
  stories: Story[];
  products: ScriptProduct[];
  /** AI가 정한 소개 순서. */
  order: number[];
  /** 저장을 마치고 stories가 바뀌면 끝난다. 실패는 까닭을 적은 Error로 알린다. */
  onChange: (storyId: string, change: StoryChange) => Promise<unknown>;
  /** 고치거나 저장하는 이야기가 늘고 줄 때. */
  onBusy: (change: 1 | -1) => void;
  /** 승인한 뒤에는 읽기만 한다. */
  readOnly?: boolean;
};

/** AI가 쓴 대본을 상품마다 접어 두고, 펼쳐서 읽고, 고치고, 빼는 목록(R-1004). */
export function ScriptReview({
  stories,
  products,
  order,
  onChange,
  onBusy,
  readOnly,
}: Props) {
  return (
    <ol className="divide-y divide-gray-200 border-y border-gray-200">
      {groupStories(stories, order).map((group, index) => {
        const product = products.find(({ id }) => id === group.productId);
        return (
          <li key={group.forEvents ? "events" : (group.productId ?? "all")}>
            {/* 첫 상품은 펼쳐 두어 무엇을 읽는 화면인지 바로 보이게 한다. */}
            <details open={index === 0} className="group/product">
              <summary
                className={`flex cursor-pointer list-none items-center gap-3 rounded-lg py-3 [&::-webkit-details-marker]:hidden ${FOCUS}`}
              >
                <ScriptProductMark product={product}>
                  {group.forEvents ? "알림" : "모두"}
                </ScriptProductMark>
                <span className="min-w-0 flex-1 break-keep wrap-anywhere">
                  <b className="line-clamp-2 text-body-15">
                    {product
                      ? `${index + 1}. ${product.name}`
                      : group.forEvents
                        ? "일이 생겼을 때 하는 말"
                        : "상품과 상관없이 하는 말"}
                  </b>
                  <span className="line-clamp-1 text-body-14 text-gray-500">
                    이야기 {group.stories.length}개:{" "}
                    {group.stories.map(({ topic }) => topic).join(", ")}
                  </span>
                </span>
                <NextIcon className="size-4 shrink-0 rotate-90 text-gray-500 group-open/product:-rotate-90 motion-safe:transition-transform" />
              </summary>
              {group.forEvents && (
                <p className="mb-2 text-body-14 break-keep text-gray-500">
                  방송하다가 이런 일이 생기면 하던 말을 멈추고 알려요. {"{ }"}{" "}
                  자리에는 그때 상품 이름과 숫자가 들어가요.
                </p>
              )}
              <ul className="mb-4 divide-y divide-gray-200 rounded-xl bg-gray-50 px-4">
                {group.stories.map((story) => (
                  <li key={story.id} className="py-3">
                    <StoryRow
                      story={story}
                      price={product?.price}
                      onBusy={onBusy}
                      onChange={
                        readOnly
                          ? undefined
                          : (change) => onChange(story.id, change)
                      }
                    />
                  </li>
                ))}
              </ul>
            </details>
          </li>
        );
      })}
    </ol>
  );
}

function StoryRow({
  story,
  price,
  onBusy,
  onChange,
}: {
  story: Story;
  price?: number;
  onBusy: Props["onBusy"];
  onChange?: (change: StoryChange) => Promise<unknown>;
}) {
  const { topic, when, examples, removed } = story;
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const row = useRef<HTMLDivElement>(null);
  const moved = useRef(false);

  const busy = onChange !== undefined && (editing || saving);
  useEffect(() => {
    if (!busy) return;
    onBusy(1);
    return () => onBusy(-1);
  }, [busy, onBusy]);

  // 누른 버튼이 사라지면 키보드로 쓰는 사람이 처음부터 다시 찾아와야 한다. 그 자리에 새로 나온 버튼으로 옮긴다.
  useEffect(() => {
    // 저장하는 동안에는 버튼이 막혀 있어 옮길 수 없다.
    if (saving || !moved.current) return;
    moved.current = false;
    row.current?.querySelector("button")?.focus();
  }, [editing, saving]);

  const change = (next: StoryChange) => {
    setSaving(true);
    setError("");
    moved.current = true;
    onChange?.(next)
      .then(
        () => setEditing(false),
        (failure: Error) => {
          moved.current = false;
          setError(failure.message);
        },
      )
      .finally(() => setSaving(false));
  };

  const source = sourceOf(story);
  const action = removed ? "다시 넣기" : "고치기";
  return (
    <div ref={row} className="min-w-0 break-keep wrap-anywhere">
      <div className="flex min-h-11 items-center justify-between gap-3">
        <h3 className="text-body-15 font-bold">{topic}</h3>
        {onChange && !editing && (
          <button
            type="button"
            disabled={saving}
            aria-label={`${topic} ${action}`}
            onClick={() =>
              removed ? change({ removed: false }) : setEditing(true)
            }
            className={`min-h-11 shrink-0 px-2 text-body-14 underline disabled:text-gray-400 ${FOCUS}`}
          >
            {action}
          </button>
        )}
      </div>
      {editing && onChange ? (
        <StoryEditor
          story={story}
          saving={saving}
          onSave={(next) => change({ examples: next })}
          onRemove={() => change({ removed: true })}
          onCancel={() => {
            moved.current = true;
            setError("");
            setEditing(false);
          }}
        />
      ) : removed ? (
        <p className="text-body-14 text-gray-500">
          뺐어요. 방송에서 말하지 않아요.
        </p>
      ) : (
        <>
          <p className="text-body-14 text-gray-500">{when.join(", ")}</p>
          {examples.map((example) => (
            <p key={example} className="mt-1 text-body-15">
              “{withPrice(example, price)}”
            </p>
          ))}
          {source && (
            <p className="mt-1 text-caption-13 text-brand-600">
              근거: {source}
            </p>
          )}
        </>
      )}
      {error && <FieldError>{error}</FieldError>}
    </div>
  );
}

/** 말투 예시를 한 줄에 하나씩 고친다. */
function StoryEditor({
  story: { topic, examples, must, event },
  saving,
  onSave,
  onRemove,
  onCancel,
}: {
  story: Story;
  saving: boolean;
  onSave: (examples: string[]) => void;
  onRemove: () => void;
  onCancel: () => void;
}) {
  const hint = useId();
  const [text, setText] = useState(examples.join("\n"));
  const next = linesOf(text);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (next.join("\n") === examples.join("\n")) onCancel();
    else onSave(next);
  };

  return (
    <form onSubmit={submit}>
      <textarea
        autoFocus
        required
        rows={Math.max(3, examples.length + 1)}
        maxLength={MAX_WORDS}
        value={text}
        aria-label={`${topic} 말투 예시`}
        aria-describedby={hint}
        onChange={(event) => setText(event.target.value)}
        className={`${INPUT} py-3`}
      />
      <p id={hint} className="mt-1 text-caption-13 text-gray-500">
        {event
          ? `한 줄에 하나씩 적어요. 숫자 대신 ${BLANKS[event]}만 쓸 수 있어요. 방송할 때 채워져요.`
          : "한 줄에 하나씩 적어요. {가격} 자리에는 그때 가격이 들어가요."}
        {must.length > 0 && " 꼭 할 말이라 뺄 수는 없어요."}
      </p>
      <div className="mt-2 flex flex-wrap justify-end gap-2">
        {must.length === 0 && (
          <Button
            tone="plain"
            disabled={saving}
            onClick={onRemove}
            className="mr-auto"
          >
            빼기
          </Button>
        )}
        <Button tone="plain" disabled={saving} onClick={onCancel}>
          그대로 두기
        </Button>
        <Button
          tone="plain"
          type="submit"
          disabled={saving || next.length === 0}
        >
          {saving ? "저장하는 중" : "저장하기"}
        </Button>
      </div>
    </form>
  );
}
