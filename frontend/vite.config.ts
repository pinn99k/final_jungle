import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

// 배포에서는 ALB가 경로를 나누고(ADR-0009), 로컬에서는 이 프록시가 같은 일을 한다.
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    proxy: {
      // 공유 사진의 절대 주소와 브라우저에서 쓰는 주소가 같아야 한다.
      "/api": { target: "http://localhost:8080", changeOrigin: false },
      "/stt-ws": { target: "ws://localhost:8000", ws: true },
      "/ws": { target: "ws://localhost:8080", ws: true },
    },
  },
});
