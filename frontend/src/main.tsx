import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { App } from "./app/App";
import { MemberProvider } from "./auth/member";
import "./index.css";

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <MemberProvider>
      <App />
    </MemberProvider>
  </StrictMode>,
);
