import type { ReactNode } from "react";
import { RoleOnly } from "./RoleOnly";

export function CompanyOnly({ children }: { children: ReactNode }) {
  return (
    <RoleOnly role="COMPANY" name="기업">
      {children}
    </RoleOnly>
  );
}
