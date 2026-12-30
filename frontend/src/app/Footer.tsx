import { Wordmark } from "../ui/Wordmark";
import { FOCUS } from "../ui/parts";

const LINK = `-my-3 inline-flex min-h-11 items-center underline ${FOCUS}`;

/** 맨 아래. 상품 사진은 출처와 고쳤다는 것을 알려야 쓸 수 있다(CC BY 4.0). 그 사진을 쓰는 동안 지우지 않는다. */
export function Footer() {
  return (
    <footer className="shop-footer border-t border-gray-200">
      <div className="mx-auto flex w-(--page-width) flex-wrap items-center justify-between gap-x-6 gap-y-3 py-8">
        <Wordmark />
        <p className="text-caption-13 text-gray-500">
          상품 사진 ·{" "}
          <a
            href="https://amazon-berkeley-objects.s3.amazonaws.com/index.html"
            title="© Amazon.com, 자르고 줄여서 씀"
            className={LINK}
          >
            Amazon Berkeley Objects
          </a>{" "}
          (
          <a
            href="https://creativecommons.org/licenses/by/4.0/deed.ko"
            className={LINK}
          >
            CC BY 4.0
          </a>
          )
        </p>
      </div>
    </footer>
  );
}
