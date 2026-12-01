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

## Zero-server networking limits
1. Nearby phones can connect using Wi-Fi Direct. Android may elect a temporary Wi-Fi Direct Group Owner for radio coordination; this is not a permanent DualNet host or central database.
2. Far-away phones can connect directly only if an address and route are reachable (for example suitable public IPv6 or a manually forwarded public port). QR exchange only transfers connection information; it cannot discover arbitrary peers globally or punch through NAT.
3. Many mobile carriers use CGNAT and block inbound connections. Without signaling/STUN/TURN/relay, remote direct connection may fail. This is an unavoidable limitation of strict zero-server mode.
4. No global username directory exists. Friends must exchange pairing information out of band. Usernames are not globally unique.
5. Offline recipients cannot receive immediately. Local queued messages can retry later, but delivery is not guaranteed without a reachable peer/relay.

## Security warning
`DirectSocketTransport` currently uses plain TCP and JSON framing. It is not encrypted or authenticated. Do not use it for private or sensitive messages. Before production use, implement mutual device identity verification, authenticated key exchange, end-to-end authenticated encryption, replay protection, robust framing, rate limits and encrypted local storage backed by Android Keystore. The local account verifier uses salted PBKDF2-HMAC-SHA256; it does not create a globally searchable account.

## Build with GitHub Actions from VS Code
The repository includes a Gradle 8.9 Wrapper (`./gradlew`). Push to `main`, or run the workflow manually, and download `DualNet-debug-apk` from a successful Actions run. The workflow compiles/packages a debug APK only; it does not test Wi-Fi Direct, cellular binding or internet reachability. Test on at least two real Android phones.

## Development status
The initial build-foundation milestone is complete: the project now has a committed Gradle Wrapper and CI invokes `./gradlew` rather than a machine-global Gradle installation. The application remains a prototype; chat UI integration, authenticated encrypted transport, QR scanning/rendering, retry/reconnect, and physical-device validation are still pending.

## Browser profiles and visual refresh
The main browser and Floating Browser now use explicit WebView data-directory profiles (`main` and `floating`) in their separate Android processes. Cookies, local storage, cache, and WebView browsing data are therefore not shared between the two profiles. The Floating Browser also has a dark draggable overlay, branded controls, a custom launcher icon, and a branded foreground-service notification.

Profile isolation does not make a website unable to identify a browser. Websites can still use ordinary browser fingerprinting, account state, network characteristics, or device signals. DualNet does not spoof the user agent or promise anti-detection; it only separates the local WebView data and process/network path.

## Runtime notes
Wi-Fi Direct discovery may require runtime location permission on Android 10. A permission flow must be added before invoking discovery. The existing MainActivity is still a basic browser prototype; chat UI integration is pending.

The main process requests Wi-Fi while `FloatingBrowserService` runs in `:floating` and requests cellular. Actual cellular availability while Wi-Fi is connected and WebView renderer routing depend on Android/OEM/carrier behavior and require testing on the target OPPO Android 10 device.


## Instruksi untuk AI/coding assistant berikutnya

Baca file [`AI_HANDOFF.md`](AI_HANDOFF.md) sebelum melanjutkan pengembangan. File tersebut berisi keputusan arsitektur pengguna, status source saat ini, daftar pekerjaan wajib, batasan zero-server, keamanan, pengujian, dan definisi selesai. Jangan menganggap prototype saat ini sebagai aplikasi final.
