package com.shreeshyam.shop

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.messaging.FirebaseMessaging

data class ShopOrder(
    val id: String,
    val name: String,
    val phone: String,
    val details: String,
    val reachTime: String,
    val paymentMethod: String,
    val order: String,
    val total: Long,
    val status: String
)

class MainActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private var ordersListener: ListenerRegistration? = null

    private var allOrders: List<ShopOrder> = emptyList()
    private var showingHistory = false

    private lateinit var titleText: TextView
    private lateinit var subtitleText: TextView
    private lateinit var historyBtn: TextView
    private lateinit var adminBtn: TextView
    private lateinit var emptyView: LinearLayout
    private lateinit var emptyTitle: TextView
    private lateinit var emptySub: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: OrderAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setupNotificationChannel()
        requestNotificationPermissionIfNeeded()
        subscribeToOrdersTopic()

        buildUI()
        listenToOrders()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun makeRoundedBg(colorHex: String, radiusDp: Int, strokeColorHex: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColorHex != null) {
                setStroke(dp(1), Color.parseColor(strokeColorHex))
            }
        }
    }

    private fun buildUI() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#07090D"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0F131C"))
            setPadding(dp(16), dp(14), dp(14), dp(14))
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        titleText = TextView(this).apply {
            text = "SHREE SHYAM STORE"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
        }

        subtitleText = TextView(this).apply {
            text = "● Live Pending Orders"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#34D399"))
        }

        titleCol.addView(titleText)
        titleCol.addView(subtitleText)
        topBar.addView(titleCol)

        // Corner History Icon Button
        historyBtn = TextView(this).apply {
            text = "🕒 History"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
            background = makeRoundedBg("#1E293B", 20, "#334155")
            setPadding(dp(11), dp(7), dp(11), dp(7))
            setOnClickListener {
                showingHistory = !showingHistory
                updateHeaderAndList()
            }
        }
        val histParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8) }
        topBar.addView(historyBtn, histParams)

        // Corner Admin Panel Icon Button
        adminBtn = TextView(this).apply {
            text = "⚙️ Admin"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#34D399"))
            background = makeRoundedBg("#0E2A22", 20, "#10B981")
            setPadding(dp(11), dp(7), dp(11), dp(7))
            setOnClickListener {
                startActivity(Intent(this@MainActivity, AdminWebActivity::class.java))
            }
        }
        topBar.addView(adminBtn)

        root.addView(topBar)

        // Empty State ("NO ORDERS")
        emptyView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        val emptyIcon = TextView(this).apply {
            text = "📭"
            textSize = 48f
            gravity = Gravity.CENTER
        }
        emptyTitle = TextView(this).apply {
            text = "NO ORDERS"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(4))
        }
        emptySub = TextView(this).apply {
            text = "Naya order aate hi yahan dikhega aur notification bajega."
            textSize = 13.5f
            setTextColor(Color.parseColor("#64748B"))
            gravity = Gravity.CENTER
        }
        emptyView.addView(emptyIcon)
        emptyView.addView(emptyTitle)
        emptyView.addView(emptySub)
        root.addView(emptyView)

        // Orders RecyclerView
        recyclerView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            setPadding(dp(12), dp(10), dp(12), dp(20))
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        adapter = OrderAdapter(
            onCall = { phone ->
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                startActivity(intent)
            },
            onComplete = { order ->
                db.collection("orders").document(order.id)
                    .update("status", "completed")
                    .addOnSuccessListener {
                        Toast.makeText(this, "Order Completed! History mein chala gaya.", Toast.LENGTH_SHORT).show()
                    }
                    .addOnFailureListener {
                        Toast.makeText(this, "Error updating order.", Toast.LENGTH_SHORT).show()
                    }
            }
        )
        recyclerView.adapter = adapter
        root.addView(recyclerView)

        setContentView(root)
    }

    private fun updateHeaderAndList() {
        val filtered = if (showingHistory) {
            subtitleText.text = "🕒 Completed Orders History"
            subtitleText.setTextColor(Color.parseColor("#F59E0B"))
            historyBtn.text = "← Orders"
            allOrders.filter { it.status == "completed" }
        } else {
            val pendingCount = allOrders.count { it.status != "completed" }
            subtitleText.text = "● Live Orders ($pendingCount)"
            subtitleText.setTextColor(Color.parseColor("#34D399"))
            historyBtn.text = "🕒 History"
            allOrders.filter { it.status != "completed" }
        }

        if (filtered.isEmpty()) {
            recyclerView.visibility = View.GONE
            emptyView.visibility = View.VISIBLE
            emptyTitle.text = if (showingHistory) "NO HISTORY" else "NO ORDERS"
            emptySub.text = if (showingHistory) {
                "Abhi tak koi completed order nahi hai."
            } else {
                "Naya order aate hi yahan dikhega aur notification bajega."
            }
        } else {
            emptyView.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
            adapter.submitList(filtered, showingHistory)
        }
    }

    private fun listenToOrders() {
        ordersListener = db.collection("orders")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(60)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                allOrders = snap.documents.map { doc ->
                    ShopOrder(
                        id = doc.id,
                        name = doc.getString("name") ?: "Customer",
                        phone = doc.getString("phone") ?: "",
                        details = doc.getString("details") ?: "",
                        reachTime = doc.getString("reachTime") ?: "Soon",
                        paymentMethod = doc.getString("paymentMethod") ?: "Pay at Store",
                        order = doc.getString("order") ?: "",
                        total = doc.getLong("total") ?: 0L,
                        status = doc.getString("status") ?: "pending"
                    )
                }
                updateHeaderAndList()
            }
    }

    private fun subscribeToOrdersTopic() {
        FirebaseMessaging.getInstance().subscribeToTopic("shop_orders")
    }

    private fun setupNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "orders_channel",
                "New Shop Orders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Instant alerts for advance orders"
                enableVibration(true)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    101
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ordersListener?.remove()
    }

    inner class OrderAdapter(
        private val onCall: (String) -> Unit,
        private val onComplete: (ShopOrder) -> Unit
    ) : RecyclerView.Adapter<OrderAdapter.VH>() {

        private var items: List<ShopOrder> = emptyList()
        private var isHistoryMode: Boolean = false

        fun submitList(newItems: List<ShopOrder>, historyMode: Boolean) {
            items = newItems
            isHistoryMode = historyMode
            notifyDataSetChanged()
        }

        inner class VH(val card: LinearLayout) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                background = makeRoundedBg("#121722", 16, "#263042")
                setPadding(dp(14), dp(14), dp(14), dp(14))
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }
            return VH(card)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val o = items[position]
            val card = holder.card
            card.removeAllViews()

            // Row 1: Name + Time Badge
            val topRow = LinearLayout(card.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val nameTv = TextView(card.context).apply {
                text = o.name
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#F8FAFC"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val timeBadge = TextView(card.context).apply {
                text = "⏱ ${o.reachTime}"
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#F59E0B"))
                background = makeRoundedBg("#2A2110", 12, "#F59E0B")
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }
            topRow.addView(nameTv)
            topRow.addView(timeBadge)
            card.addView(topRow)

            // Row 2: Order Items
            val orderTv = TextView(card.context).apply {
                text = o.order
                textSize = 15f
                setTextColor(Color.parseColor("#E2E8F0"))
                setPadding(0, dp(10), 0, dp(8))
            }
            card.addView(orderTv)

            // Row 3: Bill + Payment + Details
            val metaTv = TextView(card.context).apply {
                val totalStr = if (o.total > 0) "₹${o.total}" else "At Store"
                val extra = if (o.details.isNotBlank()) " • ${o.details}" else ""
                text = "Bill: $totalStr  |  ${o.paymentMethod}$extra"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#34D399"))
                setPadding(0, 0, 0, dp(12))
            }
            card.addView(metaTv)

            // Row 4: Action Buttons
            val btnRow = LinearLayout(card.context).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            if (o.phone.isNotBlank()) {
                val callBtn = TextView(card.context).apply {
                    text = "📞 Call"
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#F8FAFC"))
                    background = makeRoundedBg("#1E293B", 12, "#334155")
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (!isHistoryMode) marginEnd = dp(8)
                    }
                    setOnClickListener { onCall(o.phone) }
                }
                btnRow.addView(callBtn)
            }

            if (!isHistoryMode) {
                val completeBtn = TextView(card.context).apply {
                    text = "✅ Complete"
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#032217"))
                    background = makeRoundedBg("#10B981", 12)
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f)
                    setOnClickListener { onComplete(o) }
                }
                btnRow.addView(completeBtn)
            }

            card.addView(btnRow)
        }
    }
}
