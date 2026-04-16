import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";

/** 开发时代理到哪个 Java（默认 8080）。例：刚在 8082 种子数据时可设 VITE_API_TARGET=http://localhost:8082 */
const apiTarget = process.env.VITE_API_TARGET || "http://localhost:8080";

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    // 同时监听 IPv4，避免仅 ::1 时 127.0.0.1:5173 连不上
    host: true,
    proxy: {
      "/api": {
        target: apiTarget,
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: "jsdom",
    globals: true,
    include: ["src/**/*.spec.ts"],
  },
});
