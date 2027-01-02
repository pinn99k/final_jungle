import type { ComponentType } from "react";
import {
  createBrowserRouter,
  Outlet,
  ScrollRestoration,
  useMatch,
  useParams,
} from "react-router";
import { RouterProvider } from "react-router/dom";
import { BookingPage, GoLivePage } from "../pages/BookingPage";
import { CartPage } from "../pages/CartPage";
import { CategoryPage } from "../pages/CategoryPage";
import { CheckoutPage } from "../pages/CheckoutPage";
import { LivePage } from "../pages/LivePage";
import { HomePage, ShopPage } from "../pages/HomePage";
import { PrivacyPage, TermsPage } from "../pages/LegalPages";
import { LoginPage } from "../pages/LoginPage";
import { NotificationsPage } from "../pages/NotificationsPage";
import { MePage } from "../pages/MePage";
import { OrdersPage } from "../pages/OrdersPage";
import { PaymentPage } from "../pages/PaymentPage";
import { ProfilePage } from "../pages/ProfilePage";
import { ProductPage } from "../pages/ProductPage";
import { ProductsPage } from "../pages/ProductsPage";
import { NewRecruitmentPage } from "../pages/NewRecruitmentPage";
import { RecruitmentPage } from "../pages/RecruitmentPage";
import { ShowhostSearchPage, ShowhostDetailPage } from "../pages/ShowhostsPage";
import { IntroductionPage } from "../pages/IntroductionPage";
import { RecruitmentsPage } from "../pages/RecruitmentsPage";
import { ProductUploadedPage } from "../pages/ProductUploadedPage";
import { SignupPage } from "../pages/SignupPage";
import { AiBroadcastPage } from "../pages/AiBroadcastPage";
import { EntrustPage } from "../pages/EntrustPage";
import { StudioPage } from "../pages/StudioPage";
import { WishesPage } from "../pages/WishesPage";
import { Missing, Notice } from "../ui/parts";
import { WishBar } from "../wish/WishBar";
import { usePageTitle, useRouteTitle } from "./usePageTitle";
import { Footer } from "./Footer";
import { Header } from "./Header";
import "../studio/desk.css";

/** 주소와 화면. 새 화면은 children에 한 줄을 더한다. */
const router = createBrowserRouter([
  {
    element: <Layout />,
    errorElement: <Broken />,
    children: [
      { path: "/", element: <HomePage /> },
      { path: "/live", element: <LivePage /> },
      { path: "/shop", element: <ShopPage /> },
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
      { path: "/terms", element: <TermsPage /> },
      { path: "/privacy", element: <PrivacyPage /> },
      {
        path: "/broadcasts/comparison",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          Component: (await import("../pages/BroadcastComparisonPage"))
            .BroadcastComparisonPage,
        }),
      },
      {
        path: "/broadcasts/:id/report",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          element: (
            <ById page={(await import("../pages/ReportPage")).ReportPage} />
          ),
        }),
      },
      { path: "/cart", element: <CartPage /> },
      { path: "/checkout", element: <CheckoutPage /> },
      { path: "/orders", element: <OrdersPage /> },
      {
        path: "/seller/orders",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          Component: (await import("../pages/SellerOrdersPage"))
            .SellerOrdersPage,
        }),
      },
      { path: "/wishes", element: <WishesPage /> },
      {
        path: "/inquiries",
        lazy: async () => ({
          Component: (await import("../pages/InquiriesPage")).InquiriesPage,
        }),
      },
      {
        path: "/inquiries/:id",
        lazy: async () => ({
          element: (
            <ById page={(await import("../pages/InquiriesPage")).InquiryPage} />
          ),
        }),
      },
      {
        path: "/seller/inquiries",
        lazy: async () => ({
          Component: (await import("../pages/InquiriesPage"))
            .SellerInquiriesPage,
        }),
      },
      { path: "/me", element: <MePage /> },
      { path: "/payment", element: <PaymentPage /> },
      { path: "/notifications", element: <NotificationsPage /> },
      { path: "/studio", element: <StudioPage /> },
      { path: "/studio/live", element: <GoLivePage /> },
      { path: "/studio/new", element: <BookingPage /> },
      {
        path: "/studio/presenter",
        lazy: async () => {
          const { PresenterProductsPage } =
            await import("../pages/PresenterProductsPage");
          return { Component: PresenterProductsPage };
        },
      },
      { path: "/studio/ai/new", element: <EntrustPage /> },
      { path: "/studio/ai/:id", element: <ById page={AiBroadcastPage} /> },
      { path: "/products", element: <ProductsPage /> },
      {
        path: "/products/new",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          Component: (await import("../pages/NewProductPage")).NewProductPage,
        }),
      },
      {
        path: "/products/:id/uploaded",
        element: <ById page={ProductUploadedPage} />,
      },
      { path: "/profiles/:id", element: <ById page={ProfilePage} /> },
      {
        path: "/products/:id/presenter",
        lazy: async () => {
          const { PresenterPage } = await import("../pages/PresenterPage");
          return { element: <ById page={PresenterPage} /> };
        },
      },
      { path: "/products/:id", element: <ById page={ProductPage} /> },
      { path: "/recruitments", element: <RecruitmentsPage /> },
      { path: "/recruitments/profile", element: <IntroductionPage /> },
      { path: "/recruitments/showhosts", element: <ShowhostSearchPage /> },
      {
        path: "/recruitments/showhosts/:id",
        element: <ById page={ShowhostDetailPage} />,
      },
      { path: "/recruitments/new", element: <NewRecruitmentPage /> },
      { path: "/recruitments/:id", element: <ById page={RecruitmentPage} /> },
      {
        path: "/admin",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          Component: (await import("../pages/AdminPage")).AdminPage,
        }),
      },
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
      {
        path: "/broadcasts/:id",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          element: (
            <ById
              page={(await import("../pages/BroadcastPage")).BroadcastPage}
            />
          ),
        }),
      },
      {
        path: "/studio/:id",
        hydrateFallbackElement: <Notice>불러오는 중</Notice>,
        lazy: async () => ({
          element: (
            <ById
              page={
                (await import("../pages/StudioBroadcastPage"))
                  .StudioBroadcastPage
              }
            />
          ),
        }),
      },
    ],
  },
]);

export function App() {
  return <RouterProvider router={router} />;
}

/** 화면을 그리다 난 오류. 없으면 React Router의 영어 화면이 나온다. */
function Broken() {
  usePageTitle("화면 오류");
  return (
    <Notice onRetry={() => location.reload()}>화면을 열지 못했어요.</Notice>
  );
}

/** 방송을 보거나 진행하는 틀. 영상이 늘 보이게 화면 높이에 맞추고 채팅과 상품만 안에서 넘긴다. */
function BroadcastLayout() {
  useRouteTitle();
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
  useRouteTitle();
  if (useMatch("/admin")) {
    return (
      <>
        <Outlet />
        <Footer />
        <ScrollRestoration />
      </>
    );
  }
  return (
    <div className="salgu-site flex min-h-dvh flex-col bg-white text-gray-900">
      <Header browsing />
      <main className="shop-page mx-auto min-w-0 flex-1 pb-16 md:pb-24">
        <Outlet />
        <WishBar />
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
  usePageTitle("없는 화면");
  return <Missing>없는 화면이에요.</Missing>;
}
