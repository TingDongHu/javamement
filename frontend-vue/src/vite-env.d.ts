/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 可选：直连 Java API 基址，如 http://localhost:8080/api */
  readonly VITE_API_BASE_URL?: string;
  /** 设为 true 时启用侧栏 AI SSE 流式（需 Python/OpenAI 可用） */
  readonly VITE_AI_STREAM?: string;
  /** 设为 true 时开放 /admin/recommendations 路由（仍需 ADMIN 或 X-API-Key） */
  readonly VITE_ENABLE_ADMIN?: string;
  /** 与后端 app.security.api-key 一致时，管理接口自动带 X-API-Key（本地开发触发推荐重建） */
  readonly VITE_ADMIN_API_KEY?: string;
}

declare module "*.vue" {
  import type { DefineComponent } from "vue";
  const component: DefineComponent<object, object, unknown>;
  export default component;
}
