import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    name: "Darli Ai — one mind, every model",
    short_name: "Darli Ai",
    description: "Chat, code, agent tools, native image + video, MCP connectors and 24/7 automations in one workspace.",
    start_url: "/",
    scope: "/",
    display: "standalone",
    orientation: "any",
    background_color: "#07070c",
    theme_color: "#07070c",
    categories: ["productivity", "developer", "utilities"],
    icons: [
      { src: "/icon.svg", sizes: "any", type: "image/svg+xml", purpose: "any" },
      { src: "/icon-maskable.svg", sizes: "any", type: "image/svg+xml", purpose: "maskable" },
    ],
  };
}
