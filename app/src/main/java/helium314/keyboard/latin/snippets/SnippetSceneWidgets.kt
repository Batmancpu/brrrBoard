// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale

/** All snippet scenes share restrained, theme-aware ink, glass and touch states. */
internal class SnippetScenePalette(val context: Context, val dark: Boolean) {
    val ink = if (dark) 0xfff7f7fb.toInt() else 0xff181b23.toInt()
    val secondary = if (dark) 0xffc5c9d5.toInt() else 0xff505b6e.toInt()
    val accent = if (dark) 0xffb5d0ff.toInt() else 0xff285db3.toInt()
    val danger = if (dark) 0xffffa6ad.toInt() else 0xffa92235.toInt()
    val tint = if (dark) 0x55262931 else 0x70f4f6fb
    val compactTint = if (dark) 0xd1262931.toInt() else 0xdbf4f6fb.toInt()
    val tile = if (dark) 0x20ffffff else 0x110b2349
    val rim = if (dark) 0x35c8dcff else 0x247080a0
    fun dp(value: Int) = (value * context.resources.displayMetrics.density + .5f).toInt()
    fun shape(color: Int, radius: Int = 12, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(1).coerceAtLeast(1),stroke)
    }
    fun touch(color: Int = tile, radius: Int = 12, stroke: Int = 0) = RippleDrawable(
        ColorStateList.valueOf(if(dark) 0x35ffffff else 0x20000000),
        shape(color,radius,stroke),shape(Color.WHITE,radius))
    fun text(value: String, size: Float = 13f, color: Int = ink) = TextView(context).apply {
        text = value; textSize = size; setTextColor(color); includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }
    fun action(title: String, primary: Boolean = false, action: () -> Unit) = text(title,14f,
        if (primary) (if(dark) 0xff14233c.toInt() else Color.WHITE) else accent).apply {
        gravity = Gravity.CENTER; minHeight = dp(42); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(8),0,dp(8),0)
        typeface = android.graphics.Typeface.create("sans-serif-medium",0)
        background = touch(if(primary) accent else tile,12)
        isFocusable = true; setOnClickListener { action() }
    }
    fun toggle(checked: Boolean): FrameLayout = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(38),dp(22))
        background = shape(if (checked) accent else (if(dark) 0x45ffffff else 0x26000000),12)
        val thumb = View(context).apply { background = shape(Color.WHITE,10) }
        addView(thumb,FrameLayout.LayoutParams(dp(17),dp(17),
            Gravity.CENTER_VERTICAL or (if(checked) Gravity.END else Gravity.START)).apply {
            marginStart = dp(3); marginEnd = dp(3)
        })
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}

/** A local keyboard for app filtering/title editing. Never focuses the host editor,
 * invokes the system IME, or passes characters to BR Brain. */
internal class SnippetLocalKeys(private val p: SnippetScenePalette,
    private val onKey: (String) -> Unit, private val done: () -> Unit) : LinearLayout(p.context) {
    private var upper = false
    init { orientation = VERTICAL; build() }
    private fun build() {
        removeAllViews()
        listOf("qwertyuiop","asdfghjkl","zxcvbnm").forEachIndexed { index, line ->
            val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER }
            if(index == 2) key(row,"⇧",1.3f) { upper = !upper; build() }
            line.forEach { ch -> val value = if (upper) ch.uppercase() else ch.toString()
                key(row,value,1f) { onKey(value) }
            }
            if(index == 2) key(row,"⌫",1.3f) { onKey("\b") }
            addView(row,LayoutParams(-1,0,1f))
        }
        val row = LinearLayout(context).apply { orientation = HORIZONTAL }
        key(row,"Space",3f) { onKey(" ") }; key(row,"Done",1.4f) { done() }
        addView(row,LayoutParams(-1,0,1f))
    }
    private fun key(row: LinearLayout,label: String,weight: Float,action: () -> Unit) {
        row.addView(p.action(label, false, action).apply {
            minHeight = 0; textSize = 12f; setPadding(0,0,0,0)
        },LayoutParams(0,-1,weight).apply { setMargins(p.dp(1),p.dp(1),p.dp(1),p.dp(1)) })
    }
}

/** Recycled icon rows; no app activity/history collection or per-keystroke package queries. */
internal class SnippetAppPicker(
    private val p: SnippetScenePalette,
    private val apps: Map<String,String>,
    private val current: String?,
    private val selected: MutableSet<String>,
    allInitial: Boolean,
    private val allChanged: (Boolean) -> Unit,
    private val allowed: () -> Boolean
) : LinearLayout(p.context) {
    private var all = allInitial
    private var query = ""
    private var rows = emptyList<Map.Entry<String,String>>()
    private val icons = LruCache<String,Drawable>(32)
    private val summary = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val search = p.text("Search applications",14f,p.secondary).apply {
        maxLines=1; ellipsize=TextUtils.TruncateAt.END; setPadding(p.dp(10),0,0,0)
        setOnClickListener { toggleKeys() }; isFocusable=true
    }
    private val clear = p.action("×") { if(allowed()) { query=""; filter() } }.apply {
        background=p.touch(Color.TRANSPARENT); minHeight=0; textSize=20f
        contentDescription="Clear application filter"; visibility=GONE
    }
    private val allRow = p.text("",13f,p.accent).apply {
        minHeight = p.dp(32); setPadding(p.dp(8),0,p.dp(8),0)
        background = p.touch(Color.TRANSPARENT); setOnClickListener {
            if (allowed()) { all = !all; allChanged(all); updateSummary(); adapter.notifyDataSetChanged() }
        }
    }
    private val keys = SnippetLocalKeys(p,{ key ->
        if (allowed()) {
            query = if(key == "\b") query.dropLast(1) else (query+key).take(64)
            filter()
        }
    },{ toggleKeys(false) }).apply { visibility = GONE }
    private val adapter = AppsAdapter()
    private val chips = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled=false; addView(summary,ViewGroup.LayoutParams(-2,-1))
    }
    private val list = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context)
        adapter = this@SnippetAppPicker.adapter
        itemAnimator = null
        setHasFixedSize(true)
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        isVerticalScrollBarEnabled = true
        isNestedScrollingEnabled = false
    }
    init {
        orientation = VERTICAL
        val searchRow = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background=p.shape(p.tile,12)
        }
        searchRow.addView(p.text("⌕",18f,p.secondary).apply { gravity=Gravity.CENTER; setOnClickListener { toggleKeys() } },LayoutParams(p.dp(30),-1))
        searchRow.addView(search,LayoutParams(0,-1,1f))
        searchRow.addView(clear,LayoutParams(p.dp(36),-1))
        addView(searchRow,LayoutParams(-1,p.dp(38)))
        val selection = LinearLayout(context).apply { orientation=HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        selection.addView(allRow,LayoutParams(-2,-1))
        selection.addView(chips,LayoutParams(0,-1,1f))
        addView(selection,LayoutParams(-1,p.dp(34)).apply { topMargin=p.dp(3) })
        addView(list,LayoutParams(-1,0,1f))
        addView(keys,LayoutParams(-1,p.dp(132)))
        updateSummary(); filter()
    }
    private fun toggleKeys(show: Boolean = keys.visibility != VISIBLE) {
        if(!allowed()) return
        keys.visibility = if(show) VISIBLE else GONE
        (allRow.parent as? View)?.visibility = if(show) GONE else VISIBLE
        // Keep the filtered results visible as the user types.
        list.visibility = VISIBLE
        search.contentDescription = if(show) "Application filter: $query. Tap to view results" else "Search applications"
    }
    private fun updateSummary() {
        allRow.text = if(all) "✓  All apps" else "○  All apps"
        ViewCompat.setStateDescription(allRow,if(all) "Selected" else "Not selected")
        summary.removeAllViews()
        summary.addView(p.text(if(all) "All apps" else "${selected.size} selected",12f,p.secondary).apply {
            setPadding(p.dp(4),0,p.dp(8),0)
        },LayoutParams(-2,-1))
        if(!all) selected.forEach { pkg ->
            summary.addView(p.text((apps[pkg] ?: pkg)+"  ×",12f,p.accent).apply {
                background=p.touch(radius=10); setPadding(p.dp(7),0,p.dp(7),0)
                maxLines=1; setOnClickListener { if(allowed()) { selected.remove(pkg); updateSummary(); filter() } }
            },LayoutParams(-2,p.dp(25)).apply { marginEnd=p.dp(4) })
        }
    }
    private fun filter() {
        search.text = if(query.isBlank()) "Search applications" else query
        clear.visibility = if(query.isEmpty()) GONE else VISIBLE
        search.contentDescription = if(keys.visibility==VISIBLE) "Application filter: $query. Tap to view results" else "Search applications"
        rows = apps.entries.filter { it.value.contains(query,true) || it.key.contains(query,true) }
            .sortedWith(compareBy<Map.Entry<String,String>> { it.key != current }
                .thenBy { it.key !in selected }.thenBy { it.value.lowercase(Locale.ROOT) })
        adapter.notifyDataSetChanged()
        list.scrollToPosition(0)
    }
    private inner class AppHolder(val row: LinearLayout,val icon: ImageView,val name: TextView,val mark: TextView) :
        RecyclerView.ViewHolder(row)
    private inner class AppsAdapter : RecyclerView.Adapter<AppHolder>() {
        override fun getItemCount() = rows.size
        override fun onCreateViewHolder(parent: ViewGroup,viewType: Int): AppHolder {
            val row = LinearLayout(context).apply {
                orientation=HORIZONTAL; gravity=Gravity.CENTER_VERTICAL
                setPadding(p.dp(8),0,p.dp(8),0); background=p.touch(Color.TRANSPARENT,10)
                layoutParams=RecyclerView.LayoutParams(-1,p.dp(43))
            }
            val icon=ImageView(context).apply { scaleType=ImageView.ScaleType.FIT_CENTER; importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
            val name=p.text("",14f).apply { maxLines=1; ellipsize=TextUtils.TruncateAt.END }
            val mark=p.text("",16f,p.accent).apply { gravity=Gravity.CENTER }
            row.addView(icon,LayoutParams(p.dp(28),p.dp(28)))
            row.addView(name,LayoutParams(0,-1,1f).apply { marginStart=p.dp(9) })
            row.addView(mark,LayoutParams(p.dp(28),-1))
            return AppHolder(row,icon,name,mark)
        }
        override fun onBindViewHolder(holder: AppHolder,position: Int) {
            val (pkg,label)=rows[position]
            holder.name.text=label + if(pkg==current) " · Current" else ""
            val selectedNow=all || pkg in selected
            holder.mark.text=if(selectedNow) "✓" else ""
            ViewCompat.setStateDescription(holder.row,if(selectedNow) "Selected" else "Not selected")
            val drawable=icons.get(pkg) ?: runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()?.also { icons.put(pkg,it) }
            holder.icon.setImageDrawable(drawable ?: context.packageManager.defaultActivityIcon)
            holder.row.setOnClickListener {
                if(!allowed() || holder.bindingAdapterPosition==RecyclerView.NO_POSITION || all) return@setOnClickListener
                if(pkg in selected) selected.remove(pkg) else if(selected.size<64) selected.add(pkg)
                updateSummary(); notifyItemChanged(holder.bindingAdapterPosition)
            }
        }
    }
}
