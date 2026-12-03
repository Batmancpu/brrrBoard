// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.text.Editable
import android.text.TextWatcher
import helium314.keyboard.latin.LatinIME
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

/** Recycled icon rows; no app activity/history collection or per-keystroke package queries. */
internal class SnippetAppPicker(
    private val p: SnippetScenePalette,
    private val apps: Map<String,String>,
    private val current: String?,
    private val selected: MutableSet<String>,
    allInitial: Boolean,
    private val allChanged: (Boolean) -> Unit,
    private val allowed: () -> Boolean,
    private val ime: LatinIME? = null,
    private val dockChanged: (SnippetInputDock?) -> Unit = {}
) : LinearLayout(p.context) {
    private var all = allInitial
    private var query = ""
    private var rows = emptyList<Map.Entry<String,String>>()
    private val icons = LruCache<String,Drawable>(32)
    private val summary = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val search = snippetTextField(p,"","Search applications",64).apply {
        setOnClickListener { toggleKeys(true) }
    }
    private val clear = p.action("×") { if(allowed()) search.setText("") }.apply {
        background=p.touch(Color.TRANSPARENT); minHeight=0; textSize=20f
        contentDescription="Clear application filter"; visibility=GONE
    }
    private val allRow = p.text("",13f,p.accent).apply {
        minHeight = p.dp(32); setPadding(p.dp(8),0,p.dp(8),0)
        background = p.touch(Color.TRANSPARENT); setOnClickListener {
            if (allowed()) { all = !all; allChanged(all); updateSummary(); adapter.notifyDataSetChanged() }
        }
    }
    private val dock = ime?.let { SnippetInputDock(p.context,it,search,allowed,{ toggleKeys(false) }) }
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
        addView(searchRow,LayoutParams(-1,p.dp(38)).apply { marginStart=p.dp(11); marginEnd=p.dp(11) })
        val selection = LinearLayout(context).apply { orientation=HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        selection.addView(allRow,LayoutParams(-2,-1))
        selection.addView(chips,LayoutParams(0,-1,1f))
        addView(selection,LayoutParams(-1,p.dp(34)).apply { topMargin=p.dp(3); marginStart=p.dp(8); marginEnd=p.dp(8) })
        addView(list,LayoutParams(-1,0,1f))
        dock?.let { addView(it,LayoutParams(-1,-2)) }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int) = Unit
            override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                filter()
            }
        })
        updateSummary(); filter()
    }
    private fun toggleKeys(show: Boolean = dock?.isOpen != true) {
        if (!allowed()) return
        val input = dock ?: return
        if (show) {
            if (input.open()) dockChanged(input)
        } else {
            input.close()
            dockChanged(null)
        }
        // The current target summary remains visible while filtering.
        list.visibility = VISIBLE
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
        clear.visibility = if(query.isEmpty()) GONE else VISIBLE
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
