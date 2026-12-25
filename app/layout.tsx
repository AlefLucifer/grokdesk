import type { Metadata, Viewport } from "next";
import "./globals.css";
import { Providers } from "@/components/providers";
import { AppShell } from "@/components/app-shell";

export const metadata: Metadata = {
  title: "Darli Ai — one mind, every model",
  description:
    "Chat, code, agent mode, code-generated images and video, real connectors (GitHub, Vercel, Supabase, Telegram, Instagram, Notion, Linear, Figma, MCP) and 24/7 automations on your own token providers.",
  applicationName: "Darli Ai",
  manifest: "/manifest.webmanifest",
  appleWebApp: { capable: true, title: "Darli Ai", statusBarStyle: "black-translucent" },
  icons: { icon: "/icon.svg", apple: "/icon.svg", shortcut: "/icon.svg" },
  keywords: ["Darli Ai", "AI workspace", "agents", "MCP", "FreeModel", "AnyModel", "image generation", "video generation", "Vercel", "Supabase"],
  openGraph: {
    title: "Darli Ai — one mind, every model",
    description: "One workspace for every frontier model: agents, code, studio, connectors, automations.",
    type: "website",
  },
  robots: { index: true, follow: true },
};

export const viewport: Viewport = {
  themeColor: "#07070c",
  width: "device-width",
  initialScale: 1,
  maximumScale: 5,
  viewportFit: "cover",
  interactiveWidget: "resizes-content",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" suppressHydrationWarning>
      <body>
        <Providers>
          <AppShell>{children}</AppShell>
        </Providers>
      </body>
    </html>
  );
}
