import {
  type FormEvent,
  type KeyboardEvent,
  type ReactNode,
  useId,
  useState,
} from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useNavigate, useSearchParams } from "react-router";
import type { ApiError } from "../api/client";
import {
  addProduct,
  type NewProduct,
  type MyProduct,
  type Submission,
} from "../api/products";
import {
  appealSourceQuery,
  myProductsQuery,
  PRODUCT_REVIEWS_KEY,
  popularTagsQuery,
  productChoicesQuery,
  productFormQuery,
  PRODUCTS_KEY,
} from "../api/queries";
import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";
import type { Member } from "../api/auth";
import { DemoQualification } from "../products/DemoQualification";
import { demoRequirement, type DemoProof } from "../products/demoProof";
import { CompanyOnly } from "../auth/CompanyOnly";
import { type Answer, toDetails } from "../products/answers";
import { Choices } from "../products/Choices";
import { KindField } from "../products/KindField";
import { ModelField } from "../products/ModelField";
import { OptionFields } from "../products/OptionFields";
import { NO_OPTIONS, problemIn, toOptions } from "../products/options";
import { ListingPreview } from "../products/ListingPreview";
import { PhotosField } from "../products/PhotosField";
import { QuestionFields } from "../products/QuestionFields";
import { TagSuggestions } from "../products/TagSuggestions";
import { UploadCheck } from "../products/UploadCheck";
import { READ_FOR_TAGS, splitWritten } from "../products/tags";
import { useModelDraft } from "../products/useModelDraft";
import { Field, FieldError } from "../ui/Field";
import { INPUT, keepNumber } from "../ui/input";
import { Button, Notice } from "../ui/parts";
import { ListingGuide, ListingChecklist } from "../products/ListingGuide";
import {
  goToGroup,
  sectionsReady,
  validateListingField,
} from "../products/listingRules";
import { wonInWords } from "../ui/format";

const MOST_TAGS = 10;

/** 서버의 말이 그대로는 이 화면에 맞지 않는 것. */
const FAILURES: Record<string, string> = {
  NETWORK:
    "답을 받지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요. 같은 상품이 두 번 올라가지는 않아요.",
  IDEMPOTENCY_KEY_REUSED:
    "앞서 누른 상품이 이미 올라갔어요. 내 상품에서 확인해 주세요.",
};

/** 기업이 상품을 올리는 화면. */
export function NewProductPage() {
  const [params] = useSearchParams();
  const id = params.get("appeal");
  return (
    <CompanyOnly>
      <div className="new-product">
        <ListingGuide appeal={id !== null} />
        {id !== null ? (
          <AppealForm id={Number(id)} />
        ) : import.meta.env.DEV ? (
          <DemoProductForm />
        ) : (
          <NewProductForm />
        )}
      </div>
    </CompanyOnly>
  );
}

function AppealForm({ id }: { id: number }) {
  const company = useMember();
  const { lost, token } = useNotificationSession();
  const valid = Number.isSafeInteger(id) && id > 0;
  const source = useQuery({
    ...appealSourceQuery(company?.id ?? 0, id, token),
    enabled: valid && !!company && !lost,
  });
  if (!company || lost)
    return (
      <Notice onRetry={() => location.reload()}>
        로그인 정보가 바뀌었어요. 새로고침해 주세요.
      </Notice>
    );
  if (source.error)
    return (
      <Notice onRetry={() => source.refetch()}>
        반려 내역을 불러오지 못했어요.
      </Notice>
    );
  if (valid && !source.isFetchedAfterMount)
    return <Notice>반려 내역을 확인하고 있어요.</Notice>;
  if (!valid || !source.data)
    return (
      <Notice>
        이의를 제기할 수 없는 신청이에요.{" "}
        <Link className="underline" to="/products">
          내 상품 보기
        </Link>
      </Notice>
    );
  return (
    <NewProductForm
      key={company.id + "-" + id}
      company={company}
      original={{ id, name: source.data.name, reason: source.data.reason }}
    />
  );
}

function DemoProductForm() {
  const company = useMember();
  const { lost } = useNotificationSession();
  if (lost || !company)
    return (
      <Notice onRetry={() => location.reload()}>
        로그인 정보가 바뀌었어요. 새로고침해 주세요.
      </Notice>
    );
  return <NewProductForm key={company.id} company={company} />;
}

function NewProductForm({
  company,
  original,
}: {
  company?: Member;
  original?: { id: number; name: string; reason: string | null };
}) {
  const [proof, setProof] = useState<DemoProof>();
  const navigate = useNavigate();
  const queries = useQueryClient();
  const [name, setName] = useState(original?.name ?? "");
  const [explanation, setExplanation] = useState("");
  const [price, setPrice] = useState("");
  const [photos, setPhotos] = useState<Blob[]>([]);
  const draft = useModelDraft(photos);
  const [shrinking, setShrinking] = useState(false);
  const [kind, setKind] = useState("");
  const [options, setOptions] = useState(NO_OPTIONS);
  const [answers, setAnswers] = useState<Record<string, Answer>>({});
  const [tags, setTags] = useState<string[]>([]);
  const [edits, setEdits] = useState(0);
  const [writing, setWriting] = useState({ colors: "", sizes: "" });
  const [newTags, setNewTags] = useState("");
  const [problem, setProblem] = useState<{ group: string; message: string }>();
  /** 다 적어서, 올리기 전에 확인받는 상품. */
  const [checking, setChecking] = useState<NewProduct>();
  // 이 화면에서 올리는 상품은 하나다. 답을 못 받아 몇 번을 다시 눌러도 같은 번호로 보내 두 개가 되지 않게 한다.
  const [requestId] = useState(() => crypto.randomUUID());
  const upload = useMutation<MyProduct | Submission, ApiError, NewProduct>({
    mutationFn: (product) =>
      addProduct(requestId, product, photos, draft.model),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onSuccess: () => {
      queries.invalidateQueries({ queryKey: myProductsQuery.queryKey });
      queries.invalidateQueries({ queryKey: PRODUCT_REVIEWS_KEY });
      queries.invalidateQueries({ queryKey: PRODUCTS_KEY });
    },
  });
  const failure =
    upload.error && (FAILURES[upload.error.code] ?? upload.error.message);
  const choices = useQuery(productChoicesQuery);
  const kindId = Number(kind) || null;
  const kindName = choices.data?.kinds.find(({ id }) => id === kindId)?.name;
  const form = useQuery({ ...productFormQuery(kindId), enabled: kind !== "" });
  const popularTags = useQuery(popularTagsQuery(kindId));
  // 분야를 바꿔 종류가 비면, 전에 읽은 '목록에 없어요'의 질문이 남아 있어도 보이지 않게 한다.
  const questions = kind ? form.data : undefined;

  const requirement =
    import.meta.env.DEV && questions && kindId
      ? demoRequirement(questions, answers)
      : undefined;
  const stockIssue =
    questions &&
    problemIn(questions, options, [
      questions.color ? writing.colors : "",
      questions.sizes ? writing.sizes : "",
    ]);
  const sections = sectionsReady(
    questions,
    name,
    price,
    photos.length > 0,
    options,
    stockIssue,
    answers,
  );

  if (requirement)
    sections.splice(1, 0, {
      id: "qualification",
      label: "판매 자격",
      done: !!proof,
    });

  if (original)
    sections.unshift({
      id: "appeal",
      label: "이의제기 사유",
      done: !!explanation.trim(),
    });

  const noticeEdit = (event: FormEvent<HTMLFormElement>) => {
    setProblem(undefined);
    const { name } = event.target as HTMLInputElement;
    if (READ_FOR_TAGS.includes(name)) setEdits((count) => count + 1);
  };

  const changeKind = (changed: string) => {
    setKind(changed);
    setProof(undefined);
    setProblem(undefined);
    // 찾기나 분야로 바꾸면 폼에 change가 오지 않아, 앞의 종류로 받은 태그 추천이 남는다.
    setEdits((count) => count + 1);
  };

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (draft.pending || shrinking || upload.isPending) return;
    const written = new FormData(event.currentTarget);
    // 종류에 따라 없는 칸도 있다.
    const text = (name: string) => String(written.get(name) ?? "");
    // 넣기를 누르지 않고 올려도 적은 태그가 빠지지 않게 한다. 칸을 떠날 때 넣으면 버튼이 밀려 누른 것이 빗나간다.
    const allTags = [...new Set([...tags, ...splitWritten(newTags)])];
    const correct = (group: string, message: string) => {
      setProblem({ group, message });
      goToGroup(group);
    };
    upload.reset();
    if (!questions)
      return correct(
        "category",
        "종류에 맞는 질문을 불러온 뒤에 올릴 수 있어요.",
      );
    if (requirement && !proof)
      return correct(
        "qualification",
        "이 상품에 사용할 신고증을 확인해 주세요.",
      );
    if (!photos.length) return correct("basic", "사진을 골라 주세요.");
    if (stockIssue) return correct("stock", stockIssue);
    if (allTags.length > MOST_TAGS)
      return correct("tags", `태그는 ${MOST_TAGS}개까지 달 수 있어요.`);
    setProblem(undefined);
    setChecking({
      appeal: original
        ? { originalId: original.id, explanation: explanation.trim() }
        : undefined,
      name: text("name").trim(),
      price: Number(text("price")),
      options: toOptions(questions, options),
      description: text("description"),
      kindId,
      tags: allTags,
      details: toDetails(questions, answers),
    });
  };

  return (
    <form
      onSubmit={submit}
      onInputCapture={validateListingField}
      onBlurCapture={validateListingField}
      onChange={noticeEdit}
      onKeyDown={keepWriting}
      onWheel={keepNumber}
      className="product-form"
    >
      {original && (
        <Group
          anchor="appeal"
          title={`원래 접수 #${original.id} · ${original.name}`}
        >
          <p className="rounded-xl bg-gray-50 p-4 text-body-15 whitespace-pre-wrap wrap-anywhere">
            반려 사유 · {original.reason}
          </p>
          <Field
            label="이의제기 사유"
            hint="반려 시 사진과 입력 정보가 삭제돼요. 같은 상품의 사진과 정보를 다시 올려 주세요. 신청당 한 번만 이의를 제기할 수 있어요."
          >
            <textarea
              name="explanation"
              value={explanation}
              onChange={(e) => setExplanation(e.target.value)}
              className={INPUT + " py-3"}
              rows={4}
              required
              maxLength={1000}
              placeholder="운영자가 다시 확인할 내용을 적어 주세요. (최대 1,000자)"
            />
          </Field>
        </Group>
      )}
      {/* 아래에서 묻는 것이 모두 종류를 따라 바뀌어 맨 먼저 고른다. */}
      <Group anchor="category" problem={problem} title="상품 종류">
        <KindField
          kinds={choices.data?.kinds ?? []}
          kind={kind}
          onKind={changeKind}
        />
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
        {import.meta.env.DEV && company && requirement && (
          <Group anchor="qualification" title="판매 자격" problem={problem}>
            <DemoQualification
              key={requirement.key}
              company={company}
              requirement={requirement}
              selected={proof}
              onUse={(next) => {
                setProof(next);
                setProblem(undefined);
              }}
            />
          </Group>
        )}
        {questions && !questions.automaticApproval && !requirement && (
          <p
            role="status"
            className="rounded-lg bg-brand-50 px-4 py-3 text-body-14 font-semibold break-keep text-brand-900"
          >
            {kindName
              ? "판매 조건을 확인해야 하는 종류예요."
              : "목록에 없는 종류예요."}{" "}
            운영자가 승인한 뒤에만 공개돼요.
          </p>
        )}
      </Group>
      <Group anchor="basic" problem={problem} title="기본 정보">
        <PhotosField
          photos={photos}
          onChange={(change) => {
            draft.photosChanged();
            setPhotos(change);
          }}
          shrinking={shrinking}
          onShrinking={setShrinking}
        />
        <p className="text-caption-13 break-keep text-gray-500">
          AI 검수 시 상품명, 종류, 설명과 사진이 해외에서 처리될 수 있어요.
          개인정보는 빼 주세요.
        </p>
        {photos.length > 0 && (
          <ModelField
            draft={draft}
            disabled={shrinking || upload.isPending}
            name={name.trim()}
            price={Number(price)}
          />
        )}
        <Field
          label="상품명"
          hint="브랜드와 제품명, 용량이나 구성 수량을 적어 주세요."
        >
          <input
            name="name"
            defaultValue={original?.name}
            required
            maxLength={100}
            placeholder="예: 포근상점 경량 패딩 재킷"
            onChange={(event) => setName(event.target.value)}
            className={INPUT}
          />
        </Field>
        <Field
          label="판매가 (원)"
          hint="100원부터 1,000만 원까지 입력할 수 있어요."
        >
          <input
            type="number"
            name="price"
            placeholder="판매 가격"
            onChange={(event) => setPrice(event.target.value)}
            inputMode="numeric"
            required
            min={100}
            max={10_000_000}
            className={INPUT}
          />
        </Field>
        {Number(price) >= 100 &&
          Number(price) <= 10_000_000 &&
          Number.isInteger(Number(price)) && (
            <span className="-mt-3 text-body-14 font-bold text-brand-600">
              {wonInWords(Number(price))}
            </span>
          )}
      </Group>
      <Group anchor="stock" problem={problem} title="옵션과 재고">
        <OptionFields
          form={questions}
          colors={choices.data?.colors ?? []}
          draft={options}
          onDraft={setOptions}
          writing={writing}
          onWrite={(next) => {
            setProblem(undefined);
            setWriting(next);
          }}
        />
      </Group>
      <Group anchor="notices" title="상품 고시정보">
        {questions ? (
          <QuestionFields
            form={questions}
            answers={answers}
            onAnswer={(slot, answer) => {
              const next = { ...answers, [slot]: answer };
              if (
                import.meta.env.DEV &&
                requirement &&
                !demoRequirement(questions, next)
              )
                setProof(undefined);
              setAnswers(next);
            }}
          />
        ) : (
          <Notice onRetry={form.error ? () => form.refetch() : undefined}>
            {form.error
              ? "종류에 맞는 질문을 불러오지 못했어요."
              : kind
                ? "불러오는 중"
                : "상품 종류를 고르면 입력할 항목이 나타납니다."}
          </Notice>
        )}
      </Group>
      <Group anchor="description" title="상품 설명">
        <Field
          label="설명 글"
          optional
          hint="사진과 위에 적은 정보만으로 알기 어려운 것을 적어 주세요."
        >
          <textarea
            name="description"
            rows={5}
            placeholder="구성품, 사용 방법, 중고 상품의 사용 흔적이나 하자 등을 적어 주세요."
            maxLength={5000}
            className={`${INPUT} py-3`}
          />
        </Field>
      </Group>
      <Group
        anchor="tags"
        problem={problem}
        title="태그"
        about="손님이 “출근할 때 입을 검은 패딩”처럼 찾으면 종류, 색과 함께 태그로 찾아요."
      >
        <Choices
          label="태그"
          optional
          hint={
            popularTags.data?.length
              ? `${kindName}에 자주 쓰는 태그예요. 이 상품에 맞는 것만 ${MOST_TAGS}개까지 골라 주세요.`
              : `${popularTags.error ? "자주 쓰는 태그를 불러오지 못했어요. " : ""}${MOST_TAGS}개까지 달 수 있어요.`
          }
          example="예: 얇은, 출근용"
          maxLength={220}
          name="newTags"
          writing={newTags}
          onWrite={(next) => {
            setProblem(undefined);
            setNewTags(next);
          }}
          choices={popularTags.data ?? []}
          chosen={tags}
          onChange={setTags}
        />
        {/* 글을 고치면 새로 시작해 앞서 찾은 것을 지운다. */}
        <TagSuggestions key={edits} tags={tags} onTags={setTags} />
      </Group>
      <aside className="listing-side" aria-label="상품 등록 준비">
        <ListingPreview name={name} price={price} photo={photos[0]} />
        <ListingChecklist sections={sections}>
          <Button
            type="submit"
            disabled={upload.isPending || shrinking || draft.pending}
            className="min-h-14"
          >
            {upload.isPending
              ? "올리는 중"
              : shrinking
                ? "사진 줄이는 중"
                : draft.pending
                  ? "3D 준비 중"
                  : original
                    ? "이의제기 내용 확인"
                    : "상품 올리기"}
          </Button>
          {failure && <FieldError>{failure}</FieldError>}
          <p className="listing-after text-body-14 break-keep text-gray-500">
            검수를 통과하면 공개돼요. 등록 후에는 가격과 재고만 바꿀 수 있어요.
          </p>
        </ListingChecklist>
      </aside>
      {checking && questions && (
        <UploadCheck
          product={checking}
          photos={photos}
          kindName={kindName}
          questions={questions}
          demoProof={
            import.meta.env.DEV && requirement && proof
              ? { label: requirement.label, value: proof.number }
              : undefined
          }
          uploading={upload.isPending}
          failure={failure}
          onUpload={() =>
            // 올리는 동안 다른 화면으로 간 사람은 끌고 오지 않는다. 떠나면 불리지 않는다.
            upload.mutate(checking, {
              // 뒤로 가기로 돌아와 같은 상품을 또 올리지 않게 이 화면을 기록에서 바꾼다.
              onSuccess: (result) =>
                "submissionId" in result
                  ? navigate("/products", {
                      replace: true,
                      state: { submitted: result.submissionId },
                    })
                  : navigate(`/products/${result.id}/uploaded`, {
                      replace: true,
                    }),
            })
          }
          onClose={() => setChecking(undefined)}
        />
      )}
    </form>
  );
}

/** 칸에서 Enter를 눌러 덜 적은 채로 올라가지 않게 한다. */
function keepWriting(event: KeyboardEvent<HTMLFormElement>) {
  const { target, key } = event;
  if (key === "Enter" && (target as Element).matches("input:not([type=file])"))
    event.preventDefault();
}

/** 쓰임이 같은 칸을 제목 하나로 묶는다. */
function Group({
  anchor,
  problem,
  title,
  about,
  children,
}: {
  anchor: string;
  problem?: { group: string; message: string };
  title: string;
  about?: string;
  children: ReactNode;
}) {
  const id = useId();
  return (
    <section
      id={anchor}
      aria-labelledby={id}
      className="product-group grid min-w-0 gap-5 border-t border-gray-200 pt-7"
    >
      <div>
        <h2 id={id} tabIndex={-1} className="text-heading-20 font-bold">
          {title}
        </h2>
        {about && <p className="mt-1 text-body-14 text-gray-500">{about}</p>}
        {problem?.group === anchor && (
          <FieldError>{problem.message}</FieldError>
        )}
      </div>
      {children}
    </section>
  );
}
