# NEXUS — local VLESS/REALITY profile studio

Persian RTL static browser tool for generating Xray/V2Ray-compatible `VLESS + REALITY + Vision` examples. It creates a VLESS share URI plus Xray client/server JSON templates after the user explicitly fills in their own VPS endpoint and values. UUID and short ID can be generated in-browser. The server private key is optional and used only to fill the server-side output; it is never included in the client profile or share URI.

## Run locally

```sh
python3 -m http.server 8000 --directory vpn-panel
```

## What it does not do

- Does not provision a VPS, operate VPN nodes, establish a VPN tunnel, sell access, or guarantee throughput/latency/uptime.
- Vercel is only a static web-host option here. A Vercel deployment is not a V2Ray exit node.
- Does not persist or transmit form values; there is no auth, API, database, analytics, or server fleet connected.
- Generated server config includes a `REPLACE_WITH_SERVER_PRIVATE_KEY` placeholder if no server private key was supplied.

For a real service, use an Xray-core instance on infrastructure you own/administer. Generate the UUID, X25519 key pair and short ID on that machine, keep the private key on the server, validate the resulting config using Xray, then open the selected port in that host's firewall. Choose locations based on actual provider network routes and benchmark them; no protocol can promise a fastest route everywhere. Use the official [Xray-core](https://github.com/XTLS/Xray-core) and [Xray-install](https://github.com/XTLS/Xray-install) projects and pin/verify release versions.

This static UI does not require Supabase, payment processing, or any account integration. Do not put VPS credentials or private keys in the repository, chat, screenshots or client-generated links.
