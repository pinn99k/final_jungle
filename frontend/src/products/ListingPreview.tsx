import { useMember } from "../auth/member";
import { won } from "../ui/format";
import { productName } from "./productCopy";
import { PhotoPreview } from "./PhotosField";
import all from "./pictures/all.webp";

/** 등록 전에는 고른 대표 사진과 입력한 값으로만 상품 목록의 모습을 보여 준다. */
export function ListingPreview({
  photo,
  name,
  price,
}: {
  photo?: Blob;
  name: string;
  price: string;
}) {
  const seller = useMember()?.nickname;
  const amount = Number(price);
  return (
    <section className="listing-preview" aria-label="상품 목록 미리보기">
      <h2>목록 미리보기</h2>
      <div className="listing-example">
        <div className="product-art">
          {photo ? (
            <PhotoPreview photo={photo} alt="대표 사진 미리보기" />
          ) : (
            <div className="listing-photo-empty">
              <img alt="" src={all} />
              <span>대표 사진</span>
            </div>
          )}
        </div>
        <div className="min-w-0">
          <span className="block truncate text-caption-13 font-bold text-gray-500">
            {seller}
          </span>
          <span className="product-name line-clamp-2 text-body-15 font-semibold break-keep wrap-anywhere">
            {productName(name.trim(), seller) || "상품 이름"}
          </span>
          <b className="product-price block pt-1 text-title-16 font-extrabold tabular-nums md:text-heading-20">
            {amount >= 100 && amount <= 10_000_000 && Number.isInteger(amount)
              ? won(amount)
              : "판매 가격"}
          </b>
        </div>
      </div>
    </section>
  );
}
