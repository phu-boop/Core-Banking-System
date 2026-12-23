import type { Metadata } from "next";
import type { ReactNode } from "react";
import "@corebank/ui/styles.css";
import "./globals.css";

export const metadata: Metadata = {
  title: "Internet Banking",
  description: "Ngân hàng số cá nhân",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="vi" suppressHydrationWarning>
      <body>{children}</body>
    </html>
  );
}
