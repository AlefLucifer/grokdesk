package ir.darli.mobile

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.VpnService
import android.widget.AdapterView
import android.widget.AdapterView.OnItemLongClickListener
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

/**
 * کلاینت دارلی روی گوشی — همان مدل v2rayNG:
 * کانفیگ را می‌چسبانید، گره را انتخاب می‌کنید و «وصل شدن» را می‌زنید.
 * ترافیک گوشی از VpnService رد می‌شود؛ هیچ سرور میانی لازم نیست.
 */
class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var detailText: TextView
    private lateinit var trafficText: TextView
    private lateinit var logText: TextView
    private lateinit var list: ListView
    private lateinit var connectButton: Button
    private lateinit var nodeAdapter: NodeAdapter
    private val refresh = Handler(Looper.getMainLooper())

    private val ticker: Runnable = object : Runnable {
        override fun run() {
            renderState()
            refresh.postDelayed(this, 700)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.load(this)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        detailText = findViewById(R.id.detailText)
        trafficText = findViewById(R.id.trafficText)
        logText = findViewById(R.id.logText)
        list = findViewById(R.id.nodeList)
        connectButton = findViewById(R.id.connectButton)

        nodeAdapter = NodeAdapter()
        list.adapter = nodeAdapter
        list.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
            val nodes = ClientState.nodeList()
            if (position < nodes.size) {
                ClientState.selected = position
                Store.save(this)
                ClientState.log("انتخاب گره: ${Store.prettyName(nodes[position].name)}")
                if (ClientState.connected) restartVpn() else renderNodes()
            }
        }
        list.setOnItemLongClickListener(OnItemLongClickListener { _, _, position, _ ->
            val nodes = ClientState.nodeList()
            if (position < nodes.size) confirmDelete(nodes[position])
            true
        })

        connectButton.setOnClickListener { if (ClientState.connected) stopVpn() else startVpn() }
        findViewById<Button>(R.id.addConfig).setOnClickListener { addConfigDialog() }
        findViewById<Button>(R.id.importSub).setOnClickListener { subscriptionDialog() }
        findViewById<Button>(R.id.testLatency).setOnClickListener { measureAll() }
        findViewById<Button>(R.id.settings).setOnClickListener { settingsDialog() }

        requestNotificationPermission()
        renderNodes()
        renderState()
    }

    override fun onResume() {
        super.onResume()
        refresh.postDelayed(ticker, 400)
    }

    override fun onPause() {
        refresh.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onDestroy() {
        refresh.removeCallbacks(ticker)
        super.onDestroy()
    }

    // ---- VPN ---------------------------------------------------------------

    private fun startVpn() {
        Store.load(this)
        if (ClientState.nodeList().isEmpty()) {
            toast("اول یک کانفیگ اضافه کنید")
            addConfigDialog()
            return
        }
        val request = VpnService.prepare(this)
        if (request != null) {
            startActivityForResult(request, VPN_REQUEST)
            return
        }
        startService(Intent(this, DarliVpnService::class.java))
        ClientState.log("درخواست اتصال…")
        renderState()
    }

    private fun stopVpn() {
        startService(Intent(this, DarliVpnService::class.java).setAction(DarliVpnService.ACTION_STOP))
        ClientState.log("درخواست قطع…")
        renderState()
    }

    private fun restartVpn() {
        stopVpn()
        refresh.postDelayed({ startVpn() }, 700)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != VPN_REQUEST) return
        if (resultCode == RESULT_OK) {
            startService(Intent(this, DarliVpnService::class.java))
        } else {
            ClientState.lastError = "اجازهٔ VPN داده نشد"
            ClientState.log(ClientState.lastError)
            renderState()
        }
    }

    // ---- ورود کانفیگ -------------------------------------------------------

    private fun addConfigDialog() {
        val field = EditText(this)
        field.hint = "vless://…\ntrojan://…"
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        field.setSingleLine(false)
        val holder = padded(field)
        AlertDialog.Builder(this)
            .setTitle("افزودن کانفیگ")
            .setMessage("یک یا چند لینک را بچسبانید (هر خط یکی).")
            .setView(holder)
            .setPositiveButton("افزودن") { _, _ -> importText(field.text.toString()) }
            .setNegativeButton("بی‌خیال", null)
            .show()
    }

    private fun importText(text: String) {
        val parsed = Node.fromSubscription(text)
        if (parsed.isEmpty()) {
            toast("هیچ کانفیگ معتبری پیدا نشد")
            ClientState.log("ورود ناموفق: نه vless:// بود نه trojan://")
            return
        }
        val merged = ArrayList(ClientState.nodeList())
        merged.addAll(parsed.filter { outer -> merged.none { it.raw == outer.raw } })
        ClientState.setNodes(merged)
        Store.save(this)
        renderNodes()
        toast("${parsed.size} کانفیگ اضافه شد")
        ClientState.log("${parsed.size} کانفیگ اضافه شد (جمع: ${merged.size})")
    }

    private fun subscriptionDialog() {
        val field = EditText(this)
        field.hint = "https://…/sub/…"
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        field.setText(Store.subscription(this))
        val holder = padded(field)
        AlertDialog.Builder(this)
            .setTitle("نشانی اشتراک")
            .setView(holder)
            .setPositiveButton("دریافت") { _, _ -> fetchSubscription(field.text.toString().trim()) }
            .setNegativeButton("بی‌خیال", null)
            .show()
    }

    private fun fetchSubscription(url: String) {
        if (url.isEmpty()) return
        Store.setSubscription(this, url)
        ClientState.log("دریافت اشتراک…")
        renderState()
        Thread {
            val body = try {
                Http.get(url)
            } catch (error: Exception) {
                ClientState.log("اشتراک: ${error.message}")
                runOnUiThread { renderState() }
                return@Thread
            }
            val parsed = Node.fromSubscription(body)
            if (parsed.isEmpty()) {
                ClientState.log("اشتراک خالی یا ناخوانا بود")
            } else {
                val merged = ArrayList(ClientState.nodeList())
                merged.addAll(parsed.filter { outer -> merged.none { it.raw == outer.raw } })
                ClientState.setNodes(merged)
                Store.save(this)
                ClientState.log("${parsed.size} گره از اشتراک")
            }
            runOnUiThread { renderNodes(); renderState() }
        }.apply { isDaemon = true }.start()
    }

    private fun confirmDelete(node: Node) {
        AlertDialog.Builder(this)
            .setTitle(Store.prettyName(node.name))
            .setMessage("این کانفیگ حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                ClientState.setNodes(ClientState.nodeList().filter { it.raw != node.raw })
                Store.save(this)
                renderNodes()
            }
            .setNegativeButton("بی‌خیال", null)
            .show()
    }

    private fun settingsDialog() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val padding = (resources.displayMetrics.density * 18).toInt()
        box.setPadding(padding, padding, padding, padding)
        val dns = CheckBox(this).apply {
            text = "DNS از راه گره (بدون نشتی نام دامنه)"
            isChecked = ClientState.dnsThroughNode
        }
        val lan = CheckBox(this).apply {
            text = "شبکهٔ داخلی بدون گره (LAN مستقیم)"
            isChecked = ClientState.bypassPrivate
        }
        val tls = CheckBox(this).apply {
            text = "گواهی TLS ناشناخته را بپذیر (آزمون)"
            isChecked = ClientState.insecure
        }
        box.addView(dns)
        box.addView(lan)
        box.addView(tls)
        AlertDialog.Builder(this)
            .setTitle("تنظیمات")
            .setView(box)
            .setPositiveButton("ذخیره") { _, _ ->
                ClientState.dnsThroughNode = dns.isChecked
                ClientState.bypassPrivate = lan.isChecked
                ClientState.insecure = tls.isChecked
                Store.save(this)
                if (ClientState.connected) restartVpn()
            }
            .setNegativeButton("بی‌خیال", null)
            .show()
    }

    // ---- سنجش --------------------------------------------------------------

    private fun measureAll() {
        val nodes = ClientState.nodeList()
        if (nodes.isEmpty()) {
            toast("کانفیگی نیست")
            return
        }
        ClientState.log("سنجش تأخیر ${nodes.size} گره…")
        Thread {
            for (node in nodes) {
                val ms = Probe.measure(node, ClientState.insecure, 8000)
                ClientState.latency[node.name] = ms
                runOnUiThread { renderNodes() }
            }
            ClientState.log("سنجش تمام شد")
            runOnUiThread { renderNodes() }
        }.apply { isDaemon = true }.start()
    }

    // ---- نمایش -------------------------------------------------------------

    private fun renderNodes() {
        nodeAdapter.sync()
    }

    private fun renderState() {
        val on = ClientState.connected
        statusText.text = if (on) "وصل است" else "قطع است"
        statusText.setBackgroundColor(if (on) COLOR_ON else COLOR_OFF)
        connectButton.text = if (on) "قطع کردن" else "وصل شدن"
        val nodes = ClientState.nodeList()
        val selected = nodes.getOrNull(ClientState.selected)
        detailText.text = if (nodes.isEmpty()) {
            "کانفگی نیست — «افزودن کانفیگ» را بزنید"
        } else {
            "از ${nodes.size} گره · انتخاب: ${Store.prettyName(selected?.name ?: "")}" +
                (if (ClientState.activeName.isNotEmpty()) " · فعال: ${Store.prettyName(ClientState.activeName)}" else "")
        }
        val stats = ClientState.stats
        trafficText.text = "↓ ${Store.human(stats.down)}   ↑ ${Store.human(stats.up)}   ·   ${stats.sessions.get()} اتصال"
        val error = ClientState.lastError
        logText.text = ClientState.tail(6).joinToString("\n") + (if (error.isNotEmpty()) "\nخطا: $error" else "")
    }

    private fun padded(view: View): LinearLayout {
        val holder = LinearLayout(this)
        val padding = (resources.displayMetrics.density * 18).toInt()
        holder.setPadding(padding, padding, padding, padding)
        holder.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return holder
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        try {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        } catch (error: Exception) {
            // بی‌اهمیت: فقط اعلان نمایش داده نمی‌شود
        }
    }

    /** فهرست گره‌ها: نام، نوع، تأخیر، و نشانهٔ انتخاب */
    private inner class NodeAdapter : ArrayAdapter<Node>(this@MainActivity, 0) {
        private val inflater = LayoutInflater.from(context)

        fun sync() {
            clear()
            addAll(ClientState.nodeList())
            notifyDataSetChanged()
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: inflater.inflate(R.layout.item_node, parent, false)
            val node = getItem(position) ?: return view
            val name = view.findViewById<TextView>(R.id.nodeName)
            val info = view.findViewById<TextView>(R.id.nodeInfo)
            val mark = view.findViewById<TextView>(R.id.nodeMark)
            name.text = Store.prettyName(node.name)
            val ms = ClientState.latency[node.name]
            info.text = node.transportLabel() + " · " + if (ms == null) "سنجیده نشده" else if (ms < 0) "✕ رد شد" else "$ms ms"
            val chosen = position == ClientState.selected
            mark.text = if (chosen) "●" else "○"
            mark.setTextColor(if (chosen) COLOR_ON else Color.parseColor("#5F8579"))
            info.setTextColor(if (ms != null && ms < 0) Color.parseColor("#FF6B6B") else Color.parseColor("#8FB3A6"))
            return view
        }
    }

    private companion object {
        const val VPN_REQUEST = 4210
        val COLOR_ON = Color.parseColor("#1D6B54")
        val COLOR_OFF = Color.parseColor("#4A2C2C")
    }
}
