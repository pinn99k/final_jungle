import { FOCUS } from "../ui/parts";

const LINK = `-my-3 inline-flex min-h-11 items-center underline ${FOCUS}`;

/** 맨 아래. 예시 상품의 사진은 출처를 화면에 보여야 쓸 수 있다(CC BY 4.0). 그 사진을 쓰는 동안 지우지 않는다. */
export function Footer() {
  return (
    <footer className="border-t border-gray-200">
      <p className="mx-auto max-w-300 px-4 py-6 text-caption-13 text-gray-500 md:px-8">
        예시 상품 사진:{" "}
        <a
          href="https://amazon-berkeley-objects.s3.amazonaws.com/index.html"
          className={LINK}
        >
          Amazon Berkeley Objects
        </a>
        , © Amazon.com,{" "}
        <a
          href="https://creativecommons.org/licenses/by/4.0/deed.ko"
          className={LINK}
        >
          CC BY 4.0
        </a>
        , 자르고 줄임
      </p>
    </footer>
  );
}
