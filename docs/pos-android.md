# POS integration for Android

Show a QRIS payment for a bill on the QRIS Soundbox with **one link from your Android POS app**: no printer setup, no Bluetooth code in your app.

Your POS opens a link with the bill total. The **QRIS Soundbox** app (SoundboxBridge), on the same device, sends the bill to the soundbox. The box then shows a dynamic QRIS for that amount and announces the payment when the customer pays.

```mermaid
flowchart LR
    POS["Your POS app"] -- "link: amount + ref" --> App["QRIS Soundbox app<br/>(same device)"]
    App -- Bluetooth --> Box["Soundbox<br/>shows the QR, announces the payment"]
```

This is what happens when a POS prints a receipt to the box, just without the receipt:

- **Standard merchant:** the box turns the merchant's static QRIS into a dynamic one with the amount.
- **Merchant on a payment gateway:** the gateway makes the dynamic QRIS, and your order number is passed to the gateway with the bill (see [protocol.md](protocol.md)).

You don't need to know which one the merchant uses; the link is the same.

## Requirements

| What | Needed |
|---|---|
| Device | Your POS app and the QRIS Soundbox app on the **same** Android phone or tablet |
| Android | 8.0 (API 26) or later |
| QRIS Soundbox app | [Google Play](https://play.google.com/store/apps/details?id=id.nindita.qrissbbridge), version 1.1.3 or later, with a soundbox chosen |
| Soundbox firmware | 1.3.1 or later |

**iPhone and iPad:** not supported through this link. On iOS, print the bill to the soundbox as a Bluetooth (BLE) printer instead.

## Try it first

Before writing any code, see it working with the **POS Test** app: a pretend POS with one bill and one QRIS button, which uses exactly the link and result described below.

1. Download `PosTest.apk` from the [Releases page](https://github.com/nindtz/qris-soundbox-integration/releases) and install it on the same Android device as QRIS Soundbox (Android may ask you to allow installing from this source).
2. Make sure QRIS Soundbox has a soundbox chosen and the box runs firmware 1.3.1 or later.
3. Open POS Test and tap **QRIS Rp…**. The QR appears on the soundbox, and POS Test shows the result (`sent`, or `error` with a reason).
4. The source is in [examples/PosTest](../examples/PosTest) if you want to see how it calls the link.

**New bill** makes a different bill, and the switch **Open as a plain link** sends the same link the way a web POS would, without naming the app.

## The link

```
https://qris-soundbox.com/pos/pay?amount=38000&ref=INV-0012
```

| Parameter | Required | Format |
|---|---|---|
| `amount` | yes | Whole rupiah, digits only: `38000`, not `38.000` or `38000.00`. From 1 to 999999999. |
| `ref` | no | Your order or invoice number, up to 25 characters: `A-Z a-z 0-9 - _ / . #`. Other characters are removed. Sent back in the result and, for payment gateway merchants, passed to the gateway as the order reference. |
| `callback` | no | A URL the app opens with the result. **Not recommended on Android**: use the activity result below, so nothing else opens on top of your POS. |

## Calling it from your app

Open the link with an `ACTION_VIEW` intent **addressed to the QRIS Soundbox app** (`setPackage`), and read the result with the Activity Result API.

### Kotlin

```kotlin
private val qrisSoundbox =
    registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        when (data?.getStringExtra("status")) {
            "sent" -> showMessage("QRIS is on the soundbox")
            "error" -> showMessage("QRIS Soundbox: " + data.getStringExtra("reason"))
            else -> showMessage("QRIS Soundbox closed without an answer")
        }
    }

fun payWithQris(total: Long, orderNo: String) {
    val uri = Uri.parse("https://qris-soundbox.com/pos/pay").buildUpon()
        .appendQueryParameter("amount", total.toString())
        .appendQueryParameter("ref", orderNo)
        .build()
    val intent = Intent(Intent.ACTION_VIEW, uri).setPackage("id.nindita.qrissbbridge")
    try {
        qrisSoundbox.launch(intent)
    } catch (e: ActivityNotFoundException) {
        showMessage("Install QRIS Soundbox from Google Play to show QRIS on the soundbox")
    }
}
```

### Java

```java
private final ActivityResultLauncher<Intent> qrisSoundbox =
    registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        Intent data = result.getData();
        String status = data != null ? data.getStringExtra("status") : null;
        if ("sent".equals(status)) showMessage("QRIS is on the soundbox");
        else if ("error".equals(status)) showMessage("QRIS Soundbox: " + data.getStringExtra("reason"));
        else showMessage("QRIS Soundbox closed without an answer");
    });

void payWithQris(long total, String orderNo) {
    Uri uri = Uri.parse("https://qris-soundbox.com/pos/pay").buildUpon()
        .appendQueryParameter("amount", String.valueOf(total))
        .appendQueryParameter("ref", orderNo)
        .build();
    Intent intent = new Intent(Intent.ACTION_VIEW, uri).setPackage("id.nindita.qrissbbridge");
    try {
        qrisSoundbox.launch(intent);
    } catch (ActivityNotFoundException e) {
        showMessage("Install QRIS Soundbox from Google Play to show QRIS on the soundbox");
    }
}
```

### Checking whether the app is installed (optional)

To hide the QRIS button when the app isn't there, declare the package in `AndroidManifest.xml` (needed on Android 11+ for package visibility):

```xml
<queries>
    <package android:name="id.nindita.qrissbbridge" />
</queries>
```

```kotlin
val installed = Intent(Intent.ACTION_VIEW, Uri.parse("https://qris-soundbox.com/pos/pay?amount=1"))
    .setPackage("id.nindita.qrissbbridge")
    .resolveActivity(packageManager) != null
```

### Other frameworks

- **Flutter / React Native / other cross-platform:** call the native code above through a platform channel or native module. A plain "open URL" call usually works too, but then you get no result back.
- **Web POS in a browser:** use a normal link the cashier taps, for example `<a href="https://qris-soundbox.com/pos/pay?amount=38000&ref=INV-0012">QRIS</a>`. Android opens the QRIS Soundbox app directly. If the app isn't installed, the page sends the visitor to the app's store page (Google Play on Android, App Store on iPhone and iPad, the homepage elsewhere). Opening the link from a script without a tap may open the web page instead of the app.

## The result

| Extra | Type | Value |
|---|---|---|
| `status` | String | `sent` or `error` |
| `reason` | String | Only when `status` is `error`, see below |
| `ref` | String | Your `ref`, as the box got it (after removing unsupported characters) |
| `amount` | long | The amount |

The result code is `RESULT_OK` for `sent`, `RESULT_CANCELED` otherwise.

**`sent`** means the soundbox has the bill and is showing (or, for gateway merchants, fetching) the QR. It does **not** mean the customer has paid: the box announces the payment out loud when it arrives.

| `reason` | Meaning | What to tell the cashier |
|---|---|---|
| `no_box` | No soundbox chosen in the QRIS Soundbox app | Open QRIS Soundbox and choose the soundbox |
| `box_firmware` | The soundbox firmware is older than 1.3.1 | Update the soundbox firmware |
| `box_unreachable` | The app couldn't send the bill over Bluetooth | Check that the soundbox is on and nearby, then try again |
| `timeout` | The soundbox didn't answer within 15 s | Same as above. The bill may still reach the box if it reconnects shortly after. |
| `cancelled` | The cashier tapped Cancel while it was sending | — |
| `bad_link` | `amount` is missing or not a valid number | Fix the integration |

## What the cashier sees

The POS stays on screen. A small "Sending Rp38.000 to the soundbox…" dialog appears over it for about a second, then closes, and the cashier is back in your POS. The QR is on the soundbox. The QRIS Soundbox app's own screen doesn't open.

## Knowing when the bill is paid

The link puts the bill on the box; it doesn't report the payment back to your POS. The soundbox announces every payment, so the cashier can confirm it in your POS.

If your POS needs paid status automatically, the merchant needs a payment gateway: the gateway's webhook tells your server about the payment, with your `ref` as the order reference.

## Testing

1. Install QRIS Soundbox, pair it with a soundbox (firmware 1.3.1+), and set up a QRIS.
2. From a computer with `adb`:
   ```
   adb shell am start -a android.intent.action.VIEW -d "https://qris-soundbox.com/pos/pay?amount=20000&ref=TEST-1"
   ```
   The soundbox should show a QR for Rp20.000.
3. Or use the **POS Test** app from the [Releases page](https://github.com/nindtz/qris-soundbox-integration/releases) to try it with a button, then from your own POS.

## Troubleshooting

| Problem | Fix |
|---|---|
| The browser opens instead of the app | You opened the link without `setPackage(...)` and the app isn't installed, or it's an old version. Update QRIS Soundbox. |
| `ActivityNotFoundException` | QRIS Soundbox isn't installed, or its version is older than 1.1.3 |
| `error` / `box_firmware` | Update the soundbox firmware to 1.3.1 or later |
| `error` / `bad_link` | Send `amount` as whole rupiah digits only: no dots, commas or decimals |
| No result arrives | Use `registerForActivityResult(...)` and `launch(...)`, not `startActivity(...)` |
| Not sure whether the problem is your app or the setup | Try the same bill in **POS Test** (see [Try it first](#try-it-first)). If it works there, check how your app sends the link and reads the result. |
