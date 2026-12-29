import { Fragment } from "react";

type Props = {
  text: string;
  /** 대표 사진을 뺀 나머지. */
  photos: string[];
};

/** 기업이 적은 설명. 빈 줄로 나눈 문단 뒤마다 사진을 한 장씩 크게 넣고, 남은 사진은 끝에 이어서 보인다. */
export function ProductDescription({ text, photos }: Props) {
  const paragraphs = text
    // 소제목 뒤를 한 줄 띄어 적어도 내용과 한 문단이다. 사진이 그 사이에 끼지 않는다.
    .replace(/(^|\n\s*\n)(■[^■\n]+)\n\s*\n(?=[ \t]*[^\s■])/g, "$1$2\n")
    .split(/\n\s*\n/);
  return (
    <div className="grid gap-6">
      {paragraphs.map((paragraph, index) => (
        <Fragment key={index}>
          <Paragraph text={paragraph} />
          {index < photos.length && <Photo url={photos[index]} />}
        </Fragment>
      ))}
      {photos.slice(paragraphs.length).map((url) => (
        <Photo key={url} url={url} />
      ))}
    </div>
  );
}

/** 첫 줄에만 ■가 있으면 기업이 소제목으로 쓴 것이다. 줄마다 ■를 붙인 목록은 적은 그대로 보인다. */
function Paragraph({ text }: { text: string }) {
  const [, heading, body] = /^■[ \t]*([^■\s][^■\n]*)\n([^■]+)$/.exec(text) ?? [
    null,
    null,
    text,
  ];
  return (
    <div className="break-keep wrap-anywhere">
      {heading && <h3 className="mb-2 text-title-16 font-bold">{heading}</h3>}
      <p className="text-body-15 leading-relaxed whitespace-pre-line">{body}</p>
    </div>
  );
}

function Photo({ url }: { url: string }) {
  return (
    <img
      src={url}
      // 맨 위의 사진과 같은 것이라 화면 낭독기가 두 번 읽지 않게 비운다.
      alt=""
      loading="lazy"
      // 사진이 늦게 와도 아래 글이 밀리지 않게 자리를 먼저 잡는다. 휴대폰에서는 화면 폭을 다 쓴다.
      className="-mx-4 aspect-square w-[calc(100%+2rem)] max-w-none bg-gray-100 object-contain md:mx-0 md:w-full md:rounded-xl"
    />
  );
}
