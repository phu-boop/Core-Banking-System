import type { Metadata } from "next";
import type { ReactNode } from "react";
import "@corebank/ui/styles.css";
import "./globals.css";

export const metadata: Metadata = {
  title: "Admin Portal",
  description: "Core Banking administration capability status",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return <html lang="vi"><body className="theme-admin">{children}</body></html>;
}
