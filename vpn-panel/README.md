# NEXUS — VPN control-panel prototype

A Persian RTL, responsive static dashboard prototype. It contains interactive navigation, a sample analytics view, and a demo-only "add user" form. Every metric and server location shown is clearly sample data; no users, subscriptions, keys, profiles, or connections are created.

## Preview locally

```sh
python3 -m http.server 8000 --directory vpn-panel
```

## Critical infrastructure boundary

Vercel can host the **web panel** and serverless API endpoints. It is not a VPN exit-node provider: a hosted dashboard cannot create worldwide network locations or route a phone's traffic through Vercel. Real VPN service requires machines in the chosen regions, network/firewall setup, protocol implementations (e.g. WireGuard), monitoring, abuse controls, and an authenticated provisioning API.

A production version can keep the admin interface on Vercel and call a control-plane API on infrastructure the operator owns. The browser must never receive server admin credentials or other users' private keys. Do not store WireGuard private keys in client-visible tables. Use a dedicated new Supabase project for app metadata/auth only after schema, ownership, retention, and access policies are agreed; the existing `neon-racer` project is unrelated and is not modified.

## Current limitations

- Static prototype only: no authentication, database, payment processor, provider API, actual VPN nodes, or live metrics.
- Sample user creation deliberately does not persist or provision anything.
- Do not advertise protocol/location counts as actual service capabilities.
- Before production deployment, configure a supported provisioning API, server fleet, secrets, access-control rules, backup/rotation procedures, and privacy/abuse policy.

The Vercel account's Git connection did not grant write access to `AlefLucifer/grokdesk`; a standalone Vercel project was created but a project deployment could not be configured by the available connector. The source remains in this repository for review and subsequent Git integration.
