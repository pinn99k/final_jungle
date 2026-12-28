import {
  type FormEvent,
  type KeyboardEvent,
  type ReactNode,
  useId,
  useState,
} from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";
import type { ApiError } from "../api/client";
import { addProduct, type ProductChoices } from "../api/products";
import {
  myProductsQuery,
  productChoicesQuery,
  productFormQuery,
  PRODUCTS_KEY,
} from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { type Answer, toDetails } from "../products/answers";
import { OptionFields } from "../products/OptionFields";
import { NO_OPTIONS, problemIn, toOptions } from "../products/options";
import { PhotosField } from "../products/PhotosField";
import { QuestionFields } from "../products/QuestionFields";
import { TagSuggestions } from "../products/TagSuggestions";
import { READ_FOR_TAGS, splitTags } from "../products/tags";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button, Notice, PageTitle } from "../ui/parts";

const MOST_TAGS = 10;

/** 종류를 고르는 칸에서 '목록에 없어요'의 값. */
const NOT_LISTED = "none";

/** 기업이 상품을 올리는 화면. */
export function NewProductPage() {
  return (
    <CompanyOnly>
      <div className="mx-auto max-w-160">
        <PageTitle>상품 올리기</PageTitle>
        <NewProductForm />
      </div>
    </CompanyOnly>
  );
}

function NewProductForm() {
  const navigate = useNavigate();
  const queries = useQueryClient();
  const [photos, setPhotos] = useState<Blob[]>([]);
  const [shrinking, setShrinking] = useState(false);
  const [kind, setKind] = useState("");
  const [options, setOptions] = useState(NO_OPTIONS);
  const [answers, setAnswers] = useState<Record<string, Answer>>({});
  const [tagText, setTagText] = useState("");
  const [edits, setEdits] = useState(0);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string>();
  const choices = useQuery(productChoicesQuery);
  const kindId = Number(kind) || null;
  const form = useQuery({ ...productFormQuery(kindId), enabled: kind !== "" });

  const noticeEdit = (event: FormEvent<HTMLFormElement>) => {
    const { name } = event.target as HTMLInputElement;
    if (READ_FOR_TAGS.includes(name)) setEdits((count) => count + 1);
  };

  const changeKind = (changed: string) => {
    setKind(changed);
    // 옷의 M이 신발의 크기로 남지 않게 한다.
    setOptions({ ...options, sizes: [] });
  };

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const tags = splitTags(tagText);
    const problem = !photos.length
      ? "사진을 골라 주세요."
      : !form.data
        ? "종류에 맞는 질문을 불러온 뒤에 올릴 수 있어요."
        : tags.length > MOST_TAGS
          ? `태그는 ${MOST_TAGS}개까지 달 수 있어요.`
          : problemIn(form.data, options);
    if (problem || !form.data) {
      setError(problem);
      return;
    }
    const written = new FormData(event.currentTarget);
    const text = (name: string) => String(written.get(name));
    setSending(true);
    setError(undefined);
    addProduct(
      {
        name: text("name"),
        price: Number(text("price")),
        options: toOptions(form.data, options),
        description: text("description"),
        kindId,
        tags,
        details: toDetails(form.data, answers),
      },
      photos,
    ).then(
      () => {
        queries.invalidateQueries({ queryKey: myProductsQuery.queryKey });
        queries.invalidateQueries({ queryKey: PRODUCTS_KEY });
        navigate("/products");
      },
      (failure: ApiError) => {
        setError(failure.message);
        setSending(false);
      },
    );
  };

  return (
    <form
      onSubmit={submit}
      onChange={noticeEdit}
      onKeyDown={keepWriting}
      className="grid gap-10"
    >
      <Group title="기본 정보">
        <PhotosField
          photos={photos}
          onChange={setPhotos}
          shrinking={shrinking}
          onShrinking={setShrinking}
        />
        <Field label="이름">
          <input name="name" required maxLength={100} className={INPUT} />
        </Field>
        <Field label="가격 (원)">
          <input
            type="number"
            name="price"
            inputMode="numeric"
            required
            min={1}
            max={10_000_000}
            className={INPUT}
          />
        </Field>
        <KindField choices={choices.data} kind={kind} onKind={changeKind} />
        {!choices.data && choices.error && (
          <div>
            <FieldError>종류를 불러오지 못했어요.</FieldError>
            <Button
              tone="plain"
              className="mt-2"
              onClick={() => choices.refetch()}
            >
              다시 불러오기
            </Button>
          </div>
        )}
      </Group>
      <Group
        title={[form.data?.color && "색", form.data?.sizes && "크기", "재고"]
          .filter(Boolean)
          .join(", ")}
      >
        <OptionFields
          form={form.data}
          colors={choices.data?.colors ?? []}
          draft={options}
          onDraft={setOptions}
        />
      </Group>
      <section className="rounded-xl border border-gray-200 p-5 md:p-6">
        {form.data ? (
          <>
            <h2 className="mb-6 text-heading-20 font-bold">
              {form.data.name} 정보
            </h2>
            <QuestionFields
              form={form.data}
              answers={answers}
              onAnswer={(slot, answer) =>
                setAnswers((before) => ({ ...before, [slot]: answer }))
              }
            />
          </>
        ) : (
          <Notice onRetry={form.error ? () => form.refetch() : undefined}>
            {form.error
              ? "종류에 맞는 질문을 불러오지 못했어요."
              : kind
                ? "불러오는 중"
                : "종류를 고르면 여기에 그 종류에 맞는 질문이 나와요."}
          </Notice>
        )}
      </section>
      <Group title="상품 설명">
        <Field
          label="설명 글"
          optional
          hint="사진과 위에 적은 정보만으로 알기 어려운 것을 적어 주세요."
        >
          <textarea
            name="description"
            rows={8}
            maxLength={5000}
            className={`${INPUT} py-3`}
          />
        </Field>
      </Group>
      <Group
        title="태그"
        about="손님이 “출근할 때 입을 검은 패딩”처럼 찾으면 종류, 색과 함께 태그로 찾아요."
      >
        <Field
          label="태그"
          optional
          hint="쉼표로 나눠서 10개까지 적을 수 있어요."
        >
          <input
            value={tagText}
            onChange={(event) => setTagText(event.target.value)}
            maxLength={220}
            placeholder="얇은, 출근용"
            className={INPUT}
          />
        </Field>
        {/* 글을 고치면 새로 시작해 옛 추천을 지운다. */}
        <TagSuggestions key={edits} tagText={tagText} onTagText={setTagText} />
      </Group>
      <div className="grid gap-3">
        <Button
          type="submit"
          disabled={sending || shrinking}
          className="min-h-14"
        >
          {sending ? "올리는 중" : shrinking ? "사진 줄이는 중" : "상품 올리기"}
        </Button>
        {error && <FieldError>{error}</FieldError>}
      </div>
    </form>
  );
}

/** 올린 뒤에는 고칠 수 없다. 칸에서 Enter를 눌러 덜 적은 채로 올라가지 않게 한다. */
function keepWriting(event: KeyboardEvent<HTMLFormElement>) {
  const { target, key } = event;
  if (key === "Enter" && (target as Element).matches("input:not([type=file])"))
    event.preventDefault();
}

/** 고른 종류에 따라 아래에서 묻는 것이 달라진다. */
function KindField({
  choices,
  kind,
  onKind,
}: {
  choices: ProductChoices | undefined;
  kind: string;
  onKind: (kind: string) => void;
}) {
  const domains = [...new Set(choices?.kinds.map(({ domain }) => domain))];
  return (
    <Field label="종류">
      <select
        name="kind"
        required
        value={kind}
        onChange={(event) => onKind(event.target.value)}
        className={INPUT}
      >
        <option value="" disabled>
          골라 주세요
        </option>
        {domains.map((domain) => (
          <optgroup key={domain} label={domain}>
            {choices?.kinds
              .filter((choice) => choice.domain === domain)
              .map(({ id, name }) => (
                <option key={id} value={id}>
                  {name}
                </option>
              ))}
          </optgroup>
        ))}
        <option value={NOT_LISTED}>목록에 없어요</option>
      </select>
    </Field>
  );
}

/** 쓰임이 같은 칸을 제목 하나로 묶는다. */
function Group({
  title,
  about,
  children,
}: {
  title: string;
  about?: string;
  children: ReactNode;
}) {
  const id = useId();
  return (
    <section
      aria-labelledby={id}
      className="grid gap-5 border-t border-gray-200 pt-6"
    >
      <div>
        <h2 id={id} className="text-heading-20 font-bold">
          {title}
        </h2>
        {about && <p className="mt-1 text-body-14 text-gray-500">{about}</p>}
      </div>
      {children}
    </section>
  );
}
