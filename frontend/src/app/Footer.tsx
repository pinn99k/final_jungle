import { Link, useMatch } from "react-router";
import { Wordmark } from "../ui/Wordmark";
import { FOCUS } from "../ui/parts";
import { CONTACT, OPERATOR } from "./operator";

/** 누르는 자리를 44px로 둔 밑줄 링크. */
const UNDERLINED = `inline-flex min-h-11 items-center underline ${FOCUS}`;
/** 글줄 사이에 둘 때는 늘어난 만큼 위아래를 당긴다. */
const LINK = `-my-3 ${UNDERLINED}`;

/** 맨 아래. 운영하는 곳과 약관을 볼 수 있어야 한다(R-022). 화면을 가득 채우는 방송 틀에는 두지 않는다(#435). 상품 사진은 출처와 고쳤다는 것을 알려야 쓸 수 있다(CC BY 4.0). 그 사진을 쓰는 동안 지우지 않는다. */
export function Footer() {
  // 고객센터는 문의하기를 준비 중이라고 알리는 화면이라, 메일을 받지 못하는 자리표시 주소를 적지 않는다.
  const isHelp = !!useMatch("/help");
  return (
    <footer className="shop-footer border-t border-gray-200">
      <div className="mx-auto flex w-(--page-width) flex-wrap items-center justify-between gap-x-6 gap-y-3 py-8">
        <Wordmark />
        <div className="grid gap-1 text-caption-13 break-keep text-gray-500">
          <p>
            운영 {OPERATOR}
            {!isHelp && ` · 문의 ${CONTACT}`}
          </p>
          <p className="flex gap-4">
            <Link to="/help" className={UNDERLINED}>
              고객센터
            </Link>
            <Link to="/terms" className={UNDERLINED}>
              이용약관
            </Link>
            <Link to="/privacy" className={`${UNDERLINED} font-bold`}>
              개인정보 처리방침
            </Link>
          </p>
          <p>
            {OPERATOR}는 상품을 직접 팔지 않아요. 파는 곳은 각 기업이고, 상품과
            거래의 책임도 그 기업에 있어요.
          </p>
          <p>
            지금은 테스트 결제라 실제 돈이 나가지 않고 상품도 배송되지 않아요.
          </p>
        </div>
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
