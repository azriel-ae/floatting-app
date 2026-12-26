# DualNet — Zero-Server P2P Development Prototype

This archive combines the earlier Floating Browser starter with initial Android Wi-Fi Direct and direct-socket foundations.

## Included
- `p2p/WifiDirectManager.kt`: Android Wi-Fi Direct discovery and connection management.
- `p2p/DirectSocketTransport.kt`: direct TCP socket transport foundation.
- `p2p/PairingInvite.kt`: short-lived out-of-band QR/manual pairing payload model.
- `chat/LocalAccountStore.kt`: device-local account and message SQLite store (no cloud database).
- `chat/LocalPeerManager.kt`: earlier same-Wi-Fi NSD experiment.
- Floating Browser remains in a separate Android process and requests cellular networking.

## Honest scope
This is a development prototype, not a finished messenger. The new P2P classes are not yet wired to a finished chat screen. QR image rendering/scanning, peer key verification, end-to-end encryption, retry queue, delivery receipts, background reconnection and multi-peer session management still need implementation and device testing.


