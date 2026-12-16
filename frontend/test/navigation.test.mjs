import assert from "node:assert/strict";
import test from "node:test";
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

  assert.equal(futureItems.length, 3);
  assert.ok(futureItems.every((item) => item.available === false));
});
