import { useRef, useState } from "react";
import { FOCUS } from "../ui/parts";

type Props = { name: string; urls: string[] };

/** 상품 사진. 옆으로 넘겨 보고, 넓은 화면이거나 마우스를 쓰면 아래의 작은 사진을 눌러서도 고른다. */
export function ProductPhotos({ name, urls }: Props) {
  const strip = useRef<HTMLDivElement>(null);
  const [shown, setShown] = useState(0);
  const many = urls.length > 1;

  const show = (index: number) => {
    const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
    strip.current?.scrollTo({
      left: strip.current.clientWidth * index,
      behavior: still ? "auto" : "smooth",
    });
  };

  return (
    // 휴대폰에서는 사진이 화면 폭을 다 쓴다.
    <div className="relative -mx-4 -mt-4 md:m-0">
      <div
        ref={strip}
        onScroll={({ currentTarget: { scrollLeft, clientWidth } }) =>
          setShown(Math.round(scrollLeft / clientWidth))
        }
        role={many ? "group" : undefined}
        aria-label={many ? `상품 사진 ${urls.length}장` : undefined}
        // 작은 사진이 없는 휴대폰 폭에서도 키보드로 넘길 수 있다.
        tabIndex={many ? 0 : undefined}
        className={`flex snap-x snap-mandatory [scrollbar-width:none] overflow-x-auto overscroll-x-contain bg-gray-100 md:rounded-xl ${FOCUS}`}
      >
        {urls.map((url, index) => (
          <img
            key={url}
            src={url}
            alt={index ? `${name} 사진 ${index + 1}` : name}
            loading={index ? "lazy" : "eager"}
            // 상품을 끝까지 볼 수 있는 곳은 상품 화면뿐이라 자르지 않는다.
            className="aspect-square w-full shrink-0 snap-center snap-always object-contain"
          />
        ))}
      </div>
      {many && (
        <>
          <p className="absolute right-4 bottom-4 rounded-full bg-black/70 px-3 py-1 text-caption-13 text-white tabular-nums md:hidden pointer-fine:hidden">
            {shown + 1} / {urls.length}
          </p>
          {/* 마우스로는 옆으로 넘길 수 없어, 창을 좁혀도 작은 사진이 남는다. */}
          <ul className="mt-3 hidden flex-wrap gap-2 px-4 md:flex md:px-0 pointer-fine:flex">
            {urls.map((url, index) => (
              <li key={url}>
                <button
                  type="button"
                  aria-label={`사진 ${index + 1} 보기`}
                  aria-current={index === shown}
                  onClick={() => show(index)}
                  className={`block size-18 overflow-hidden rounded-lg border border-gray-200 bg-gray-100 aria-current:border-2 aria-current:border-gray-900 ${FOCUS}`}
                >
                  <img
                    src={url}
                    alt=""
                    loading="lazy"
                    className="size-full object-cover"
                  />
                </button>
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}
