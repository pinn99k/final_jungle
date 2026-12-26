import type { ReactNode } from "react";
import { AdminPage } from "../pages/AdminPage";
import { BookingPage } from "../pages/BookingPage";
import { BroadcastPage } from "../pages/BroadcastPage";
import { HomePage } from "../pages/HomePage";
import { LoginPage } from "../pages/LoginPage";
import { NewProductPage } from "../pages/NewProductPage";
import { OrdersPage } from "../pages/OrdersPage";
import { ProductsPage } from "../pages/ProductsPage";
import { ReportPage } from "../pages/ReportPage";
import { StudioBroadcastPage } from "../pages/StudioBroadcastPage";
import { StudioPage } from "../pages/StudioPage";
import { Notice } from "../ui/parts";
import { Header } from "./Header";
import { usePath } from "./router";

/** 주소와 화면. 새 화면은 여기에 한 줄을 더한다. */
const PAGES: [RegExp, (id: number) => ReactNode][] = [
  [/^\/$/, () => <HomePage />],
  [/^\/login$/, () => <LoginPage />],
  [/^\/broadcasts\/(\d+)$/, (id) => <BroadcastPage key={id} id={id} />],
  [/^\/broadcasts\/(\d+)\/report$/, (id) => <ReportPage key={id} id={id} />],
  [/^\/orders$/, () => <OrdersPage />],
  [/^\/studio$/, () => <StudioPage />],
  [/^\/studio\/new$/, () => <BookingPage />],
  [/^\/studio\/(\d+)$/, (id) => <StudioBroadcastPage key={id} id={id} />],
  [/^\/products$/, () => <ProductsPage />],
  [/^\/products\/new$/, () => <NewProductPage />],
  [/^\/admin$/, () => <AdminPage />],
];

export function App() {
  const path = usePath();
  return (
    <div className="min-h-dvh bg-neutral-50 text-neutral-900">
      <Header />
      <main className="mx-auto max-w-5xl p-4">{pageOf(path)}</main>
    </div>
  );
}

function pageOf(path: string) {
  for (const [pattern, page] of PAGES) {
    const match = pattern.exec(path);
    if (match) return page(Number(match[1]));
  }
  return <Notice>없는 화면이에요.</Notice>;
}
