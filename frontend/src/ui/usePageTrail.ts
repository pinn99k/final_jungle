import { useState } from "react";

// 이전 화면의 데이터 대신 각 페이지의 시작점만 기억한다.
export function usePageTrail(scope: string) {
  const start = { scope, index: 0, cursors: [null] as (number | null)[] };
  const [trail, setTrail] = useState(start);
  if (trail.scope !== scope) setTrail(start);
  const { index, cursors } = trail.scope === scope ? trail : start;

  return {
    index,
    cursors,
    cursor: cursors[index],
    reset: () => setTrail(start),
    move: (target: number, next: number | null | undefined) => {
      // 갱신으로 경계가 바뀌면 그 뒤의 위치는 다시 찾아간다.
      const path =
        next !== undefined && next !== cursors[index + 1]
          ? cursors.slice(0, index + 1)
          : cursors;
      if (target === path.length && next != null) {
        setTrail({ scope, index: target, cursors: [...path, next] });
      } else if (target >= 0 && target < path.length) {
        setTrail({ scope, index: target, cursors: path });
      }
    },
  };
}

export type PageTrail = ReturnType<typeof usePageTrail>;
