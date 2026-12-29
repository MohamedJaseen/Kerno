import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  devIndicators: false,
  async rewrites() {
    const url = new URL(process.env.NEXAMIND_API_ORIGIN ?? `http://127.0.0.1:${process.env.SERVER_PORT ?? 8080}`);
    const local = ["127.0.0.1", "localhost", "[::1]"].includes(url.hostname);
    if (url.username || url.password || url.search || url.hash || url.pathname !== "/" ||
        !(url.protocol === "https:" || (local && url.protocol === "http:"))) {
      throw new Error("NEXAMIND_API_ORIGIN must be an HTTPS origin or loopback HTTP origin");
    }
    const origin = url.origin;
    return [{ source: "/api/v1/:path*", destination: `${origin}/api/v1/:path*` }];
  },
};

export default nextConfig;
