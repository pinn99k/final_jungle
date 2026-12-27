import {
  type ChangeEvent,
  type FormEvent,
  type ReactNode,
  useCallback,
  useId,
  useRef,
  useState,
} from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";
import type { ApiError } from "../api/client";
import { addProduct } from "../api/products";
import {
  myProductsQuery,
  productChoicesQuery,
  productsQuery,
} from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { shrinkPhoto } from "../products/shrinkPhoto";
import { TagSuggestions } from "../products/TagSuggestions";
import { READ_FOR_TAGS, splitTags } from "../products/tags";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button, PageTitle } from "../ui/parts";

const MOST_TAGS = 10;

/** 기업이 상품을 올리는 화면. */
export function NewProductPage() {
  return (
    <CompanyOnly>
      <div className="mx-auto max-w-160">
        <PageTitle>상품 올리기</PageTitle>
        <ProductForm />
      </div>
    </CompanyOnly>
  );
}

function ProductForm() {
  const navigate = useNavigate();
  const queries = useQueryClient();
  const [photo, setPhoto] = useState<Blob>();
  const [shrinking, setShrinking] = useState(false);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string>();
  const [tagText, setTagText] = useState("");
  const [edits, setEdits] = useState(0);

  const noticeEdit = (event: FormEvent<HTMLFormElement>) => {
    const { name } = event.target as HTMLInputElement;
    if (READ_FOR_TAGS.includes(name)) setEdits((count) => count + 1);
  };

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!photo) {
      setError("사진을 골라 주세요.");
      return;
    }
    const form = new FormData(event.currentTarget);
    const text = (name: string) => String(form.get(name));
    const tags = splitTags(tagText);
    if (tags.length > MOST_TAGS) {
      setError(`태그는 ${MOST_TAGS}개까지 달 수 있어요.`);
      return;
    }
    setSending(true);
    setError(undefined);
    addProduct(
      {
        name: text("name"),
        price: Number(text("price")),
        stock: Number(text("stock")),
        material: text("material"),
        care: text("care"),
        sizeGuide: text("sizeGuide"),
        kindId: Number(text("kind")) || null,
        color: text("color") || null,
        tags,
      },
      photo,
    ).then(
      () => {
        queries.invalidateQueries({ queryKey: myProductsQuery.queryKey });
        queries.invalidateQueries({ queryKey: productsQuery.queryKey });
        navigate("/products");
      },
      (failure: ApiError) => {
        setError(failure.message);
        setSending(false);
      },
    );
  };

  return (
    <form onSubmit={submit} onChange={noticeEdit} className="grid gap-10">
      <Group title="기본 정보">
        <PhotoField
          photo={photo}
          onChange={setPhoto}
          onShrinking={setShrinking}
        />
        <Field label="이름">
          <input name="name" required maxLength={100} className={INPUT} />
        </Field>
        <div className="grid gap-5 md:grid-cols-2">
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
          <Field label="재고 (개)">
            <input
              type="number"
              name="stock"
              inputMode="numeric"
              required
              min={1}
              max={100_000}
              className={INPUT}
            />
          </Field>
        </div>
      </Group>
      <SearchFields tagText={tagText} onTagText={setTagText} />
      <Group
        title="AI가 답할 때 쓰는 정보"
        about="비워도 돼요. 적어 두면 AI가 손님의 질문에 답할 때 써요."
      >
        <Field label="소재" optional>
          <input name="material" maxLength={500} className={INPUT} />
        </Field>
        <Field label="세탁 방법" optional>
          <input name="care" maxLength={500} className={INPUT} />
        </Field>
        <Field label="사이즈표" optional>
          <textarea
            name="sizeGuide"
            rows={4}
            maxLength={2000}
            className={`${INPUT} py-3`}
          />
        </Field>
      </Group>
      <Group
        title="태그 추천"
        about="위에 적은 글을 보고 손님이 찾을 만한 태그를 골라요. 넣은 것만 태그 칸에 들어가요."
      >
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

/** 손님이 문장으로 찾을 때 쓰는 칸. */
function SearchFields({
  tagText,
  onTagText,
}: {
  tagText: string;
  onTagText: (tagText: string) => void;
}) {
  const { data: choices, error, refetch } = useQuery(productChoicesQuery);
  const domains = [...new Set(choices?.kinds.map(({ domain }) => domain))];

  return (
    <Group
      title="손님이 찾을 때 쓰는 정보"
      about="손님이 “출근할 때 입을 검은 패딩”처럼 찾으면 이 정보로 찾아요."
    >
      <div className="grid gap-5 md:grid-cols-2">
        <Field label="종류">
          <select name="kind" required defaultValue="" className={INPUT}>
            <option value="" disabled>
              골라 주세요
            </option>
            {domains.map((domain) => (
              <optgroup key={domain} label={domain}>
                {choices?.kinds
                  .filter((kind) => kind.domain === domain)
                  .map(({ id, name }) => (
                    <option key={id} value={id}>
                      {name}
                    </option>
                  ))}
              </optgroup>
            ))}
            <option value="none">목록에 없어요</option>
          </select>
        </Field>
        <Field label="색" optional>
          <select name="color" defaultValue="" className={INPUT}>
            <option value="">고르지 않을게요</option>
            {choices?.colors.map((color) => (
              <option key={color}>{color}</option>
            ))}
          </select>
        </Field>
      </div>
      <Field
        label="태그"
        optional
        hint="쉼표로 나눠서 10개까지 적을 수 있어요."
      >
        <input
          value={tagText}
          onChange={(event) => onTagText(event.target.value)}
          maxLength={220}
          placeholder="얇은, 출근용"
          className={INPUT}
        />
      </Field>
      {!choices && error && (
        <div>
          <FieldError>종류와 색을 불러오지 못했어요.</FieldError>
          <Button tone="plain" className="mt-2" onClick={() => refetch()}>
            다시 불러오기
          </Button>
        </div>
      )}
    </Group>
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

/** 고른 사진을 줄여서 보여 준다. 올라갈 사진 그대로다. */
function PhotoField({
  photo,
  onChange,
  onShrinking,
}: {
  photo: Blob | undefined;
  onChange: (photo: Blob | undefined) => void;
  onShrinking: (shrinking: boolean) => void;
}) {
  const [failed, setFailed] = useState(false);
  const picks = useRef(0);

  const pick = (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    // 줄이는 동안 다른 사진을 고르면 나중에 고른 것만 쓴다.
    const turn = ++picks.current;
    setFailed(false);
    onChange(undefined);
    onShrinking(file !== undefined);
    if (!file) return;
    shrinkPhoto(file).then(
      (small) => {
        if (turn !== picks.current) return;
        onChange(small);
        onShrinking(false);
      },
      () => {
        if (turn !== picks.current) return;
        setFailed(true);
        onShrinking(false);
      },
    );
  };

  return (
    <div>
      <Field label="사진">
        <input
          type="file"
          name="image"
          accept="image/*"
          required
          onChange={pick}
          className={`${INPUT} py-1.5 file:mr-4 file:min-h-9 file:rounded-lg file:border-0 file:bg-gray-100 file:px-3 file:text-body-14 file:font-bold`}
        />
      </Field>
      {failed && (
        <FieldError>열 수 없는 사진이에요. 다른 사진을 골라 주세요.</FieldError>
      )}
      {photo && <Preview photo={photo} />}
    </div>
  );
}

function Preview({ photo }: { photo: Blob }) {
  const show = useCallback(
    (image: HTMLImageElement) => {
      const url = URL.createObjectURL(photo);
      image.src = url;
      return () => URL.revokeObjectURL(url);
    },
    [photo],
  );

  return (
    <img
      ref={show}
      alt="고른 사진"
      className="mt-3 size-40 rounded-lg bg-gray-100 object-cover"
    />
  );
}
