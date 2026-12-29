import { type FormEvent, useEffect, useId, useRef, useState } from "react";
import { FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button, FOCUS } from "../ui/parts";
import { linesOf, sourceOf, type Story } from "./script";
import { type ScriptProduct, ScriptProductMark } from "./ScriptProduct";

/** 임시. 말로 1분쯤이다. */
const MAX_WORDS = 400;

/** 고치거나 뺀 것. */
export type StoryChange = Partial<Pick<Story, "lines" | "removed">>;

type Props = {
  stories: Story[];
  products: ScriptProduct[];
  /** 저장을 마치고 stories가 바뀌면 끝난다. 실패는 까닭을 적은 Error로 알린다. */
  onChange: (storyId: string, change: StoryChange) => Promise<unknown>;
  /** 승인한 뒤에는 읽기만 한다. */
  readOnly?: boolean;
};

/** AI가 쓴 대본을 이야기마다 읽고, 고치고, 빼는 목록(R-1004). */
export function ScriptReview({ stories, products, onChange, readOnly }: Props) {
  return (
    <ol className="divide-y divide-gray-200 border-y border-gray-200">
      {stories.map((story, index) => (
        <li key={story.id} className="flex gap-3 py-3">
          <ScriptProductMark
            product={products.find(({ id }) => id === story.productId)}
          >
            {index === 0 ? "시작" : "모두"}
          </ScriptProductMark>
          <StoryRow
            story={story}
            onChange={
              readOnly ? undefined : (change) => onChange(story.id, change)
            }
          />
        </li>
      ))}
    </ol>
  );
}

function StoryRow({
  story,
  onChange,
}: {
  story: Story;
  onChange?: (change: StoryChange) => Promise<unknown>;
}) {
  const { topic, lines, removed } = story;
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const row = useRef<HTMLDivElement>(null);
  const moved = useRef(false);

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
    <div ref={row} className="min-w-0 flex-1 break-keep wrap-anywhere">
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
      {editing ? (
        <StoryEditor
          story={story}
          saving={saving}
          onSave={(next) => change({ lines: next })}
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
          <p className="text-body-15">{lines.join(" ")}</p>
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

/** 한 줄에 한 문장씩 고친다. */
function StoryEditor({
  story: { topic, lines, must },
  saving,
  onSave,
  onRemove,
  onCancel,
}: {
  story: Story;
  saving: boolean;
  onSave: (lines: string[]) => void;
  onRemove: () => void;
  onCancel: () => void;
}) {
  const hint = useId();
  const [text, setText] = useState(lines.join("\n"));
  const next = linesOf(text);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (next.join("\n") === lines.join("\n")) onCancel();
    else onSave(next);
  };

  return (
    <form onSubmit={submit}>
      <textarea
        autoFocus
        required
        rows={Math.max(3, lines.length + 1)}
        maxLength={MAX_WORDS}
        value={text}
        aria-label={`${topic}에서 할 말`}
        aria-describedby={hint}
        onChange={(event) => setText(event.target.value)}
        className={`${INPUT} py-3`}
      />
      <p id={hint} className="mt-1 text-caption-13 text-gray-500">
        한 줄에 한 문장씩 적어요.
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
