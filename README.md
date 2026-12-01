# QRIS Soundbox: integration guides

Documentation and examples for connecting to a **QRIS Soundbox**:

- **Payment gateways** that want their merchants' payments announced on the box, and their dynamic QRIS codes shown on it for bills printed from the POS.
- **POS apps** that want to show a QRIS payment for a bill on the box without printer setup.

The box is driven by **SoundboxBridge**, an Android and iOS app on the outlet's phone.

## Payment gateway integration,

Documentation and examples for payment gateways that want their merchants' payments announced
by a **QRIS Soundbox**, and their dynamic QRIS codes shown on it for bills printed from the POS.

The box is driven by **SoundboxBridge**, an Android app on the outlet's phone. The gateway
talks to the app through the merchant's own Telegram bot, so there is no app backend to call:
a webhook and the Telegram Bot API are all you need.

```mermaid
flowchart LR
    POS -- bill --> Box
    Box <-- Bluetooth --> App[SoundboxBridge]
    App <-- "Telegram (merchant's bot)" --> GW[Your gateway]
    GW <-- "charge / notification" --> PSP[Midtrans or your QRIS system]
```

## Start here

| | |
|---|---|
| [docs/protocol.md](docs/protocol.md) | The protocol: pairing link, message signing, every message type, timing |
| [docs/midtrans-integration.md](docs/midtrans-integration.md) | Step-by-step integration with the Midtrans Core API (QRIS) |
| [examples/midtrans-simulator](examples/midtrans-simulator) | A working gateway against the Midtrans sandbox, one Python file |
| [examples/signing](examples/signing) | Message signing and Midtrans notification checks in Python, Node.js, PHP, Go and Kotlin |
| [examples/PosTest](examples/PosTest) | The source of the POS Test app: a small Android POS that sends a bill with the pos/pay link |
| [Releases](https://github.com/nindtz/qris-soundbox-integration/releases) | `PosTest.apk`: a demo POS that sends a bill to the soundbox with one tap |

## In short

1. The merchant creates a Telegram bot and enters its token in your dashboard; you set its
   webhook.
2. Your dashboard shows a pairing link as a QR code; the merchant scans it in SoundboxBridge.
3. When the POS prints a bill, you get `qr.request` and answer `qr.created` with a dynamic QRIS
   for that amount, within 8 seconds.
4. When a payment settles, you send `payment.succeeded`, and the box announces it.

Every message is a signed Telegram text (`#QRISSB <json>|<HMAC-SHA256>`).

## Requirements

- Box firmware **1.3.0** or newer for gateways without a static QRIS (dynamic-only, e.g. Midtrans)
- A SoundboxBridge version that supports `"qr_mode": "dynamic"`
- A public HTTPS endpoint for Telegram webhooks (and your payment provider's notifications)

## Repository layout

```
docs/
  protocol.md                 the gateway protocol
  midtrans-integration.md     Midtrans Core API integration guide
examples/
  midtrans-simulator/         complete sandbox gateway (Python, standard library)
  signing/                    sign/verify snippets + shared test vectors
    python/ node/ php/ go/ kotlin/
    test-vectors.json
```

## POS integration

A POS app on the **same Android device** as SoundboxBridge opens one link with the bill total, and the box shows the QR:

```
https://qris-soundbox.com/pos/pay?amount=38000&ref=INV-0012
```

```mermaid
flowchart LR
    POS["POS app"] -- "link: amount + ref" --> App[SoundboxBridge]
    App -- Bluetooth --> Box
```

- **Android:** use the link above. See [docs/pos-android.md](docs/pos-android.md).
- **iPhone and iPad:** not supported through the link. Print the bill to the box as a Bluetooth (BLE) receipt printer; it finds the TOTAL and shows the QR the same way.
- **Payment gateway merchants:** the same link works, and the gateway makes the QR (your `ref` becomes the order reference).
- **See it work:** download `PosTest.apk` from the [Releases page](https://github.com/nindtz/qris-soundbox-integration/releases), a small POS demo that sends a bill to your soundbox with one tap.

POS requirements: Android 8.0+, SoundboxBridge 1.1.3+, box firmware **1.3.1** or newer.
