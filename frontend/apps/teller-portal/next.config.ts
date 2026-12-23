import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  transpilePackages: ["@corebank/ui", "@corebank/api-contracts", "@corebank/auth-utils"],
};

export default nextConfig;
