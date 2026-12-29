package com.xnlu.alutube

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private val catColors = mapOf(
        "customer_products" to 0xFF1E88E5,
        "size_standards" to 0xFF00897B,
        "molds" to 0xFF8E24AA,
        "weld_params" to 0xFFF4511E,
        "faults" to 0xFFE53935,
        "qc_standards" to 0xFF43A047
    )

    /** 全局搜索结果容器（输入关键字时显示，清空时隐藏） */
    private lateinit var searchResults: LinearLayout

    /** 最近打开记录容器（onResume 时刷新，从编辑页返回能看到最新一条） */
    private lateinit var recentSection: LinearLayout

    private val searchHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingSearch: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DataDb.init(this)
        DataDb.seedIfNeeded(this)

        // 加固：从最近任务恢复等路径直接进来时，未登录先回登录页
        if (!Auth.isLoggedIn(this)) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(24))
        }

        // ===== 渐变头部 =====
        val header = com.google.android.material.card.MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(14)) }
            radius = dp(20).toFloat()
            cardElevation = dp(3).toFloat()
        }
        val headerInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_header)
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        headerInner.addView(TextView(this).apply {
            text = "铝管工艺通"
            textSize = 27f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        })
        headerInner.addView(TextView(this).apply {
            text = "高频焊铝管 · 工艺数据 · 备尺计算 · 生产报表"
            textSize = 14f
            setTextColor(0xFFD6E5FA.toInt())
            setPadding(0, dp(6), 0, 0)
        })
        header.addView(headerInner)
        root.addView(header)

        // ===== 全局搜索：客户名 / 规格 / 模具编号跨分类直达记录 =====
        root.addView(buildSearchBox())
        searchResults = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        root.addView(searchResults)

        // ===== 快捷入口：最常用的两个工具做成大按钮并排，打开就能点 =====
        root.addView(sectionLabel("快捷入口"))
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(6)) }
        }
        quickRow.addView(quickCard(
            color = 0xFF3949AB, ch = "算", title = "备尺计算器",
            desc = "备尺 / 飞剪长度", marginEnd = dp(10)
        ) {
            startActivity(Intent(this@MainActivity, CalcActivity::class.java))
        })
        quickRow.addView(quickCard(
            color = 0xFFFB8C00, ch = "报", title = "生产报表",
            desc = "按日填写 · 自动汇总", marginEnd = 0
        ) {
            startActivity(Intent(this@MainActivity, ReportActivity::class.java))
        })
        root.addView(quickRow)

        // ===== 最近打开（有记录时才显示，onResume 刷新） =====
        recentSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(recentSection)

        // ===== 工艺数据 =====
        root.addView(sectionLabel("工艺数据档案"))
        for (cat in CategoryConfig.all) {
            val color = catColors[cat.key] ?: 0xFF546E7A
            root.addView(rowCard(
                color = color,
                ch = cat.title.first().toString(),
                title = cat.title,
                desc = cat.desc
            ) {
                startActivity(
                    Intent(this@MainActivity, RecordListActivity::class.java)
                        .putExtra("category", cat.key)
                )
            })
        }

        // ===== 工具（计算器/报表已提到快捷入口，这里只留数据与账号） =====
        root.addView(sectionLabel("常用工具"))
        root.addView(rowCard(0xFF546E7A, "备", "数据与账号", "备份导出 / 恢复 / 修改密码 · 换手机不丢数据") {
            startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
        })

        root.addView(TextView(this).apply {
            text = "数据来源：《高频焊铝管生产工艺数据档案》(2026-10-20 建档)\n" +
                "当前版本 ${AppInfo.label(this@MainActivity)} · 现场录入与报表保存在本机，可在「数据与账号」导出备份"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFF78909C.toInt())
            setPadding(0, dp(20), 0, 0)
        })

        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        if (this::recentSection.isInitialized) refreshRecent()
    }

    // ===== 全局搜索 =====

    private fun buildSearchBox(): com.google.android.material.card.MaterialCardView {
        val card = com.google.android.material.card.MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(12)) }
            radius = dp(16).toFloat()
            cardElevation = dp(1).toFloat()
        }
        val et = EditText(this).apply {
            hint = "🔍 搜客户名 / 规格 / 模具编号…"
            textSize = 16f
            setTextColor(0xFF263238.toInt())
            setHintTextColor(0xFF78909C.toInt())
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            background = null
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        et.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                // 防抖：连续输入只在停顿 180ms 后搜一次（与列表页一致）
                pendingSearch?.let { searchHandler.removeCallbacks(it) }
                val kw = s?.toString() ?: ""
                val task = Runnable { runGlobalSearch(kw) }
                pendingSearch = task
                searchHandler.postDelayed(task, 180)
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        card.addView(et)
        return card
    }

    /** 跨全部分类搜索（多关键字空格分隔、全部命中才算，和列表页规则一致），点结果直达该记录 */
    private fun runGlobalSearch(query: String) {
        if (!this::searchResults.isInitialized) return
        searchResults.removeAllViews()
        val kws = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (kws.isEmpty()) {
            searchResults.visibility = View.GONE
            return
        }
        val hits = mutableListOf<Triple<CategoryConfig.Cat, Long, Map<String, String>>>()
        for (cat in CategoryConfig.all) {
            for (row in DataDb.rows(cat.key)) {
                if (kws.all { row.searchText.contains(it) }) {
                    hits.add(Triple(cat, row.id, row.data))
                }
            }
        }
        searchResults.visibility = View.VISIBLE
        if (hits.isEmpty()) {
            searchResults.addView(TextView(this).apply {
                text = "没有找到「${query.trim()}」相关记录"
                textSize = 14f
                setTextColor(0xFF546E7A.toInt())
                setPadding(dp(6), dp(4), dp(6), dp(12))
            })
            return
        }
        searchResults.addView(TextView(this).apply {
            text = if (hits.size > 20) "找到 ${hits.size} 条，显示前 20 条（多输几个字可缩小范围）"
                   else "找到 ${hits.size} 条"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFF455A64.toInt())
            setPadding(dp(6), dp(2), dp(6), dp(8))
        })
        for ((cat, id, data) in hits.take(20)) {
            val title = data[cat.titleField]?.takeIf { it.isNotBlank() } ?: "(未填写)"
            val sub = cat.subFields.mapNotNull { f ->
                data[f]?.takeIf { it.isNotBlank() }?.let { "$f: $it" }
            }.joinToString("  |  ")
            val desc = if (sub.isBlank()) cat.title else "${cat.title} · $sub"
            searchResults.addView(rowCard(
                color = catColors[cat.key] ?: 0xFF546E7A,
                ch = cat.title.first().toString(),
                title = title,
                desc = desc
            ) {
                startActivity(
                    Intent(this@MainActivity, RecordEditActivity::class.java)
                        .putExtra("category", cat.key)
                        .putExtra("id", id)
                )
            })
        }
    }

    // ===== 最近打开 =====

    /** 读取并展示最近打开的记录（RecordEditActivity 打开记录时写入，最多 5 条） */
    private fun refreshRecent() {
        recentSection.removeAllViews()
        val items = RecentRecords.load(this)
        if (items.isEmpty()) {
            recentSection.visibility = View.GONE
            return
        }
        recentSection.visibility = View.VISIBLE
        recentSection.addView(sectionLabel("最近打开"))
        for (item in items) {
            val cat = CategoryConfig.all.firstOrNull { it.key == item.category } ?: continue
            recentSection.addView(rowCard(
                color = catColors[cat.key] ?: 0xFF546E7A,
                ch = cat.title.first().toString(),
                title = item.title,
                desc = cat.title
            ) {
                // 记录可能已被删除：直达前先确认还在，不在就清掉这条并提示
                if (DataDb.get(item.id) == null) {
                    RecentRecords.remove(this@MainActivity, item.category, item.id)
                    android.widget.Toast.makeText(
                        this@MainActivity, "这条记录已被删除", android.widget.Toast.LENGTH_SHORT
                    ).show()
                    refreshRecent()
                } else {
                    startActivity(
                        Intent(this@MainActivity, RecordEditActivity::class.java)
                            .putExtra("category", item.category)
                            .putExtra("id", item.id)
                    )
                }
            })
        }
    }

    // ===== 卡片组件 =====

    /** 快捷入口大按钮：整块彩色、字大、点按面积大，戴手套也好点 */
    private fun quickCard(
        color: Long, ch: String, title: String, desc: String, marginEnd: Int,
        onClick: () -> Unit
    ): com.google.android.material.card.MaterialCardView {
        val card = com.google.android.material.card.MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(104), 1f).apply {
                setMargins(0, 0, marginEnd, 0)
            }
            radius = dp(16).toFloat()
            cardElevation = dp(2).toFloat()
            setCardBackgroundColor(color.toInt())
            isClickable = true
            isFocusable = true
            foreground = rippleDrawable()
            setOnClickListener { onClick() }
        }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        inner.addView(TextView(this).apply {
            text = ch
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        })
        inner.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
        inner.addView(TextView(this).apply {
            text = desc
            textSize = 13f
            setTextColor(0xFFE8EEF5.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, 0)
        })
        card.addView(inner)
        return card
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(0xFF455A64.toInt())
        setPadding(dp(6), dp(10), 0, dp(8))
    }

    private fun rowCard(color: Long, ch: String, title: String, desc: String, onClick: () -> Unit): com.google.android.material.card.MaterialCardView {
        val card = com.google.android.material.card.MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(10)) }
            radius = dp(16).toFloat()
            cardElevation = dp(1).toFloat()
            isClickable = true
            isFocusable = true
            foreground = rippleDrawable()
            setOnClickListener { onClick() }
        }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // 内边距加大：整卡点按面积更大，现场戴手套也点得准
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        inner.addView(TextView(this).apply {
            text = ch
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.circle_bg)
            backgroundTintList = ColorStateList.valueOf(color.toInt())
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        })
        inner.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(14), 0, dp(8), 0)
            }
            addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 17f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(0xFF263238.toInt())
            })
            addView(TextView(this@MainActivity).apply {
                text = desc
                textSize = 13f
                // 说明文字加深：强光下也看得清
                setTextColor(0xFF546E7A.toInt())
                setPadding(0, dp(3), 0, 0)
            })
        })
        inner.addView(TextView(this).apply {
            text = "›"
            textSize = 26f
            setTextColor(0xFF90A4AE.toInt())
            gravity = Gravity.CENTER
        })
        card.addView(inner)
        return card
    }

    /** 系统水波纹按压反馈，点下去有反应、不容易误以为没点上而连点 */
    private fun rippleDrawable(): android.graphics.drawable.Drawable? {
        val tv = TypedValue()
        return if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            ContextCompat.getDrawable(this, tv.resourceId)
        } else {
            null
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}

/**
 * 最近打开的记录：SharedPreferences 存 分类+id+标题，最多 5 条，新的在前、重复打开置顶。
 * 只存展示所需的最小信息，不碰数据库结构；记录被删后首页点击时自动清理。
 */
object RecentRecords {
    private const val PREFS = "recent_records"
    private const val KEY = "items"
    private const val MAX = 5
    private const val SEP = "\t"

    data class Item(val category: String, val id: Long, val title: String)

    fun record(context: Context, category: String, id: Long, title: String) {
        if (id <= 0) return
        val cleanTitle = title.replace(SEP, " ").replace("\n", " ").trim()
            .ifBlank { "(未填写)" }
        val items = load(context).filterNot { it.category == category && it.id == id }
            .toMutableList()
        items.add(0, Item(category, id, cleanTitle))
        save(context, items.take(MAX))
    }

    fun remove(context: Context, category: String, id: Long) {
        save(context, load(context).filterNot { it.category == category && it.id == id })
    }

    fun load(context: Context): List<Item> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split(SEP)
            if (parts.size < 3) return@mapNotNull null
            val id = parts[1].toLongOrNull() ?: return@mapNotNull null
            Item(parts[0], id, parts[2])
        }
    }

    private fun save(context: Context, items: List<Item>) {
        val raw = items.joinToString("\n") { "${it.category}$SEP${it.id}$SEP${it.title}" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, raw).apply()
    }
}
