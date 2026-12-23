import { createBrowserRouter } from "react-router";
import { Placeholder } from "./components/Placeholder";
import { ConsoleLayout } from "./layouts/ConsoleLayout";
import { LiveLayout } from "./layouts/LiveLayout";
import { ShopLayout } from "./layouts/ShopLayout";
import { AdminLivePage } from "./pages/AdminLivePage";
import { HomePage } from "./pages/HomePage";
import { LoginPage } from "./pages/LoginPage";
import { OrderPage } from "./pages/OrderPage";
import { OrdersPage } from "./pages/OrdersPage";
import { ProductPage } from "./pages/ProductPage";
import { ProductsPage } from "./pages/ProductsPage";
import { ApplicantsPage } from "./pages/console/ApplicantsPage";
import { CompanyProductsPage } from "./pages/console/CompanyProductsPage";
import { CompanyRequestsPage } from "./pages/console/CompanyRequestsPage";
import { ConsoleHomePage } from "./pages/console/ConsoleHomePage";
import { DealsPage } from "./pages/console/DealsPage";
import { HostBroadcastsPage } from "./pages/console/HostBroadcastsPage";
import { MarketPage } from "./pages/console/MarketPage";
import { ProductNewPage } from "./pages/console/ProductNewPage";
import { RequestNewPage } from "./pages/console/RequestNewPage";
import { RequestPage } from "./pages/console/RequestPage";

const loading = (
  <p className="h-dvh bg-dark-bg p-4 text-dark-text">
    화면을 불러오는 중이에요.
  </p>
);

// 화면 목록의 정본: docs/conventions/frontend.md §2
export const router = createBrowserRouter([
  {
    element: <ShopLayout />,
    children: [
      { path: "/", element: <HomePage /> },
      { path: "/login", element: <LoginPage /> },
      { path: "/products", element: <ProductsPage /> },
      { path: "/products/:id", element: <ProductPage /> },
      { path: "/orders", element: <OrdersPage /> },
      { path: "/orders/:id", element: <OrderPage /> },
      { path: "/console", element: <ConsoleHomePage /> },
      { path: "*", element: <Placeholder title="없는 주소예요" /> },
    ],
  },
  {
    element: <LiveLayout menu />,
    hydrateFallbackElement: loading,
    children: [
      {
        path: "/live/:id",
        // 영상 SDK가 커서 방송에 들어올 때만 내려받는다 (ADR-0014)
        lazy: async () => ({
          Component: (await import("./pages/LivePage")).LivePage,
        }),
      },
    ],
  },
  {
    element: <LiveLayout menu={false} />,
    hydrateFallbackElement: loading,
    children: [
      {
        path: "/studio/:id",
        // 송출 SDK도 크다. 스튜디오에 들어올 때만 내려받는다 (ADR-0014)
        lazy: async () => ({
          Component: (await import("./pages/StudioPage")).StudioPage,
        }),
      },
      { path: "/admin/live", element: <AdminLivePage /> },
    ],
  },
  {
    element: <ConsoleLayout role="host" />,
    children: [
      { path: "/console/host/requests", element: <MarketPage /> },
      { path: "/console/host/requests/:id", element: <RequestPage /> },
      { path: "/console/host/broadcasts", element: <HostBroadcastsPage /> },
    ],
  },
  {
    element: <ConsoleLayout role="company" />,
    children: [
      { path: "/console/company/products", element: <CompanyProductsPage /> },
      { path: "/console/company/products/new", element: <ProductNewPage /> },
      { path: "/console/company/requests", element: <CompanyRequestsPage /> },
      { path: "/console/company/requests/new", element: <RequestNewPage /> },
      { path: "/console/company/requests/:id", element: <ApplicantsPage /> },
      { path: "/console/company/deals", element: <DealsPage /> },
    ],
  },
]);
