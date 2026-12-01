package id.nindita.postest

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * A pretend POS for testing the QRIS Soundbox POS link:
 * one bill on screen, one QRIS button, and the result SoundboxBridge sends back.
 */
class MainActivity : AppCompatActivity() {

    private data class Item(val name: String, val qty: Int, val price: Long)

    private val menu = listOf(
        "Kopi Susu" to 18_000L, "Es Teh Manis" to 6_000L, "Roti Bakar" to 15_000L,
        "Nasi Goreng" to 25_000L, "Mie Ayam" to 20_000L, "Air Mineral" to 5_000L,
        "Pisang Goreng" to 12_000L, "Teh Tarik" to 14_000L,
    )

    private var orderNo = 0
    private var items = listOf<Item>()
    private val total get() = items.sumOf { it.qty * it.price }

    private lateinit var billView: TextView
    private lateinit var totalView: TextView
    private lateinit var resultView: TextView
    private lateinit var qrisButton: MaterialButton
    private lateinit var appLinkSwitch: MaterialSwitch

    private val rupiah = NumberFormat.getIntegerInstance(Locale("in", "ID"))
    private fun rp(v: Long) = "Rp" + rupiah.format(v)
    private val ref get() = "INV-%04d".format(orderNo)

    private val soundbox = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        val status = d?.getStringExtra("status") ?: "(no result: the app closed without answering)"
        val reason = d?.getStringExtra("reason")
        val backRef = d?.getStringExtra("ref")
        val amount = d?.getLongExtra("amount", 0L) ?: 0L
        show(buildString {
            append("Result: ").append(status)
            if (reason != null) append("\nReason: ").append(reason)
            if (backRef != null) append("\nRef: ").append(backRef)
            if (amount > 0) append("\nAmount: ").append(rp(amount))
        }, ok = status == "sent" || status == "queued")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "Warung Test POS"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
        })
        billView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 15f
            setPadding(0, pad, 0, pad / 2)
        }
        root.addView(billView)
        totalView = TextView(this).apply {
            textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.END
            setPadding(0, 0, 0, pad)
        }
        root.addView(totalView)

        qrisButton = MaterialButton(this).apply {
            textSize = 20f
            setOnClickListener { payWithQris() }
        }
        root.addView(qrisButton, LinearLayout.LayoutParams(MATCH_PARENT, (64 * resources.displayMetrics.density).toInt()))

        root.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "New bill"
            setOnClickListener { newBill() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        appLinkSwitch = MaterialSwitch(this).apply {
            text = "Open as a plain link (tests App Link verification)"
            setPadding(0, pad / 2, 0, 0)
        }
        root.addView(appLinkSwitch, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        resultView = TextView(this).apply {
            textSize = 15f
            setPadding(0, pad, 0, 0)
        }
        root.addView(resultView)

        setContentView(root, LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        newBill()
    }

    private fun newBill() {
        orderNo++
        items = menu.shuffled().take(Random.nextInt(2, 5)).map { (name, price) -> Item(name, Random.nextInt(1, 3), price) }
        val time = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date())
        billView.text = buildString {
            append("Order $ref   $time\n")
            append("--------------------------------\n")
            for (it in items) {
                val left = "${it.qty}x ${it.name}"
                val right = rupiah.format(it.qty * it.price)
                append(left.padEnd(32 - right.length)).append(right).append('\n')
            }
            append("--------------------------------")
        }
        totalView.text = "TOTAL  ${rp(total)}"
        qrisButton.text = "QRIS  ${rp(total)}"
        show("", ok = true)
    }

    private fun payWithQris() {
        val uri = Uri.parse("https://qris-soundbox.com/pos/pay").buildUpon()
            .appendQueryParameter("amount", total.toString())
            .appendQueryParameter("ref", ref)
            .build()
        val intent = Intent(Intent.ACTION_VIEW, uri)
        // Normal POS integration: straight to the app. The switch instead opens it like a link from
        // a web page, which only reaches the app if the App Link is verified (otherwise: browser).
        if (!appLinkSwitch.isChecked) intent.setPackage(BRIDGE)
        show("Sent ${rp(total)} ($ref) to QRIS Soundbox…", ok = true)
        try {
            if (appLinkSwitch.isChecked) startActivity(intent) else soundbox.launch(intent)
            if (appLinkSwitch.isChecked) show("Opened as a link (no result comes back this way)", ok = true)
        } catch (e: ActivityNotFoundException) {
            show("QRIS Soundbox is not installed (or this version has no POS link yet)", ok = false)
        }
    }

    private fun show(text: String, ok: Boolean) {
        resultView.text = text
        resultView.setTextColor(if (ok) 0xFF2E7D32.toInt() else 0xFFC62828.toInt())
    }

    companion object {
        const val BRIDGE = "id.nindita.qrissbbridge"
    }
}
