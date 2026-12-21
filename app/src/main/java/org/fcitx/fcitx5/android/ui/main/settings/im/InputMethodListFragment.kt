/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.im

import android.os.Build
import android.view.View
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.core.SubtypeManager
import org.fcitx.fcitx5.android.daemon.launchOnReady
import org.fcitx.fcitx5.android.ifboard.JapaneseDict
import org.fcitx.fcitx5.android.input.keyboard.KeyboardCatalog
import org.fcitx.fcitx5.android.ui.common.BaseDynamicListUi
import org.fcitx.fcitx5.android.ui.common.OnItemChangedListener
import org.fcitx.fcitx5.android.ui.main.EditDeleteMenuProvider
import org.fcitx.fcitx5.android.ui.main.MainViewModel.ButtonMode
import org.fcitx.fcitx5.android.ui.main.settings.ProgressFragment
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.navigateWithAnim

class InputMethodListFragment : ProgressFragment(), OnItemChangedListener<InputMethodEntry> {

    private fun updateIMState() {
        if (isInitialized) {
            // 日语要先下载词典，下完由 JapaneseDict 启用
            val ready = context?.let(JapaneseDict::installed) ?: true
            val names = ui.entries.map { it.uniqueName }.filter { ready || it != JapaneseDict.IME }
            if (names.isEmpty()) {
                context?.let { Toast.makeText(it, "至少要保留一个已启用的输入法", Toast.LENGTH_SHORT).show() }
                reload() // 列表里已经划掉了，按实际启用的放回去
                return
            }
            fcitx.launchOnReady { f ->
                f.setEnabledIme(names.toTypedArray())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    SubtypeManager.syncWith(f.enabledIme())
                }
            }
        }
    }

    private lateinit var ui: BaseDynamicListUi<InputMethodEntry>

    private var menuAttached = false

    private fun buildUi(initialEnabled: List<InputMethodEntry>): BaseDynamicListUi<InputMethodEntry> {
        val ctx = requireContext()
        return object : BaseDynamicListUi<InputMethodEntry>(
            ctx,
            Mode.Custom(),
            initialEnabled,
            enableOrder = true,
            initSettingsButton = { entry ->
                setOnClickListener {
                    val label = KeyboardCatalog.displayNameOf(entry.uniqueName, entry.displayName)
                    navigateWithAnim(
                        SettingsRoute.InputMethodConfig(label, entry.uniqueName),
                    )
                }
            }
        ) {
            init {
                addTouchCallback()
                shouldShowFab = true
                fab.show()
                fab.setOnClickListener {
                    navigateWithAnim(SettingsRoute.KeyboardStore)
                }
            }

            override fun updateFAB() {
                shouldShowFab = true
                if (!multiselect) fab.show()
            }

            override fun showEntry(x: InputMethodEntry): String =
                KeyboardCatalog.displayNameOf(x.uniqueName, x.displayName)
        }.also {
            it.addOnItemChangedListener(this@InputMethodListFragment)
            it.setViewModel(viewModel)
        }
    }

    override suspend fun initialize(): View {
        val ctx = requireContext()
        val initialEnabled = fcitx.runOnReady {
            KeyboardCatalog.migrateLegacyEnglishLayoutOnce(ctx, this)
            enabledIme().toList()
        }
        ui = buildUi(initialEnabled)
        viewModel.toolbarButton.value =
            if (ui.entries.isNotEmpty()) ButtonMode.EDIT else ButtonMode.NONE
        if (!menuAttached) {
            menuAttached = true
            requireActivity().addMenuProvider(
                EditDeleteMenuProvider(
                    buttonMode = viewModel.toolbarButton,
                    editButtonAction = { ui.enterMultiSelect(requireActivity().onBackPressedDispatcher) },
                    deleteButtonAction = { ui.deleteSelected(); ui.exitMultiSelect() },
                    menuHost = requireActivity(),
                    lifecycleOwner = viewLifecycleOwner,
                ),
                viewLifecycleOwner,
                Lifecycle.State.STARTED
            )
        }
        return ui.root
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        if (!isInitialized || !::ui.isInitialized) return
        viewLifecycleOwner.lifecycleScope.launch {
            val latest = fcitx.runOnReady { enabledIme().toList() }
            if (!isAdded) return@launch
            val oldIds = ui.entries.map { it.uniqueName }
            val newIds = latest.map { it.uniqueName }
            if (oldIds == newIds) return@launch
            // 从「添加语言和键盘」页返回后无提示重建列表，确保两边立即一致
            val container = view as? android.view.ViewGroup ?: return@launch
            ui.exitMultiSelect()
            ui.removeItemChangedListener()
            ui = buildUi(latest)
            container.removeAllViews()
            container.addView(ui.root)
            viewModel.toolbarButton.value =
                if (ui.entries.isNotEmpty()) ButtonMode.EDIT else ButtonMode.NONE
        }
    }

    override fun onStop() {
        if (::ui.isInitialized) {
            ui.exitMultiSelect()
        }
        super.onStop()
    }

    override fun onDestroyView() {
        // 菜单跟着界面一起注销了，返回本页时要重新加
        menuAttached = false
        super.onDestroyView()
    }

    override fun onDestroy() {
        if (::ui.isInitialized) {
            ui.removeItemChangedListener()
        }
        super.onDestroy()
    }

    override fun onItemSwapped(fromIdx: Int, toIdx: Int, item: InputMethodEntry) {
        updateIMState()
    }

    override fun onItemAdded(idx: Int, item: InputMethodEntry) {
        if (item.uniqueName == JapaneseDict.IME && !JapaneseDict.installed(requireContext())) {
            Toast.makeText(requireContext(), "正在下载日语词典（约 7 MB），完成后自动启用", Toast.LENGTH_LONG).show()
            JapaneseDict.startAndEnable(requireContext())
            return
        }
        updateIMState()
    }

    override fun onItemRemoved(idx: Int, item: InputMethodEntry) {
        updateIMState()
    }

    override fun onItemRemovedBatch(indexed: List<Pair<Int, InputMethodEntry>>) {
        batchRemove(indexed)
    }

    override fun onItemUpdated(idx: Int, old: InputMethodEntry, new: InputMethodEntry) {
        updateIMState()
    }
}