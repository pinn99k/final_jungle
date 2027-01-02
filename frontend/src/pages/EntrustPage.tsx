import { type FormEvent, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate, useSearchParams } from "react-router";
import {
  type AiBroadcast,
  entrustToAi,
  type NewAiBroadcast,
} from "../api/aiBroadcasts";
import type { ApiError } from "../api/client";
import type { MyProduct } from "../api/products";
import {
  aiAvailabilityQuery,
  myBroadcastsQuery,
  myProductsQuery,
} from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { pickedFrom } from "../studio/picked";
import { ProductPicker } from "../studio/ProductPicker";
import { earliestStart, leadText } from "../studio/startTime";
import { Field, FieldError } from "../ui/Field";
import { fromKoreanInput } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 서버의 말이 그대로는 이 화면에 맞지 않는 것. */
const FAILURES: Record<string, string> = {
  NETWORK:
    "답을 받지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요. 같은 방송이 두 번 생기지는 않아요.",
  IDEMPOTENCY_KEY_REUSED:
    "앞서 누른 방송이 이미 맡겨졌어요. 내 방송에서 확인해 주세요.",
};

/** 기업이 AI에게 방송을 맡기는 화면(R-1001). */
export function EntrustPage() {
  return (
    <CompanyOnly>
      <div className="assignment-page">
        <PageTitle>AI에게 맡기기</PageTitle>
        <Entrust />
      </div>
    </CompanyOnly>
  );
}

function Entrust() {
  const ai = useQuery(aiAvailabilityQuery);
  const { data: products, error, refetch } = useQuery(myProductsQuery);
  if (!ai.data && ai.error) {
    return <Notice onRetry={ai.refetch}>{ai.error.message}</Notice>;
  }
  if (!products && error) {
    return <Notice onRetry={refetch}>{error.message}</Notice>;
  }
  if (!ai.data || !products) return <Notice>불러오는 중</Notice>;
  if (!ai.data.open) {
    return (
      <Notice action={<LinkButton to="/studio">내 방송으로</LinkButton>}>
        AI 방송은 아직 준비하고 있어요.
      </Notice>
    );
  }
  if (products.length === 0) {
    return (
      <Notice action={<LinkButton to="/products/new">상품 올리기</LinkButton>}>
        AI는 상품 정보를 읽고 방송해요. 상품을 먼저 올려 주세요.
      </Notice>
    );
  }
  return <EntrustForm products={products} leadMinutes={ai.data.leadMinutes} />;
}

function EntrustForm({
  products,
  leadMinutes,
}: {
  products: MyProduct[];
  leadMinutes: number;
}) {
  const navigate = useNavigate();
  const queries = useQueryClient();
  // 적는 동안 min이 바뀌면 크롬이 적던 숫자를 지운다. 열어 둔 사이에 모자라게 된 시각은 서버가 막고 알린다.
  const [earliest] = useState(() => earliestStart(Date.now(), leadMinutes));
  const [params] = useSearchParams();
  const [picked, setPicked] = useState(() => pickedFrom(params, products));
  const [problem, setProblem] = useState<string>();
  // 이 화면에서 맡기는 방송은 하나다. 답을 못 받아 몇 번을 다시 눌러도 같은 번호로 보내 두 개가 되지 않게 한다.
  const [requestId] = useState(() => crypto.randomUUID());
  const entrust = useMutation<AiBroadcast, ApiError, NewAiBroadcast>({
    mutationFn: (written) => entrustToAi(requestId, written),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onSuccess: () =>
      queries.invalidateQueries({ queryKey: myBroadcastsQuery.queryKey }),
  });
  const failure =
    entrust.error && (FAILURES[entrust.error.code] ?? entrust.error.message);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const written = new FormData(event.currentTarget);
    const found = picked.length ? undefined : "소개할 상품을 담아 주세요.";
    setProblem(found);
    if (found) {
      entrust.reset();
      return;
    }
    entrust.mutate(
      {
        title: String(written.get("title")),
        productIds: picked,
        startsAt: fromKoreanInput(String(written.get("startsAt"))),
      },
      // 뒤로 가기로 돌아와 같은 방송을 또 맡기지 않게 이 화면을 기록에서 바꾼다.
      {
        onSuccess: ({ id }) => navigate(`/studio/ai/${id}`, { replace: true }),
      },
    );
  };

  return (
    <form onSubmit={submit} className="assignment-form">
      <div className="assignment-fields">
        <Field label="방송 제목">
          <input
            name="title"
            required
            maxLength={100}
            placeholder="시청자에게 보일 방송 제목"
            className={INPUT}
          />
        </Field>
        <Field
          label="시작 시각"
          hint={`이 시각에 AI가 방송을 시작해요. 지금부터 ${leadText(leadMinutes)} 뒤부터 고를 수 있어요.`}
        >
          <input
            type="datetime-local"
            name="startsAt"
            required
            min={earliest}
            className={INPUT}
          />
        </Field>
      </div>
      <fieldset className="assignment-products min-w-0 [&_button]:scroll-mb-32">
        <legend className="text-title-16 font-extrabold">
          소개할 상품{" "}
          <b aria-live="polite">{picked.length ? `${picked.length}개` : ""}</b>
        </legend>
        <p className="mt-1 mb-3 text-body-14 text-gray-500">
          소개할 순서는 AI가 정해서 대본에 보여 드려요.
        </p>
        <ProductPicker
          unordered
          products={products}
          picked={picked}
          onChange={(next) => {
            setPicked(next);
            setProblem(undefined);
          }}
        />
      </fieldset>
      <div className="assignment-submit">
        <Button type="submit" disabled={entrust.isPending} className="min-h-14">
          {entrust.isPending ? "맡기는 중" : "맡기기"}
        </Button>
        {(problem ?? failure) && <FieldError>{problem ?? failure}</FieldError>}
      </div>
    </form>
  );
}
