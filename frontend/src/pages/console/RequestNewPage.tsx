import { useState } from "react";
import { useNavigate } from "react-router";
import { useCompanyProducts } from "../../api/products";
import { useCreateRequest } from "../../api/requests";
import { Button } from "../../components/Button";
import { ConsolePage } from "../../components/ConsolePage";
import { ProductImage } from "../../components/ProductImage";
import { TextAreaField } from "../../components/TextAreaField";
import { TextField } from "../../components/TextField";
import { fromDateInput } from "../../components/dateTime";
import { notBlank, readForm } from "../../components/form";

export function RequestNewPage() {
  const navigate = useNavigate();
  const { data: products = [] } = useCompanyProducts();
  const { mutate, isPending, isSuccess } = useCreateRequest();
  const [error, setError] = useState("");

  function submit(form: HTMLFormElement) {
    const read = readForm(form);
    const picked = new FormData(form).getAll("products");
    const startsAt = fromDateInput(read("startsAt"));
    const deadline = fromDateInput(read("deadline"));
    if (picked.length === 0)
      return setError("방송할 상품을 하나 이상 골라 주세요.");
    if (Date.parse(deadline) >= Date.parse(startsAt))
      return setError("모집 마감을 방송 시작보다 앞으로 바꿔 주세요.");
    if (Date.parse(deadline) <= Date.now())
      return setError("모집 마감을 지금보다 뒤로 바꿔 주세요.");
    if (!read("guide")) return setError("방송에서 지켜야 할 것을 적어 주세요.");
    mutate(
      {
        title: read("title"),
        products: products.filter(({ id }) => picked.includes(String(id))),
        startsAt,
        minutes: Number(read("minutes")),
        pay: read("pay"),
        deadline,
        guide: read("guide"),
      },
      {
        onSuccess: () => navigate("/console/company/requests"),
        onError: ({ message }) => setError(message),
      },
    );
  }

  return (
    <ConsolePage
      title="의뢰 등록"
      description="등록하면 의뢰 마켓에 올라가고 쇼호스트가 지원할 수 있어요."
    >
      <form
        onSubmit={(event) => {
          event.preventDefault();
          submit(event.currentTarget);
        }}
        onChange={() => setError("")}
        className="flex max-w-[800px] flex-col gap-6"
      >
        <TextField label="방송 제목" name="title" {...notBlank} />
        <fieldset className="border border-gray-200 px-5 pb-3">
          <legend className="px-1 text-sm font-medium">방송할 상품</legend>
          {products.map((product) => (
            <label
              key={product.id}
              className="flex min-h-14 items-center gap-3 text-sm"
            >
              <input
                type="checkbox"
                name="products"
                value={product.id}
                className="size-4 accent-brand-600"
              />
              <ProductImage product={product} className="size-10" />
              {product.name}
            </label>
          ))}
        </fieldset>
        <div className="grid gap-4 md:grid-cols-2">
          <TextField
            label="방송 시작"
            name="startsAt"
            type="datetime-local"
            required
          />
          <TextField
            label="방송 길이 (분)"
            name="minutes"
            type="number"
            min={1}
            defaultValue={60}
            required
          />
          <TextField
            label="모집 마감"
            name="deadline"
            type="datetime-local"
            required
          />
          <TextField
            label="보수"
            name="pay"
            placeholder="예: 40만원"
            {...notBlank}
          />
        </div>
        <TextAreaField
          label="방송에서 지켜야 할 것"
          name="guide"
          placeholder="쓰면 안 되는 말, 꼭 알려야 할 것을 적어 주세요."
          required
        />
        {error && (
          <p role="alert" className="text-sm text-danger">
            {error}
          </p>
        )}
        {/* 저장한 뒤 목록으로 넘어가는 사이에 또 눌리지 않게 한다. */}
        <Button
          type="submit"
          disabled={isPending || isSuccess}
          className="md:self-end"
        >
          등록
        </Button>
      </form>
    </ConsolePage>
  );
}
