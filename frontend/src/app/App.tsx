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
import { BroadcastComparisonPage } from "../pages/BroadcastComparisonPage";
import { BroadcastPage } from "../pages/BroadcastPage";
import { CategoryPage } from "../pages/CategoryPage";
import { HomePage } from "../pages/HomePage";
import { LoginPage } from "../pages/LoginPage";
import { NewProductPage } from "../pages/NewProductPage";
import { OrdersPage } from "../pages/OrdersPage";
import { ProductPage } from "../pages/ProductPage";
import { ProductsPage } from "../pages/ProductsPage";
import { NewRecruitmentPage } from "../pages/NewRecruitmentPage";
import { RecruitmentPage } from "../pages/RecruitmentPage";
import { RecruitmentsPage } from "../pages/RecruitmentsPage";
import { ReportPage } from "../pages/ReportPage";
import { SignupPage } from "../pages/SignupPage";
import { StudioBroadcastPage } from "../pages/StudioBroadcastPage";
import { AiBroadcastPage } from "../pages/AiBroadcastPage";
import { EntrustPage } from "../pages/EntrustPage";
import { StudioPage } from "../pages/StudioPage";
import { Missing, Notice } from "../ui/parts";
import { Footer } from "./Footer";
import { Header } from "./Header";

/** 주소와 화면. 새 화면은 children에 한 줄을 더한다. */
const router = createBrowserRouter([
  {
    element: <Layout />,
    errorElement: <Broken />,
    children: [
      { path: "/", element: <HomePage /> },
      {
        path: "/labs",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          Component: (await import("../pages/LabsPage")).LabsPage,
        }),
      },
      { path: "/categories/:name?", element: <CategoryPage /> },
      { path: "/login", element: <LoginPage /> },
      { path: "/signup", element: <SignupPage /> },
      { path: "/broadcasts/comparison", element: <BroadcastComparisonPage /> },
      { path: "/broadcasts/:id/report", element: <ById page={ReportPage} /> },
      { path: "/orders", element: <OrdersPage /> },
      { path: "/studio", element: <StudioPage /> },
      { path: "/studio/live", element: <GoLivePage /> },
      { path: "/studio/new", element: <BookingPage /> },
      { path: "/studio/ai/new", element: <EntrustPage /> },
      { path: "/studio/ai/:id", element: <ById page={AiBroadcastPage} /> },
      { path: "/products", element: <ProductsPage /> },
      { path: "/products/new", element: <NewProductPage /> },
      { path: "/products/:id", element: <ById page={ProductPage} /> },
      { path: "/recruitments", element: <RecruitmentsPage /> },
      { path: "/recruitments/new", element: <NewRecruitmentPage /> },
      { path: "/recruitments/:id", element: <ById page={RecruitmentPage} /> },
      { path: "/admin", element: <AdminPage /> },
      { path: "*", element: <NotFound /> },
    ],
  },
  {
    element: <BroadcastLayout />,
    errorElement: <Broken />,
    children: [
      {
        path: "/demo/live/:channelId",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          Component: (await import("../pages/DemoLivePage")).DemoLivePage,
        }),
      },
      {
        path: "/demo/ai-timeline",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          Component: (await import("../pages/TimelineDemoPage"))
            .TimelineDemoPage,
        }),
      },
      { path: "/broadcasts/:id", element: <ById page={BroadcastPage} /> },
      { path: "/studio/:id", element: <ById page={StudioBroadcastPage} /> },
    ],
  },
]);

export function App() {
  return <RouterProvider router={router} />;
}

/** 화면을 그리다 난 오류. 없으면 React Router의 영어 화면이 나온다. */
function Broken() {
  return (
    <Notice onRetry={() => location.reload()}>화면을 열지 못했어요.</Notice>
  );
}

/** 방송을 보거나 진행하는 틀. 영상이 늘 보이게 화면 높이에 맞추고 채팅과 상품만 안에서 넘긴다. */
function BroadcastLayout() {
  return (
    <div className="broadcast-layout flex h-dvh flex-col bg-white text-gray-900">
      <Header />
      <main className="min-h-0 flex-1 overflow-y-auto">
        <Outlet />
      </main>
    </div>
  );
}

function Layout() {
  return (
    <div className="flex min-h-dvh flex-col bg-white text-gray-900">
      <Header browsing />
      <main className="mx-auto w-full max-w-300 flex-1 px-4 pt-4 pb-16 md:px-8 md:pt-6 md:pb-24">
        <Outlet />
      </main>
      <Footer />
      <ScrollRestoration />
    </div>
  );
}

/** 주소의 번호를 화면에 넘긴다. 번호가 바뀌면 앞 화면의 상태가 남지 않게 화면을 새로 만든다. */
function ById({ page: Page }: { page: ComponentType<{ id: number }> }) {
  const { id = "" } = useParams();
  // 너무 큰 번호는 서버가 읽지 못해 없는 곳이 아니라 잘못된 요청이 된다.
  if (!/^\d+$/.test(id) || !Number.isSafeInteger(Number(id))) {
    return <NotFound />;
  }
  return <Page key={id} id={Number(id)} />;
}

function NotFound() {
  return <Missing>없는 화면이에요.</Missing>;
}
