import { test, expect } from "@playwright/test";

test("首页展示标题与导航", async ({ page }) => {
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "招聘与智能推荐" })).toBeVisible();
  await expect(page.getByRole("link", { name: "职位", exact: true })).toBeVisible();
});

test("职位列表页可访问", async ({ page }) => {
  await page.goto("/jobs");
  await expect(page.getByRole("heading", { name: "职位列表" })).toBeVisible();
});
