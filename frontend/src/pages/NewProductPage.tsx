import {
  type ChangeEvent,
  type FormEvent,
  type ReactNode,
  useCallback,
  useRef,
  useState,
} from "react";
import { useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";
import type { ApiError } from "../api/client";
import { addProduct } from "../api/products";
import { myProductsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { shrinkPhoto } from "../products/shrinkPhoto";
import { INPUT } from "../ui/input";
import { Button, PageTitle } from "../ui/parts";

/** 기업이 상품을 올리는 화면. */
export function NewProductPage() {
  return (
    <CompanyOnly>
      <div className="mx-auto max-w-lg">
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

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!photo) {
      setError("사진을 골라 주세요.");
      return;
    }
    const form = new FormData(event.currentTarget);
    const text = (name: string) => String(form.get(name));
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
      },
      photo,
    ).then(
      () => {
        queries.invalidateQueries({ queryKey: myProductsQuery.queryKey });
        navigate("/products");
      },
      (failure: ApiError) => {
        setError(failure.message);
        setSending(false);
      },
    );
  };

  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <PhotoField
        photo={photo}
        onChange={setPhoto}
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
      <p className="text-sm text-neutral-600">
        아래는 비워도 돼요. 적어 두면 AI가 질문에 답할 때 써요.
      </p>
      <Field label="소재">
        <input name="material" maxLength={500} className={INPUT} />
      </Field>
      <Field label="세탁 방법">
        <input name="care" maxLength={500} className={INPUT} />
      </Field>
      <Field label="사이즈표">
        <textarea
          name="sizeGuide"
          rows={4}
          maxLength={2000}
          className={INPUT}
        />
      </Field>
      {error && (
        <p role="alert" className="text-sm text-red-700">
          {error}
        </p>
      )}
      <Button type="submit" disabled={sending || shrinking}>
        {sending ? "올리는 중" : shrinking ? "사진 줄이는 중" : "올리기"}
      </Button>
    </form>
  );
}

function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <label className="text-sm font-medium">
      {label}
      {children}
    </label>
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
          className={`${INPUT} py-2`}
        />
      </Field>
      {failed && (
        <p role="alert" className="mt-1 text-sm text-red-700">
          열 수 없는 사진이에요. 다른 사진을 골라 주세요.
        </p>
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
      className="mt-2 size-40 rounded-lg object-cover"
    />
  );
}
