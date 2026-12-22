import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  transpilePackages: ["@corebank/ui", "@corebank/auth-utils"],
};

export default nextConfig;
