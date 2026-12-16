import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "Core Banking",
  description: "Giao diện Internet Banking cho tài khoản và chuyển tiền nội bộ retail.",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="vi" suppressHydrationWarning>
      <body>{children}</body>
    </html>
  );
}
