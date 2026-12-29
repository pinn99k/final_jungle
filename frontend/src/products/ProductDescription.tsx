/** 회사가 올린 일반 문장은 그대로 두고, 소제목과 목록으로 구분한 문단만 읽기 좋게 정렬한다. */
export function ProductDescription({ text }: { text: string }) {
  return (
    <div className="grid gap-5 text-body-15 leading-relaxed break-keep wrap-anywhere">
      {text.split(/\r?\n\s*\r?\n/).map((block, index) => {
        const lines = block.split(/\r?\n/);
        const heading = lines[0].match(/^■\s+(.+)/)?.[1];
        const contents = heading ? lines.slice(1) : lines;
        const list =
          contents.length && contents.every((line) => line.startsWith("- "));
        return (
          <div key={index}>
            {heading && (
              <h3 className="mb-2 font-extrabold text-brand-600">{heading}</h3>
            )}
            {list ? (
              <ul className="grid list-disc gap-1.5 pl-5 marker:text-brand-600">
                {contents.map((line, i) => (
                  <li key={i}>{line.slice(2)}</li>
                ))}
              </ul>
            ) : (
              contents.length > 0 && (
                <p className="whitespace-pre-line">{contents.join("\n")}</p>
              )
            )}
          </div>
        );
      })}
    </div>
  );
}
