import { useNavigate } from "react-router";
import { categories, useCreateProduct } from "../../api/products";
import { Button } from "../../components/Button";
import { ConsolePage } from "../../components/ConsolePage";
import { SelectField } from "../../components/SelectField";
import { TextField } from "../../components/TextField";
import { notBlank, readForm } from "../../components/form";

const categoryOptions = categories.map((name) => ({
  value: name,
  label: name,
}));

const noticeNames = [
  "용량·중량",
  "제품 주요 사양",
  "사용기한",
  "사용방법",
  "제조업자·판매업자",
  "제조국",
  "전성분",
  "주의사항",
  "품질보증기준",
];

export function ProductNewPage() {
  const navigate = useNavigate();
  const { mutate, isPending, isSuccess, error } = useCreateProduct();

  function submit(form: HTMLFormElement) {
    const read = readForm(form);
    mutate(
      {
        name: read("name"),
        category: categories.find((name) => name === read("category")),
        listPrice: Number(read("listPrice")),
        stock: Number(read("stock")),
        notices: noticeNames.map((name) => ({ name, value: read(name) })),
      },
      { onSuccess: () => navigate("/console/company/products") },
    );
  }

  return (
    <ConsolePage title="상품 등록">
      <form
        onSubmit={(event) => {
          event.preventDefault();
          submit(event.currentTarget);
        }}
        className="flex max-w-[800px] flex-col gap-6"
      >
        <fieldset className="grid gap-4 border border-gray-200 p-5 md:grid-cols-2">
          <legend className="px-1 font-bold">기본 정보</legend>
          <div className="md:col-span-2">
            <TextField
              label="상품 이름"
              name="name"
              placeholder="예: 수분 크림 50ml"
              {...notBlank}
            />
          </div>
          <div className="md:col-span-2">
            <SelectField
              label="종류"
              name="category"
              options={categoryOptions}
              required
            />
          </div>
          <TextField
            label="정가 (원)"
            name="listPrice"
            type="number"
            min={1}
            required
          />
          <TextField
            label="재고 (개)"
            name="stock"
            type="number"
            min={0}
            required
          />
        </fieldset>
        <fieldset className="grid gap-4 border border-gray-200 p-5 md:grid-cols-2">
          <legend className="px-1 font-bold">화장품 고시 정보</legend>
          {noticeNames.map((name) => (
            <TextField key={name} label={name} name={name} {...notBlank} />
          ))}
        </fieldset>
        {error && (
          <p role="alert" className="text-sm text-danger">
            {error.message}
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
