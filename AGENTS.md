# AGENTS.md

Guidance for AI coding agents (and humans) working in this repository.

## What this repo is

Documentation and examples for connecting to a **QRIS Soundbox**, for two kinds of developer:

- **Payment gateways** that want their merchants' payments announced by the box, and their
  dynamic QRIS codes shown on it for bills printed from the POS. Reference gateway:
  **Midtrans** (Core API, QRIS, sandbox).
- **POS apps** that want to show a QRIS payment for a bill on the box without printer setup:
  an Android POS opens one link and SoundboxBridge puts the bill on the box.

Audience: developers at payment gateways and POS vendors.

- Product site: https://qris-soundbox.com/
- `docs/protocol.md` is the source of truth for the **gateway** side.
- `docs/pos-android.md` is the source of truth for the **POS link** side.
- Read the one you are touching before anything else. A task about one side rarely needs
  changes on the other.

## Layout

```
docs/
  protocol.md                 the gateway protocol (v: 1)
  midtrans-integration.md     step-by-step Midtrans Core API guide
  pos-android.md              POS integration for Android (the pos/pay link)
examples/
  midtrans-simulator/         complete sandbox gateway, one Python file, stdlib only
  signing/                    sign/verify in python/ node/ php/ go/ kotlin/
    test-vectors.json         shared vectors every language must pass
  PosTest/                    POS Test app: a small Android POS that sends a bill with the
                              pos/pay link (the built APK is attached to GitHub Releases)
```

## Architecture (do not change without the maintainer)

- **No QRIS Soundbox backend.** The product is buy-once with no server. Never add or propose a
  hosted relay, MQTT broker or central API.

### Gateway path

- **Transport is always the merchant's own Telegram bot.** The merchant creates it with
  @BotFather and enters the token in the gateway's dashboard; the gateway sets a webhook with a
  `secret_token` and replies with `sendMessage`. SoundboxBridge (the outlet's phone) talks to
  the box over Bluetooth. The box never talks to the gateway.
- **Roles:** the gateway is the *owner*; the phone becomes its *branch* by scanning the pairing
  link `soundboxbridge://pair?d=<base64url JSON>`.
- **Every message** after `pairing.ok` is `#QRISSB <json>|<sig>`: lowercase hex HMAC-SHA256 of
  the exact UTF-8 JSON bytes, keyed with the decoded `hmac_key`. `pairing.ok` is the only
  unsigned message.
- **Static vs dynamic-only:** a link carries either `qris` (box can fall back to its own QR) or
  `"qr_mode": "dynamic"` (every QR from the gateway; needs box firmware 1.3.0+). Midtrans has no
  static QRIS, so the Midtrans examples are dynamic-only.

### POS link path (Android)

- **On the device only:** POS app → Android intent → SoundboxBridge (same phone or tablet) →
  Bluetooth → box. No Telegram, no server and no gateway is involved in the link itself.
- **The link:** `https://qris-soundbox.com/pos/pay?amount=<whole rupiah>[&ref=<order no.>]`.
  The domain only does two things: it verifies the Android App Link
  (`/.well-known/assetlinks.json`) and serves a fallback page at `/pos/pay` for browsers
  without the app (Android to Google Play, iPhone/iPad to the App Store, anything else to the
  homepage). It is not a relay and never sees a payment.
- **What the box does with it:** the app sends the bill to the box as if the POS had printed a
  receipt with that TOTAL. A standard merchant gets the box's own dynamic QR made from the
  static QRIS. A merchant on a payment gateway goes through the gateway path above (`qr.request`
  and `qr.created`), and the POS's `ref` becomes the order reference. POS developers never talk
  to the box; the app-to-box command is internal, so don't document it for POS apps or write
  Bluetooth/GATT code for them.
- **Result back to the POS:** an Android activity result with `status`, `reason`, `ref` and
  `amount`. `sent` means the box has the bill, not that it was paid.
- **Android only.** iPhone and iPad POS apps don't use the link; they print the bill to the box
  as a Bluetooth (BLE) receipt printer, which finds the TOTAL and shows the QR the same way.
  Don't write iOS Universal Link docs or code.
- **No link token or pairing secret, on purpose.** The app only acts on a phone that already has
  a box chosen. Don't add a token parameter or propose one.

## Gateway protocol rules agents get wrong

- Sign the text you send; verify the text you received. Never re-serialise before verifying.
- Split at the **last** `|`; signature is 64 hex chars; compare in constant time.
- Also check `device_id`, `outlet_id`, and `ts` within **300 s**.
- `qr.created` must answer `qr.request` within **8 s** of the bill printing (two Telegram hops
  included, so aim for ~3 s). Answer the webhook `200` first, do the work from a queue.
- `qr.created.amount` within ±99 of the request; QRIS tag 54 equals `amount`; CRC valid.
- `payment.succeeded` needs a unique `event_id` (resends are safe). The app only speaks payments
  that arrive within **120 s**.
- Amounts are whole rupiah, 1 to 999,999,999. Currency `"IDR"`.
- Midtrans `signature_key` = `SHA512(order_id + status_code + gross_amount + ServerKey)`, using
  `gross_amount` exactly as received (`"95000.00"`).
- **Don't invent fields or message types.** The firmware and SoundboxBridge (Android and iOS)
  parse these messages. If something isn't in `docs/protocol.md`, ask.

## POS link rules agents get wrong

- **Address the app and ask for a result.** Use `Intent(ACTION_VIEW, uri).setPackage("id.nindita.qrissbbridge")`
  and launch it with `registerForActivityResult(StartActivityForResult())`. `startActivity()`
  works but returns nothing, and an intent without `setPackage` may open the browser.
- **`amount`:** whole rupiah, digits only, 1 to 999,999,999. No dots, commas or decimals
  (`38000`, not `38.000` or `38000.00`).
- **`ref`:** up to 25 characters from `A-Z a-z 0-9 - _ / . #`; anything else is removed (so no
  `:` or `|`). It comes back in the result as the box got it.
- **Result values are fixed.** `status` is `sent` or `error`; the result code is `RESULT_OK` for
  `sent`. `reason` (only on `error`) is one of `no_box`, `box_firmware`, `box_unreachable`,
  `timeout`, `cancelled`, `bad_link`. Don't invent more.
- **`sent` is not "paid".** There is no paid callback. The box announces payments out loud;
  automatic paid status for a POS needs a payment gateway webhook with the POS's `ref` as the
  order reference. Never write docs or code that treats `sent` as a completed payment.
- **Don't recommend `callback` on Android.** It opens another app or a browser tab over the POS.
  The activity result is the Android way.
- **Same device only.** The link works when the POS app and SoundboxBridge are on the same
  Android device. For a POS on a different device, the answer is the BLE receipt printer or a
  payment gateway integration, not the link.
- **Timing:** the app waits up to 15 s for the box (`timeout`); a bill may still reach the box
  if it reconnects shortly after.
- **Android 11+ package visibility:** an app that checks whether SoundboxBridge is installed
  needs `<queries><package android:name="id.nindita.qrissbbridge"/></queries>`.
- **Web POS:** a plain link the cashier taps. Opening it from a script without a tap may load
  the web page instead of the app.
- **Requirements:** the versions of SoundboxBridge and box firmware that support the link are
  stated once, in the Requirements table of `docs/pos-android.md`. Don't repeat different
  numbers anywhere else; update them there and in the README's POS section together.
- **Don't invent parameters, extras or reasons.** If it isn't in `docs/pos-android.md`, ask.

## Keeping things in sync

A change to a gateway message, field, limit or timing must update, in the same change:

1. `docs/protocol.md`
2. `docs/midtrans-integration.md` where it's mentioned
3. `examples/midtrans-simulator/pg_sim_midtrans.py` and its README
4. All five signing examples and `test-vectors.json` if signing is affected
5. `README.md` if the summary or requirements change

A change to the POS link (a parameter, limit, result extra, reason, timeout or required version)
must update, in the same change:

1. `docs/pos-android.md` (including both the Kotlin and the Java snippets)
2. `README.md`, in the POS integration section and the "Start here" table
3. `examples/PosTest` so it still sends the link and shows every result and reason; then tell
   the maintainer that `PosTest.apk` on GitHub Releases needs rebuilding
4. `docs/protocol.md` only if the change affects how a gateway merchant's bill or order
   reference arrives (`qr.request`)

The behaviour itself lives in SoundboxBridge and the box firmware, which are not in this repo.
If the docs and the app disagree, don't guess which is right: ask the maintainer.

The five signing files expose the same four functions (`sign`, `buildMessage`, `parseMessage`,
`midtransSignatureOk`, named in each language's style). Keep them parallel.

## Running the checks

```sh
cd examples/signing
python3 python/qrissb_sign.py      # Python 3
node node/qrissb_sign.js           # Node.js 16+
php php/qrissb_sign.php            # PHP 7.4+
(cd go && go test -v)              # Go 1.18+
# Kotlin: see examples/signing/README.md#kotlin (needs kotlinc)
```

Each prints a pass line when all test vectors pass. Run every one you touched.

Simulator (needs a test bot, a Midtrans **sandbox** Server Key and an HTTPS tunnel to 8080):

```sh
python3 examples/midtrans-simulator/pg_sim_midtrans.py --token <BOT_TOKEN> \
    --server-key SB-Mid-server-... --public-url https://<tunnel host>
```

POS Test app (an Android Studio project; needs the Android SDK):

```sh
cd examples/PosTest
./gradlew :app:assembleDebug       # or open the folder in Android Studio and press Run
```

It should compile. To try the link on a device with SoundboxBridge installed and a box
chosen (box firmware as required in `docs/pos-android.md`), run POS Test and tap the QRIS
button, or send the link yourself:

```sh
adb shell am start -a android.intent.action.VIEW \
    -d "https://qris-soundbox.com/pos/pay?amount=20000&ref=TEST-1"
```

The box should show a QR for Rp20.000. You can't test the link without a device, so say so if
you could only build it.

## Conventions

- **English only** in docs and code comments. Box voice/screen strings in Indonesian (e.g.
  "QR gagal") are quoted as-is with an English gloss.
- Examples stay small and dependency-free (standard library only). A gateway developer should
  understand a flow from one file. The one exception is `examples/PosTest`, an Android project
  that needs AndroidX and Material; keep it to one screen and one Activity, in Kotlin.
- Sandbox only. Never commit real bot tokens, server keys, merchant IDs, QRIS strings or
  `pg_sim_state.json` (it holds device keys and is gitignored). Use placeholders like
  `<BOT_TOKEN>` and `SB-Mid-server-...`.
- Never commit build output, signing keystores or local files in `examples/PosTest` (`build/`,
  `.gradle/`, `local.properties`, `.idea/`, `*.jks`, `*.keystore`).
- The simulator and POS Test are explicitly not production code; don't grow either into a
  framework. Production advice for gateways belongs in
  `docs/midtrans-integration.md#going-to-production`; for POS developers, in
  `docs/pos-android.md`.
- POS code in the docs is shown in both Kotlin and Java, and always with `setPackage` and the
  activity result.

## Before finishing

- [ ] Docs, simulator and signing examples agree on every format touched
- [ ] Signing self-tests pass for every language changed
- [ ] POS: `docs/pos-android.md`, the README POS section and `examples/PosTest` agree on the
      link, parameters, results, reasons and required versions
- [ ] POS: no doc treats `sent` as paid, recommends `callback` on Android, or describes an iOS link
- [ ] No secrets, tokens, keys, keystores or real merchant data in the diff
- [ ] Wording is clear for a non-Indonesian developer
