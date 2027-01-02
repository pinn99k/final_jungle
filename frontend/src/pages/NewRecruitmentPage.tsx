import { type FormEvent, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate, useSearchParams } from "react-router";
import type { ApiError } from "../api/client";
import type { MyProduct } from "../api/products";
import { myProductsQuery, RECRUITMENTS_KEY } from "../api/queries";
import {
  type NewRecruitment,
  postRecruitment,
  type Recruitment,
} from "../api/recruitments";
import { CompanyOnly } from "../auth/CompanyOnly";
import { pickedFrom } from "../studio/picked";
import { ProductPicker } from "../studio/ProductPicker";
import { Field, FieldError } from "../ui/Field";
import { fromKoreanInput, toKoreanInput } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 서버의 말이 그대로는 이 화면에 맞지 않는 것. */
const FAILURES: Record<string, string> = {
  NETWORK:
    "답을 받지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요. 같은 글이 두 번 올라가지는 않아요.",
  IDEMPOTENCY_KEY_REUSED:
    "앞서 누른 글이 이미 올라갔어요. 모집 글에서 확인해 주세요.",
};

/** 기업이 쇼호스트를 모집하는 글을 올리는 화면. */
export function NewRecruitmentPage() {
  return (
    <CompanyOnly>
      <div className="assignment-page">
        <PageTitle>모집 글 올리기</PageTitle>
        <NewRecruitment />
      </div>
    </CompanyOnly>
  );
}

function NewRecruitment() {
  const { data: products, error, refetch } = useQuery(myProductsQuery);
  if (!products && error) {
    return <Notice onRetry={refetch}>{error.message}</Notice>;
  }
  if (!products) return <Notice>불러오는 중</Notice>;
  if (products.length === 0) {
    return (
      <Notice action={<LinkButton to="/products/new">상품 올리기</LinkButton>}>
        무엇을 팔지 보여 줄 상품이 있어야 해요. 상품을 먼저 올려 주세요.
      </Notice>
    );
  }
  return <RecruitmentForm products={products} />;
}

function RecruitmentForm({ products }: { products: MyProduct[] }) {
  const navigate = useNavigate();
  const queries = useQueryClient();
  const [now] = useState(() => toKoreanInput(new Date()));
  const today = now.slice(0, 10);
  const [broadcastOn, setBroadcastOn] = useState("");
  const [params] = useSearchParams();
  const [picked, setPicked] = useState(() => pickedFrom(params, products));
  const [problem, setProblem] = useState<string>();
  // 이 화면에서 올리는 글은 하나다. 답을 못 받아 몇 번을 다시 눌러도 같은 번호로 보내 두 개가 되지 않게 한다.
  const [requestId] = useState(() => crypto.randomUUID());
  const upload = useMutation<Recruitment, ApiError, NewRecruitment>({
    mutationFn: (written) => postRecruitment(requestId, written),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onSuccess: () => queries.invalidateQueries({ queryKey: RECRUITMENTS_KEY }),
  });
  const failure =
    upload.error && (FAILURES[upload.error.code] ?? upload.error.message);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const written = new FormData(event.currentTarget);
    const text = (name: string) => String(written.get(name));
    const found = picked.length ? undefined : "소개할 상품을 담아 주세요.";
    setProblem(found);
    if (found) {
      upload.reset();
      return;
    }
    upload.mutate(
      {
        productIds: picked,
        broadcastOn,
        pay: Number(text("pay")),
        description: text("description"),
        applyUntil: fromKoreanInput(text("applyUntil")),
      },
      // 올리는 동안 다른 화면으로 간 사람은 끌고 오지 않는다. 떠나면 불리지 않는다.
      { onSuccess: () => navigate("/recruitments", { replace: true }) },
    );
  };

  return (
    <form onSubmit={submit} className="assignment-form">
      <div className="assignment-fields">
        <div className="assignment-dates">
          <Field label="방송 날짜" hint="시작 시각은 쇼호스트와 정해 주세요.">
            <input
              type="date"
              name="broadcastOn"
              required
              min={today}
              max={yearAfter(today)}
              value={broadcastOn}
              onChange={(event) => setBroadcastOn(event.target.value)}
              className={INPUT}
            />
          </Field>
          <Field label="지원 마감" hint="이 시각이 지나면 저절로 마감돼요.">
            <input
              type="datetime-local"
              name="applyUntil"
              required
              min={now}
              max={broadcastOn ? `${broadcastOn}T23:59` : undefined}
              className={INPUT}
            />
          </Field>
        </div>
        <Field label="보수 (원)" hint="방송 한 번에 줄 금액이에요.">
          <input
            type="number"
            name="pay"
            inputMode="numeric"
            required
            min={1}
            max={100_000_000}
            className={INPUT}
          />
        </Field>
        <Field label="원하는 방송 모습">
          <textarea
            name="description"
            required
            rows={5}
            placeholder="진행자가 직접 시연할 내용이나 강조할 점을 적어 주세요."
            maxLength={1000}
            className={`${INPUT} py-3`}
          />
        </Field>
      </div>
      <fieldset className="assignment-products">
        <legend className="text-title-16 font-extrabold">
          소개할 상품{" "}
          <b aria-live="polite">{picked.length ? `${picked.length}개` : ""}</b>
        </legend>
        <p className="mt-1 mb-3 text-body-14 text-gray-500">
          위에 있는 것부터 소개해요.
        </p>
        <ProductPicker
          products={products}
          picked={picked}
          onChange={setPicked}
        />
      </fieldset>
      <div className="assignment-submit">
        <p className="text-body-14 break-keep text-gray-500">
          올린 글은 고칠 수 없어요. 잘못 올렸으면 마감하고 새로 올려 주세요.
        </p>
        <Button type="submit" disabled={upload.isPending} className="min-h-14">
          {upload.isPending ? "올리는 중" : "모집 글 올리기"}
        </Button>
        {(problem ?? failure) && <FieldError>{problem ?? failure}</FieldError>}
      </div>
    </form>
  );
}

/** 서버가 받는 마지막 날. 2월 29일의 이듬해는 서버와 같이 2월 28일이다. */
function yearAfter(date: string) {
  const [year, month, day] = date.split("-");
  const monthDay = month === "02" && day === "29" ? "02-28" : `${month}-${day}`;
  return `${Number(year) + 1}-${monthDay}`;
}
