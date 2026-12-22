/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.fragment.NavHostFragment
import org.fcitx.fcitx5.android.BuildConfig
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.databinding.ActivityMainBinding
import org.fcitx.fcitx5.android.ui.common.PaddingPreferenceFragment
import org.fcitx.fcitx5.android.ui.common.WarmPaperUi
import org.fcitx.fcitx5.android.ui.common.showWarm
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.ui.setup.SetupActivity
import org.fcitx.fcitx5.android.utils.navigateWithAnim
import org.fcitx.fcitx5.android.utils.parcelable
import org.fcitx.fcitx5.android.utils.startActivity
import splitties.views.topPadding

class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()

    private lateinit var navController: NavController

    private lateinit var toolbarView: androidx.appcompat.widget.Toolbar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WarmPaperUi.enableEdgeToEdge(this)
        val binding = ActivityMainBinding.inflate(layoutInflater)
        toolbarView = binding.toolbar
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val statusBars = windowInsets.getInsets(WindowInsetsCompat.Type.statusBars())
            val navBars = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars())
            binding.navHostFragment.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                leftMargin = navBars.left
                rightMargin = navBars.right
            }
            binding.toolbar.setPadding(navBars.left, statusBars.top, navBars.right, 0)
            windowInsets
        }
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        WarmPaperUi.styleGlassToolbar(binding.toolbar)
        // always show toolbar back arrow icon
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val navHost = binding.navHostFragment.getFragment<NavHostFragment>()
        navController = navHost.navController
        navHost.childFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?
                ) {
                    // 切换时两页叠在一起，都要有底色才不会透出对方的字
                    if (f.parentFragment === navHost && (v.background == null || (v.background as? ColorDrawable)?.color == Color.TRANSPARENT)) {
                        v.setBackgroundColor(WarmPaperUi.palette(v.context).canvas)
                    }
                    if (f !is PaddingPreferenceFragment && f !is MainFragment && f.parentFragment === navHost) {
                        // 这类页面没有大标题，顶栏上的标题一直显示
                        toolbarView.setTag(R.id.ifb_toolbar_owner, null)
                        WarmPaperUi.setToolbarScroll(toolbarView, 0)
                        val applyTop = {
                            val h = toolbarView.height
                            if (h > 0) v.topPadding = h
                        }
                        if (toolbarView.height > 0) applyTop() else toolbarView.doOnLayout { applyTop() }
                    }
                }
            },
            false
        )
        navController.graph = SettingsRoute.createGraph(navController)
        viewModel.toolbarTitle.observe(this) {
            supportActionBar!!.title = it
        }
        viewModel.toolbarShadow.observe(this) {
            binding.toolbar.elevation = 0f // Material 3: flat top app bar
        }
        navController.addOnDestinationChangedListener { _, dest, _ ->
            val isHome = dest.hasRoute<SettingsRoute.Index>()
            // 回首页时顶栏正在淡出，这时改字会看到它跳一下
            if (!isHome) {
                dest.label?.let { viewModel.setToolbarTitle(it.toString()) }
                supportActionBar?.setDisplayHomeAsUpEnabled(true)
            }
            // 首页的大标题跟着内容一起滚动，不占一条顶栏
            fadeToolbar(!isHome)
            if (dest.hasRoute<SettingsRoute.Theme>()) {
                viewModel.disableToolbarShadow()
            } else {
                viewModel.enableToolbarShadow()
            }
        }
        processIntent(intent)
        // Ifboard: a page opened from the keyboard menu goes straight back to the app being typed in
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (routeFromKeyboard &&
                    navController.previousBackStackEntry?.destination?.hasRoute<SettingsRoute.Index>() == true
                ) {
                    finish()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
    }

    private var toolbarShown: Boolean? = null

    /** 顶栏跟着页面一起淡入淡出 */
    private fun fadeToolbar(show: Boolean) {
        if (toolbarShown == show) return
        val first = toolbarShown == null
        toolbarShown = show
        toolbarView.animate().cancel()
        if (first || AppPrefs.getInstance().advanced.disableAnimation.getValue()) {
            toolbarView.alpha = 1f
            toolbarView.visibility = if (show) View.VISIBLE else View.INVISIBLE
            return
        }
        if (show) {
            if (toolbarView.visibility != View.VISIBLE) toolbarView.alpha = 0f
            toolbarView.visibility = View.VISIBLE
            toolbarView.animate().alpha(1f).setDuration(180).withEndAction(null)
        } else {
            toolbarView.animate().alpha(0f).setDuration(180).withEndAction {
                toolbarView.visibility = View.INVISIBLE
                toolbarView.alpha = 1f
            }
        }
    }

    private var routeFromKeyboard = false

    /** 引导页刚要打开：这些弹窗等走完引导回来再问，免得压在下面，引导里还会重复问 */
    private var setupOpening = false
    private var notificationAsked = false

    override fun onResume() {
        super.onResume()
        if (setupOpening) {
            setupOpening = false
            return
        }
        if (!notificationAsked) {
            notificationAsked = true
            checkNotificationPermission()
        }
        promptBackgroundStart()
        if (bgStartDialog?.isShowing != true) promptGrammarModel()
        org.fcitx.fcitx5.android.ifboard.IfboardSync.maybeAutoSync(applicationContext)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val navHost = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as? NavHostFragment
        val current = navHost?.childFragmentManager?.primaryNavigationFragment
        if (current is MainFragment) {
            current.refreshDynamicState()
        }
    }

    private var gramDialog: androidx.appcompat.app.AlertDialog? = null

    /** Ifboard: the grammar model is not in the APK; offer it once, the settings page has it afterwards */
    private fun promptGrammarModel() {
        val gm = org.fcitx.fcitx5.android.ifboard.GrammarModel
        val sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
        if (gramDialog?.isShowing == true || sp.getBoolean(gm.PREF_ASKED, false)) return
        if (gm.installed(this) || gm.busy) {
            sp.edit().putBoolean(gm.PREF_ASKED, true).apply(); return
        }
        gramDialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("下载语法模型？")
            .setMessage(
                "万象语法模型能让整句输入的候选更准确，约 400 MB，建议连接 Wi-Fi 后下载。\n\n" +
                        "下载后自动配置好，保存在应用内，以后升级 Ifboard 不用重新下载。" +
                        "不下载也能正常打字，之后可以在「词库与联想」里随时下载。"
            )
            .setPositiveButton("下载") { _, _ ->
                gm.start(this)
                android.widget.Toast.makeText(this, "已开始下载，进度可在「词库与联想」里查看", android.widget.Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("暂不") { _, _ -> }
            .setOnDismissListener { sp.edit().putBoolean(gm.PREF_ASKED, true).apply() }
            .create()
            .showWarm()
    }

    private var bgStartDialog: androidx.appcompat.app.AlertDialog? = null

    /** Ifboard: vivo / Xiaomi block pages opened from the keyboard until "后台弹出界面" is allowed */
    private fun promptBackgroundStart() {
        val bg = org.fcitx.fcitx5.android.ifboard.BackgroundStart
        val version = org.fcitx.fcitx5.android.BuildConfig.VERSION_NAME
        if (bgStartDialog?.isShowing == true || !bg.shouldPrompt(this, version)) return
        val brand = if (bg.vendor == org.fcitx.fcitx5.android.ifboard.BackgroundStart.Vendor.Vivo) "vivo" else "小米"
        bgStartDialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("允许从键盘打开页面")
            .setMessage(
                "$brand 系统默认禁止新装的应用「后台弹出界面」，所以键盘上的设置按钮、菜单里的选项、" +
                        "剪贴板编辑和语音的麦克风授权都打不开。\n\n" +
                        "点「去开启」，在权限页里打开「后台弹出界面」即可，只需要设置一次。"
            )
            .setPositiveButton("去开启") { _, _ -> bg.openPermissionPage(this) }
            .setNegativeButton("以后再说") { _, _ -> bg.snooze(this, version) }
            .create()
            .showWarm()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        processIntent(intent)
    }

    override fun onSupportNavigateUp(): Boolean {
        // prevent navigate up when child fragment has enabled `OnBackPressedCallback`
        if (onBackPressedDispatcher.hasEnabledCallbacks()) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        // "minimize" the activity if we can't go back
        return navController.navigateUp() || super.onSupportNavigateUp() || moveTaskToBack(false)
    }

    private fun processIntent(intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            Intent.ACTION_MAIN -> if (SetupActivity.shouldShowUp(this)) {
                setupOpening = true
                startActivity<SetupActivity>()
            }
            Intent.ACTION_VIEW -> intent.data?.let {
                AlertDialog.Builder(this)
                    .setTitle(R.string.pinyin_dict)
                    .setMessage(R.string.whether_import_dict)
                    .setNegativeButton(android.R.string.cancel) { _, _ -> }
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        navController.popBackStack(SettingsRoute.Index, false)
                        navController.navigateWithAnim(SettingsRoute.PinyinDict(it))
                    }
                    .create()
                    .showWarm()
            }
            Intent.ACTION_RUN -> {
                val route = intent.parcelable<SettingsRoute>(EXTRA_SETTINGS_ROUTE) ?: return
                routeFromKeyboard = true
                navController.popBackStack(SettingsRoute.Index, false)
                navController.navigateWithAnim(route)
            }
        }
    }

    private var needNotifications by AppPrefs.getInstance().internal.needNotifications

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                needNotifications = true
                return
            }
            // do not ask again if user denied the request
            if (!needNotifications) return
            // always show a dialog to explain why we need notification permission,
            // regardless of `shouldShowRequestPermissionRationale(...)`
            AlertDialog.Builder(this)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setTitle(R.string.notification_permission_title)
                .setMessage(R.string.notification_permission_message)
                .setNegativeButton(R.string.i_do_not_need_it) { _, _ ->
                    // do not ask again if user denied the request
                    needNotifications = false
                }
                .setPositiveButton(R.string.grant_permission) { _, _ ->
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
                }
                .create()
                .showWarm()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 0) return
        // do not ask again if user denied the request
        needNotifications = grantResults.getOrNull(0) == PackageManager.PERMISSION_GRANTED
    }

    override fun onStop() {
        // 连接已断开（引擎在别处被停止等）时跳过保存，不能让整个应用崩溃
        runCatching {
            viewModel.fcitx.runIfReady {
                save()
            }
        }.onFailure { timber.log.Timber.w(it, "skip save on stop") }
        super.onStop()
    }

    companion object {
        const val EXTRA_SETTINGS_ROUTE = "${BuildConfig.APPLICATION_ID}.EXTRA_SETTINGS_ROUTE"
    }

}
