import {
  notifyManager,
  QueryClient,
  QueryClientProvider,
} from "@tanstack/react-query";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { RouterProvider } from "react-router";
import "./index.css";
import { ApiError } from "./api/client";
import { router } from "./router";

// 보내는 중인 버튼이 바로 꺼지게 한다. 기본값은 한 박자 늦어 더블클릭이 두 번 보내진다.
notifyManager.setScheduler(queueMicrotask);

// 서버가 이유를 알려 준 실패(없는 상품 등)는 다시 물어도 같으니 바로 보여 준다.
const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: (count, error) => !(error instanceof ApiError) && count < 3,
    },
  },
});

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  </StrictMode>,
);
