import type { Metadata, Viewport } from "next";
import "./globals.css";
import { Providers } from "@/components/providers";
import { AppShell } from "@/components/app-shell";

export const metadata: Metadata = {
  title: "GrokDesk — Multi-model AI workspace",
  description:
    "Chat, code, agent mode, code-generated images and video, real connectors (GitHub, Vercel, Supabase, Telegram, Instagram, Notion, Linear, Figma, MCP) and 24/7 automations on your own token providers.",
  applicationName: "GrokDesk",
  keywords: ["AI workspace", "agents", "MCP", "FreeModel", "AnyModel", "Vercel", "Supabase"],
  openGraph: {
    title: "GrokDesk — Multi-model AI workspace",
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
