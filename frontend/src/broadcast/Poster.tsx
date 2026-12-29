import { useState, type SyntheticEvent } from "react";
import storefront from "./salgu.webp";

/** 사진이 없거나 주소가 만료돼도 목록 안에서 방송을 알아볼 수 있게 한다. */
export function BroadcastThumbnail({
  image,
  className,
}: {
  image?: string;
  className: string;
}) {
  const [failed, setFailed] = useState<string>();
  const photo = image && image !== failed;
  return (
    <img
      src={photo ? image : storefront}
      alt=""
      loading="lazy"
      onError={photo ? () => setFailed(image) : undefined}
      className={`${className} ${photo ? "bg-gray-100 object-cover" : "bg-brand-50 object-contain"}`}
    />
  );
}

/** 홈에서 영상이 나오기 전에는 상품 사진임을 밝혀 멈춘 방송처럼 보이지 않게 한다. */
export function Poster({
  image,
  label,
  onPhoto,
}: {
  image?: string;
  label: string;
  onPhoto?: (event: SyntheticEvent<HTMLImageElement>) => void;
}) {
  const [failed, setFailed] = useState<string>();
  const photo = image && image !== failed;
  return (
    <span className="salgu-poster absolute inset-0 block overflow-hidden bg-brand-50">
      <img
        src={photo ? image : storefront}
        onLoad={photo ? onPhoto : undefined}
        onError={photo ? () => setFailed(image) : undefined}
        alt=""
        className={
          photo
            ? "size-full object-cover motion-safe:transition-transform motion-safe:duration-200 motion-safe:group-hover:scale-103"
            : "size-full object-contain p-4"
        }
      />
      <span className="absolute bottom-3 left-3 rounded-md bg-white/95 px-2 py-1 text-caption-12 font-bold text-gray-900 ring-1 ring-gray-900/5 md:bottom-4 md:left-4">
        {image && !photo ? "사진을 불러오지 못했어요" : label}
      </span>
    </span>
  );
}
