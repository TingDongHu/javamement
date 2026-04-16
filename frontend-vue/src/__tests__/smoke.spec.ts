import { describe, expect, it } from "vitest";
import { mount } from "@vue/test-utils";
import { createPinia } from "pinia";
import { createRouter, createWebHistory } from "vue-router";
import App from "../App.vue";
import { i18n } from "../i18n";

describe("App", () => {
  it("mounts", () => {
    const router = createRouter({
      history: createWebHistory(),
      routes: [{ path: "/", name: "home", component: { template: "<div/>" } }],
    });
    const pinia = createPinia();
    const w = mount(App, {
      global: {
        plugins: [pinia, router, i18n],
        stubs: { RouterView: true, RouterLink: true, PublicAiChat: true },
      },
    });
    expect(w.text()).toMatch(/中北|NUC|演示用途|Demo|Recruitment/);
  });
});
