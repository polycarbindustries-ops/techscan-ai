# Server Intelligence — evidence scope

## Current implementation: passive APK analysis
TechScan AI extracts server-related clues from bounded DEX string-table and native printable-string evidence already collected by the APK analyzers. The server intelligence analyzer identifies:
- HTTP(S) URL candidates and host/domain candidates with APK role and entry-path provenance.
- Probable third-party service indicators (for example Firebase, AWS, Azure, Cloudflare, Supabase, PlayFab, Photon and Unity services).
- Game backend feature clues such as authentication, matchmaking/lobbies, leaderboard, player profile/cloud save, live events, payments, chat/social and ads/attribution.
- Transport/security configuration clues such as HTTPS/HTTP, WebSocket, gRPC/protobuf and certificate-pinning related strings.

All results are bounded and heuristic. URLs/domains can be stale, unused, third-party or decoys. A string does not prove endpoint ownership, liveness, runtime contact, server technology or actual feature behavior. Query-string credentials are redacted.

## Explicit non-goals
The scan does not resolve DNS, connect to hosts, enumerate subdomains, probe ports, send API requests, authenticate, bypass controls, capture other apps' traffic, or inspect private server data. It does not claim to recover server source code.

## Not yet collected
DNS answers, TLS certificate details, live response headers, API request/response schemas, runtime request/response traces and server-side data models remain NOT_COLLECTED. They may only be added through a separate, clearly authorized and privacy-safe evidence source, with scope, consent, timestamp, source, redaction and integrity metadata. No automatic active probing is planned.

## Game research handoff
The final dossier should use clues to form research questions, not conclusions:
- Authentication/player identity
- Matchmaking, rooms and realtime multiplayer
- Leaderboards and rankings
- Cloud saves, profiles, inventory and progression
- Remote configuration, live events and tournaments
- Virtual economy and purchases
- Chat, friends, guilds and presence
- Ads and attribution

Unknown features remain UNKNOWN until corroborated by authorized observations or supplied evidence.
