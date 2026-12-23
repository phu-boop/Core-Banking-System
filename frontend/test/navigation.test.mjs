import assert from "node:assert/strict";
import test from "node:test";
import { readFile } from "node:fs/promises";
import { navigation } from "../src/lib/navigation.mjs";

test("only implemented application sections have routes", () => {
  const routableItems = navigation.filter((item) => item.href);

  assert.deepEqual(
    routableItems.map(({ label, href }) => ({ label, href })),
    [
      { label: "Tổng quan", href: "/" },
      { label: "Quản lý người dùng", href: "/admin/users" },
      { label: "Tài khoản", href: "/accounts" },
      { label: "Giao dịch", href: "/transfers/internal" },
      { label: "Thông báo", href: "/notifications" },
    ],
  );
});

test("future banking sections are explicitly unavailable", () => {
  const futureItems = navigation.filter((item) => !item.href);
  assert.equal(futureItems.length, 0);
});

test("legacy dashboard contains only verified route links", async () => {
  const pageSource = await readFile(new URL("../src/app/page.tsx", import.meta.url), "utf8");

  assert.doesNotMatch(pageSource, /CHƯA KẾT NỐI|type="button"[^>]*disabled/);
  assert.match(pageSource, /href="\/accounts"/);
  assert.match(pageSource, /href="\/transfers\/internal"/);
  assert.match(pageSource, /href="\/notifications"/);
});
