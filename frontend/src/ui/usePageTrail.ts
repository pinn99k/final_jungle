import { useState } from "react";

export function usePageTrail(scope: string) {
  const [position, setPosition] = useState({ scope, page: 1 });
  if (position.scope !== scope) setPosition({ scope, page: 1 });
  return {
    page: position.scope === scope ? position.page : 1,
    move: (page: number) => setPosition({ scope, page }),
    reset: () => setPosition({ scope, page: 1 }),
  };
}

export type PageTrail = ReturnType<typeof usePageTrail>;
