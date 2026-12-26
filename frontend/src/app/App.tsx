import type { ComponentType } from "react";
import {
  createBrowserRouter,
  Outlet,
  ScrollRestoration,
  useParams,
} from "react-router";
import { RouterProvider } from "react-router/dom";
import { AdminPage } from "../pages/AdminPage";
import { BookingPage, GoLivePage } from "../pages/BookingPage";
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

/** 주소와 화면. 새 화면은 children에 한 줄을 더한다. */
const router = createBrowserRouter([
  {
    element: <Layout />,
    // 화면을 그리다 난 오류. 없으면 React Router의 영어 화면이 나온다.
    errorElement: (
      <Notice onRetry={() => location.reload()}>화면을 열지 못했어요.</Notice>
    ),
    children: [
      { path: "/", element: <HomePage /> },
      { path: "/login", element: <LoginPage /> },
      { path: "/broadcasts/:id", element: <ById page={BroadcastPage} /> },
      { path: "/broadcasts/:id/report", element: <ById page={ReportPage} /> },
      { path: "/orders", element: <OrdersPage /> },
      { path: "/studio", element: <StudioPage /> },
      { path: "/studio/live", element: <GoLivePage /> },
      { path: "/studio/new", element: <BookingPage /> },
      { path: "/studio/:id", element: <ById page={StudioBroadcastPage} /> },
      { path: "/products", element: <ProductsPage /> },
      { path: "/products/new", element: <NewProductPage /> },
      { path: "/admin", element: <AdminPage /> },
      { path: "*", element: <NotFound /> },
    ],
  },
]);

export function App() {
  return <RouterProvider router={router} />;
}

function Layout() {
  return (
    <div className="min-h-dvh bg-neutral-50 text-neutral-900">
      <Header />
      <main className="mx-auto max-w-5xl p-4">
        <Outlet />
      </main>
      <ScrollRestoration />
    </div>
  );
}

/** 주소의 번호를 화면에 넘긴다. 번호가 바뀌면 앞 방송의 상태가 남지 않게 화면을 새로 만든다. */
function ById({ page: Page }: { page: ComponentType<{ id: number }> }) {
  const { id = "" } = useParams();
  if (!/^\d+$/.test(id)) return <NotFound />;
  return <Page key={id} id={Number(id)} />;
}

function NotFound() {
  return <Notice>없는 화면이에요.</Notice>;
}
