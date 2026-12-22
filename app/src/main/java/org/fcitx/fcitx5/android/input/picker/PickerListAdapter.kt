/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: Gboard style vertically scrolling emoji / emoticon list.
 * Every item is one row of the grid; recently used rows come first, then each category.
 */
package org.fcitx.fcitx5.android.input.picker

import android.annotation.SuppressLint
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.fcitx.fcitx5.android.data.RecentlyUsed
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.input.keyboard.KeyActionListener
import org.fcitx.fcitx5.android.input.popup.PopupActionListener

class PickerListAdapter(
    val theme: Theme,
    private val keyActionListener: KeyActionListener,
    private val popupActionListener: PopupActionListener,
    private val rawData: List<Pair<PickerData.Category, Array<String>>>,
    private val density: PickerPageUi.Density,
    recentlyUsedFileName: String,
    private val bordered: Boolean,
    private val policy: PickerPolicy,
    /** how many rows fit in the visible area */
    private val visibleRows: Float,
    private var columns: Int
) : RecyclerView.Adapter<PickerListAdapter.ViewHolder>() {

    class ViewHolder(val ui: PickerPageUi) : RecyclerView.ViewHolder(ui.root) {
        var recent = false
    }

    private data class Row(val items: List<String>, val recent: Boolean)

    // 多记几个：横屏一行放得多，转回竖屏再转回来时不会少
    private val recentlyUsed = RecentlyUsed.of(recentlyUsedFileName, MaxColumns * RecentRows)

    private fun recentRows() =
        recentlyUsed.items.take(columns * RecentRows).chunked(columns).map { Row(it, true) }

    private val rows = mutableListOf<Row>()
    private val categoryRows = mutableListOf<Row>()
    private val categoryOffsets = mutableListOf<Pair<PickerData.Category, Int>>()
    private var recentRowCount = 0

    /** category list, index 0 is "recently used", with the first row of every category */
    private val categories = mutableListOf<Pair<PickerData.Category, Int>>()

    private var lastInvalidateKey = policy.invalidateKey()

    init {
        rebuildCategories()
        rebuildAllRows()
    }

    private fun rebuildCategories() {
        categoryRows.clear()
        categoryOffsets.clear()
        rawData.forEach { (cat, arr) ->
            categoryOffsets.add(cat to categoryRows.size)
            arr.filter(policy::filter).chunked(columns).forEach { categoryRows.add(Row(it, false)) }
        }
    }

    private fun updateCategoryStarts(recentCount: Int) {
        categories.clear()
        categories.add(PickerData.RecentlyUsedCategory to 0)
        categoryOffsets.forEach { (cat, offset) ->
            categories.add(cat to (offset + recentCount))
        }
    }

    private fun rebuildAllRows() {
        val recentRows = recentRows()
        recentRowCount = recentRows.size
        rows.clear()
        rows.addAll(recentRows)
        rows.addAll(categoryRows)
        updateCategoryStarts(recentRowCount)
    }

    /** rebuild rows (recently used may have changed; full rebuild only when policy changed) */
    @SuppressLint("NotifyDataSetChanged")
    fun refresh(newColumns: Int) {
        val newKey = policy.invalidateKey()
        if (newKey != lastInvalidateKey || newColumns != columns) {
            lastInvalidateKey = newKey
            columns = newColumns
            rebuildCategories()
            rebuildAllRows()
            notifyDataSetChanged()
            return
        }
        val newRecent = recentRows()
        val oldCount = recentRowCount
        val newCount = newRecent.size
        if (oldCount == newCount) {
            var unchanged = true
            for (i in 0 until newCount) {
                if (rows[i] != newRecent[i]) {
                    unchanged = false
                    break
                }
            }
            if (unchanged) return
            for (i in 0 until newCount) {
                rows[i] = newRecent[i]
            }
            if (newCount > 0) notifyItemRangeChanged(0, newCount)
            return
        }
        if (oldCount > 0) {
            rows.subList(0, oldCount).clear()
        }
        if (newCount > 0) {
            rows.addAll(0, newRecent)
        }
        recentRowCount = newCount
        updateCategoryStarts(newCount)
        val common = minOf(oldCount, newCount)
        if (common > 0) notifyItemRangeChanged(0, common)
        if (newCount > oldCount) {
            notifyItemRangeInserted(oldCount, newCount - oldCount)
        } else {
            notifyItemRangeRemoved(newCount, oldCount - newCount)
        }
    }

    fun insertRecent(text: String) = recentlyUsed.insert(text)

    fun getCategoryList(): List<PickerData.Category> = categories.map { it.first }

    fun getCategoryStart(cat: Int): Int = categories[cat].second

    fun getCategoryIndexOfRow(row: Int): Int {
        if (row < 0) return 0
        var idx = 0
        categories.forEachIndexed { i, (_, start) -> if (row >= start && start < rows.size) idx = i }
        // "recently used" is empty: highlight the first real category
        return if (idx == 0 && rows.firstOrNull()?.recent != true) 1.coerceAtMost(categories.size - 1) else idx
    }

    override fun getItemCount() = rows.size

    // 一行放几个变了，旧的行不能再用
    override fun getItemViewType(position: Int) = columns

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val ui = PickerPageUi(parent.context, theme, density, bordered, viewType)
        val h = ((parent.height - parent.paddingTop - parent.paddingBottom) / visibleRows).toInt()
        // 横屏面板矮：行高不低于表情原尺寸所需高度，多出来的行靠滚动查看
        val rowHeight = maxOf(h, ui.naturalRowHeight())
        ui.root.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight.coerceAtLeast(1))
        return ViewHolder(ui)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val row = rows[position]
        holder.recent = row.recent
        if (row.recent) holder.ui.setItems(row.items) else holder.ui.setItems(row.items, policy)
    }

    override fun onViewAttachedToWindow(holder: ViewHolder) {
        holder.ui.keyActionListener = keyActionListener
        // recently used items are displayed as-is, without popups
        holder.ui.popupActionListener = if (holder.recent) null else popupActionListener
    }

    override fun onViewDetachedFromWindow(holder: ViewHolder) {
        holder.ui.keyActionListener = null
        holder.ui.popupActionListener = null
    }

    companion object {
        const val RecentRows = 2
        const val MaxColumns = 20

        /** 每个表情大约占这么宽：手机竖屏正好 8 个，平板和横屏按宽度多放，不会稀稀拉拉 */
        fun columnsFor(density: PickerPageUi.Density, widthDp: Float): Int {
            val each = if (density == PickerPageUi.Density.EmoticonRow) 140f else 60f
            return (widthDp / each).toInt().coerceIn(density.columnCount, MaxColumns)
        }
    }
}
