import { QueryClientProvider } from "@tanstack/react-query";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { queryClient } from "./api/queries";
import { ConnectionNotice } from "./ui/ConnectionNotice";
import { TabMemorySession } from "./app/TabMemorySession";
import { App } from "./app/App";
import { MemberProvider } from "./auth/member";
import "./index.css";

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <MemberProvider>
        <TabMemorySession />
        <ConnectionNotice />
        <App />
      </MemberProvider>
    </QueryClientProvider>
  </StrictMode>,
);
