package io.heckel.ntfy.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.annotation.AttrRes
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.view.get
import androidx.core.view.size
import androidx.lifecycle.lifecycleScope
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.heckel.ntfy.BuildConfig
import io.heckel.ntfy.R
import io.heckel.ntfy.app.Application
import io.heckel.ntfy.db.Subscription
import io.heckel.ntfy.firebase.FirebaseMessenger
import io.heckel.ntfy.msg.ApiService
import io.heckel.ntfy.msg.NotificationDispatcher
import io.heckel.ntfy.servers.KnownServers
import io.heckel.ntfy.servers.SubscriptionSwitcher
import io.heckel.ntfy.service.SubscriberService
import io.heckel.ntfy.service.SubscriberServiceManager
import io.heckel.ntfy.update.NewsSeen
import io.heckel.ntfy.update.ReleaseNotes
import io.heckel.ntfy.update.UpdateStore
import io.heckel.ntfy.update.UpdateThrottle
import io.heckel.ntfy.util.Log
import io.heckel.ntfy.util.SUBSCRIPTION_ICONS
import io.heckel.ntfy.util.appBaseUrlOrNull
import io.heckel.ntfy.util.isDarkThemeOn
import io.heckel.ntfy.util.isIgnoringBatteryOptimizations
import io.heckel.ntfy.util.maybeSplitTopicUrl
import io.heckel.ntfy.util.shortUrl
import io.heckel.ntfy.work.DeleteWorker
import io.heckel.ntfy.work.PollWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Главный экран «Приложения» (редизайн 03.12.2026).
 *
 * Доставщик показывает, какие приложения получают уведомления через Wynd Push
 * и через какой сервер. Тем, сообщений и ручных подписок здесь нет: приложение
 * подключается само, когда в нём включают уведомления, а сервер приходит от
 * Wynd или добавляется вручную на экране «Серверы».
 */
class MainActivity : AppCompatActivity() {
    private val viewModel by viewModels<SubscriptionsViewModel> {
        SubscriptionsViewModelFactory((application as Application).repository)
    }
    private val repository by lazy { (application as Application).repository }
    private val messenger = FirebaseMessenger()

    // UI elements
    private lateinit var serverLabel: TextView
    private lateinit var serverAddress: TextView
    private lateinit var appsList: LinearLayout
    private lateinit var appsEmpty: View
    private lateinit var appsFooter: View
    private lateinit var problemBanner: View
    private lateinit var updateBanner: View
    private lateinit var newsBanner: View

    // Other stuff
    private lateinit var knownServers: KnownServers
    private val switcher by lazy { SubscriptionSwitcher.from(this, repository) }
    private var workManager: WorkManager? = null // Context-dependent
    private var dispatcher: NotificationDispatcher? = null // Context-dependent
    private var appBaseUrl: String? = null // Context-dependent

    // C225: проверка обновлений идёт в `Application.onCreate` в фоне, а экран
    // читает store только в `onResume`. Слушатель prefs показывает баннер сразу
    // после save/clear, не дожидаясь сворачивания и повторного открытия.
    private var updateStore: UpdateStore? = null
    private val updateListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            runOnUiThread { showHideUpdateBanner() }
        }

    /** Приложение в списке: пакет и его подписки UnifiedPush. */
    private class AppGroup(val appId: String, val subscriptions: List<Subscription>) {
        val servers: List<String> get() = subscriptions.map { it.baseUrl }.distinct()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.screen_apps)

        Log.init(this) // Init logs in all entry points
        Log.d(TAG, "Create $this")

        // Dependencies that depend on Context
        workManager = WorkManager.getInstance(this)
        dispatcher = NotificationDispatcher(this, repository)
        appBaseUrl = appBaseUrlOrNull(this)
        knownServers = KnownServers.from(this)

        // Action bar
        val dynamicColors = repository.getDynamicColorsEnabled()
        val darkMode = isDarkThemeOn(this)
        val toolbarTextColor = Colors.toolbarTextColor(this, dynamicColors, darkMode)
        val toolbar = findViewById<MaterialToolbar>(R.id.design_apps_toolbar)
        toolbar.setTitleTextColor(toolbarTextColor)
        toolbar.overflowIcon?.setTint(toolbarTextColor)
        setSupportActionBar(toolbar)
        title = getString(R.string.main_apps_title)

        // Set system bars appearance
        WyndBars.apply(this)

        // Строка сервера по умолчанию ведёт в «Серверы»
        serverLabel = findViewById(R.id.design_apps_server_label)
        serverAddress = findViewById(R.id.design_apps_server_address)
        findViewById<View>(R.id.design_apps_server_card).setOnClickListener {
            startActivity(Intent(this, ServersActivity::class.java))
        }

        appsList = findViewById(R.id.design_apps_list)
        appsEmpty = findViewById(R.id.design_apps_empty)
        appsFooter = findViewById(R.id.design_apps_footer)

        // Баннер проблемы доставки: «Закрыть» прячет до завтра, «Проверить»
        // открывает настройки приложения — там разрешение и батарея.
        problemBanner = findViewById(R.id.design_apps_problem)
        findViewById<View>(R.id.design_apps_problem_close).setOnClickListener {
            problemBanner.visibility = View.GONE
            repository.setBatteryOptimizationsRemindTime(System.currentTimeMillis() + ONE_DAY_MILLIS)
        }
        findViewById<View>(R.id.design_apps_problem_check).setOnClickListener {
            problemBanner.visibility = View.GONE
            openAppSettings()
        }

        // Баннер обновления (GitHub build only; visibility is toggled in onResume)
        updateBanner = findViewById(R.id.design_apps_update)
        findViewById<View>(R.id.design_apps_update_later).setOnClickListener { updateBanner.visibility = View.GONE }
        findViewById<View>(R.id.design_apps_update_now).setOnClickListener {
            startActivity(Intent(this, UpdateActivity::class.java))
        }
        // Баннер «Что нового»: появляется, пока свежую запись не открыли.
        newsBanner = findViewById(R.id.design_apps_news)
        findViewById<View>(R.id.design_apps_news_dismiss).setOnClickListener {
            newsBanner.visibility = View.GONE
            val notes = try { assets.open("whatsnew.md").bufferedReader().use { it.readText() } } catch (_: Exception) { "" }
            val latest = ReleaseNotes.latestVersion(notes)
            if (latest.isNotEmpty()) NewsSeen.markSeen(this, latest)
        }
        findViewById<View>(R.id.design_apps_news_open).setOnClickListener {
            startActivity(Intent(this, WhatsNewActivity::class.java))
        }

        // Update main list based on viewModel (& its datasource/livedata)
        viewModel.list().observe(this) {
            it?.let { subscriptions ->
                showApps(subscriptions)

                // Add scrub terms to log (in case it gets exported)
                subscriptions.forEach { s ->
                    Log.addScrubTerm(shortUrl(s.baseUrl), Log.TermType.Domain)
                    Log.addScrubTerm(s.topic)
                }
            }
        }

        // Add scrub terms to log (in case it gets exported) // FIXME this should be in Log.getFormatted
        repository.getUsersLiveData().observe(this) {
            it?.let { users ->
                users.forEach { u ->
                    Log.addScrubTerm(shortUrl(u.baseUrl), Log.TermType.Domain)
                    Log.addScrubTerm(u.username, Log.TermType.Username)
                    Log.addScrubTerm(u.password, Log.TermType.Password)
                }
            }
        }

        // Scrub terms for last topics // FIXME this should be in Log.getFormatted
        repository.getLastShareTopics().forEach { topicUrl ->
            maybeSplitTopicUrl(topicUrl)?.let {
                Log.addScrubTerm(shortUrl(it.first), Log.TermType.Domain)
                Log.addScrubTerm(it.second, Log.TermType.Term)
            }
        }

        // React to changes in instant delivery setting
        viewModel.listIdsWithInstantStatus().observe(this) {
            SubscriberServiceManager.refresh(this)
        }

        // Create notification channels right away, so we can configure them immediately after installing the app
        dispatcher?.init()

        // Subscribe to control Firebase channel (so we can re-start the foreground service if it dies)
        messenger.subscribe(ApiService.CONTROL_TOPIC)

        // Darrkkkk mode
        AppCompatDelegate.setDefaultNightMode(repository.getDarkMode())

        // Background things
        schedulePeriodicPollWorker()
        schedulePeriodicServiceRestartWorker()
        schedulePeriodicDeleteWorker()

        // Permissions
        maybeRequestNotificationPermission()

        // FIXME 2026-05-04: Remove this migration after 1 month
        migrateSubscriptionIconsFromCache()
    }

    private fun maybeRequestNotificationPermission() {
        // Android 13 (SDK 33) requires that we ask for permission to post notifications
        // https://developer.android.com/develop/ui/views/notifications/notification-permission

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_DENIED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onResume() {
        super.onResume()
        // C225: проверка могла закончиться до этого onResume — тогда баннер
        // ниже прочитает готовое значение. Если она закончится позже, экран
        // разбудит слушатель prefs.
        if (BuildConfig.FLAVOR == "standard") {
            updateStore?.unlisten(updateListener)
            UpdateStore(this).also { store ->
                updateStore = store
                store.listen(updateListener)
            }
            // C230: проверка при старте процесса — не единственная; при
            // возврате на экран спрашиваем снова, но не чаще раза в час.
            (application as Application).scheduleUpdateCheck(UpdateThrottle.RESUME_INTERVAL_MILLIS)
        }
        showHideUpdateBanner()
        showHideNewsBanner()
        showHideProblemBanner()
        // Сервер по умолчанию могли сменить на экране «Серверы», а список
        // подписок при этом не меняется.
        bindServerCard()
        checkSubscriptionsMuted()
    }

    override fun onPause() {
        // Слушатель живёт только пока экран на переднем плане: следующий
        // onResume сам перечитает store и заново подпишется.
        updateStore?.unlisten(updateListener)
        updateStore = null
        super.onPause()
    }

    private fun showHideUpdateBanner() {
        val release = if (BuildConfig.FLAVOR == "standard") UpdateStore(this).available() else null
        if (release == null) {
            updateBanner.visibility = View.GONE
            return
        }
        findViewById<TextView>(R.id.design_apps_update_text).text =
            getString(R.string.main_banner_update_text, release.version)
        updateBanner.visibility = View.VISIBLE
    }
    private fun showHideNewsBanner() {
        val notes = try { assets.open("whatsnew.md").bufferedReader().use { it.readText() } } catch (_: Exception) { "" }
        val latest = ReleaseNotes.latestVersion(notes)
        if (latest.isEmpty() || !NewsSeen.hasUnseen(this, latest)) {
            newsBanner.visibility = View.GONE
            return
        }
        findViewById<TextView>(R.id.design_apps_news_text).text =
            getString(R.string.main_banner_news_text, latest)
        newsBanner.visibility = View.VISIBLE
    }

    /**
     * Баннер проблемы доставки: уведомления могут не приходить, пока не дано
     * разрешение на уведомления или включена оптимизация батареи. «Закрыть»
     * не напоминает до следующего дня.
     */
    private fun showHideProblemBanner() {
        val remindTimeReached = repository.getBatteryOptimizationsRemindTime() < System.currentTimeMillis()
        val ignoringOptimizations = isIgnoringBatteryOptimizations(this)
        val notificationsDenied = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_DENIED
        val show = remindTimeReached && (!ignoringOptimizations || notificationsDenied)
        Log.d(TAG, "Delivery problem: ignoring optimizations = $ignoringOptimizations (we want this to be true); notifications denied = $notificationsDenied; remind time reached = $remindTimeReached; banner = $show")
        problemBanner.visibility = if (show) View.VISIBLE else View.GONE
    }

    /** Настройки приложения: разрешение на уведомления и оптимизация батареи. */
    private fun openAppSettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:$packageName".toUri()
                )
            )
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun checkSubscriptionsMuted(delayMillis: Long = 0L) {
        lifecycleScope.launch(Dispatchers.IO) {
            delay(delayMillis) // Just to be sure we've initialized all the things, we wait a bit ...
            Log.d(TAG, "Checking global and subscription-specific 'muted until' timestamp")

            // Check global
            val changed = repository.checkGlobalMutedUntil()
            if (changed) {
                Log.d(TAG, "Global muted until timestamp expired; updating prefs")
            }

            // Check subscriptions
            repository.getSubscriptions().forEach { subscription ->
                val mutedUntilExpired = subscription.mutedUntil > 1L && System.currentTimeMillis()/1000 > subscription.mutedUntil
                if (mutedUntilExpired) {
                    Log.d(TAG, "Subscription ${subscription.id}: Muted until timestamp expired, updating subscription")
                    repository.updateSubscription(subscription.copy(mutedUntil = 0L))
                }
            }
        }
    }

    /** Список приложений: по строке на пакет; во второй строке — сервер и число подписок. */
    private fun showApps(subscriptions: List<Subscription>) {
        val apps = subscriptions
            .filter { it.upAppId != null }
            .groupBy { it.upAppId!! }
            .map { (appId, list) -> AppGroup(appId, list) }

        appsList.removeAllViews()
        apps.forEach { app -> appsList.addView(appRow(app)) }

        val hasApps = apps.isNotEmpty()
        appsList.visibility = if (hasApps) View.VISIBLE else View.GONE
        appsEmpty.visibility = if (hasApps) View.GONE else View.VISIBLE
        // В пустом состоянии два блока текста: отдельный футер повторил бы второй.
        appsFooter.visibility = if (hasApps) View.VISIBLE else View.GONE
        bindServerCard()
    }

    /** Строка сервера: адрес по умолчанию или приглашение выбрать. */
    private fun bindServerCard() {
        val address = knownServers.active()
        if (address == null) {
            serverLabel.text = getString(R.string.main_server_not_set)
            serverAddress.text = getString(R.string.main_server_choose)
            serverAddress.setTextColor(
                MaterialColors.getColor(serverAddress, R.attr.colorPrimary, Color.BLACK)
            )
        } else {
            serverLabel.text = getString(R.string.main_server_default_label)
            serverAddress.text = shortUrl(address)
            // Цвет задаём в обоих состояниях: строка «Выбрать» терракотовая,
            // и без явного сброса адрес унаследовал бы её.
            serverAddress.setTextColor(
                MaterialColors.getColor(serverAddress, R.attr.colorOnSurface, Color.BLACK)
            )
        }
    }

    private fun appRow(app: AppGroup): View {
        val row = layoutInflater.inflate(R.layout.item_app, appsList, false)
        val icon = row.findViewById<ImageView>(R.id.design_app_icon)
        appIcon(app.appId)?.let { drawable ->
            // Значок пакета — своим цветом (без тони), в круге-подложке, как
            // на принятых кадрах; поле меньше, чем у общего значка.
            icon.imageTintList = null
            val padding = (ICON_PADDING_DP * resources.displayMetrics.density).toInt()
            icon.setPadding(padding, padding, padding, padding)
            icon.setImageDrawable(drawable)
        }
        row.findViewById<TextView>(R.id.design_app_name).text = appLabel(app.appId)
        row.findViewById<TextView>(R.id.design_app_detail).text = appDetail(app)
        row.setOnClickListener { showAppSheet(app) }
        return row
    }

    /** «push.wynd.mixfed.ru · 1 подписка» — серверы приложения и число подписок. */
    private fun appDetail(app: AppGroup): String {
        val count = app.subscriptions.size
        val countText = resources.getQuantityString(R.plurals.apps_subscriptions, count, count)
        val servers = app.servers.joinToString(", ") { shortUrl(it) }
        return getString(R.string.apps_item_detail, servers, countText)
    }

    private fun appLabel(appId: String): String = try {
        packageManager.getApplicationInfo(appId, 0).loadLabel(packageManager).toString().ifBlank { appId }
    } catch (_: Exception) {
        appId
    }

    private fun appIcon(appId: String): Drawable? = try {
        packageManager.getApplicationIcon(appId)
    } catch (_: Exception) {
        null
    }

    /**
     * Лист действий приложения: «Открыть уведомления», «Сменить сервер»
     * с текущим адресом в подписи и «Удалить из Wynd Push». Выбор сервера
     * открывается вторым листом.
     */
    private fun showAppSheet(app: AppGroup) {
        val sheet = BottomSheetDialog(this, R.style.ThemeOverlay_Wynd_BottomSheetDialog)
        val content = layoutInflater.inflate(R.layout.app_action_sheet, null)
        content.findViewById<TextView>(R.id.app_sheet_title).text = appLabel(app.appId)
        content.findViewById<TextView>(R.id.app_sheet_current_server).text =
            getString(R.string.app_sheet_current, app.servers.joinToString(", ") { shortUrl(it) })
        // Подпись пункта — число подписок приложения, как в принятом кадре
        // листа 05.12.2026: «1 подписка».
        val subscriptions = app.subscriptions.size
        content.findViewById<TextView>(R.id.app_sheet_notifications_summary).text =
            resources.getQuantityString(R.plurals.app_sheet_subscriptions, subscriptions, subscriptions)
        content.findViewById<View>(R.id.app_sheet_notifications).setOnClickListener {
            sheet.dismiss()
            // Объединённый список всех подписок приложения — отдельный экран
            // (решение владельца 05.12.2026).
            startActivity(AppNotificationsActivity.intent(this, app.appId))
        }
        content.findViewById<View>(R.id.app_sheet_change_server).setOnClickListener {
            sheet.dismiss()
            showServerPicker(app)
        }
        content.findViewById<View>(R.id.app_sheet_delete).setOnClickListener {
            sheet.dismiss()
            confirmAppDelete(app)
        }
        content.findViewById<View>(R.id.app_sheet_cancel).setOnClickListener { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.show()
    }

    /**
     * Второй лист: выбор сервера для приложения. Текущий отмечен галочкой;
     * выбор переводит подписки этого приложения на новый адрес (вариант B,
     * решение владельца 04.12.2026). Остальные приложения не меняются.
     */
    private fun showServerPicker(app: AppGroup) {
        val sheet = BottomSheetDialog(this, R.style.ThemeOverlay_Wynd_BottomSheetDialog)
        val content = layoutInflater.inflate(R.layout.server_pick_sheet, null)
        content.findViewById<TextView>(R.id.server_pick_title).text =
            getString(R.string.app_server_sheet_title, appLabel(app.appId))
        val list = content.findViewById<LinearLayout>(R.id.server_pick_list)
        val current = app.servers
        (knownServers.list() + current).distinct().forEach { address ->
            val row = layoutInflater.inflate(R.layout.item_server, list, false)
            row.findViewById<TextView>(R.id.design_server_address).text = shortUrl(address)
            row.findViewById<View>(R.id.design_server_status).visibility = View.GONE
            val isCurrent = address in current
            setIcon(
                row.findViewById(R.id.design_server_icon),
                if (isCurrent) R.drawable.ic_wynd_check else R.drawable.ic_wynd_server,
                if (isCurrent) R.attr.colorPrimary else R.attr.colorOnSurfaceVariant
            )
            row.setOnClickListener {
                sheet.dismiss()
                if (!isCurrent) switchAppServer(app, address)
            }
            list.addView(row)
        }
        content.findViewById<View>(R.id.server_pick_cancel).setOnClickListener { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.show()
    }

    private fun switchAppServer(app: AppGroup, address: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = switcher.switch(address) { it.upAppId == app.appId }
            runOnUiThread {
                when {
                    result.invalid -> toast(R.string.server_confirm_invalid)
                    result.failed > 0 -> toast(R.string.server_confirm_partial)
                }
            }
        }
    }

    /**
     * Удаление приложения из Wynd Push снимает его подписки: уведомления
     * перестают приходить, само приложение остаётся на телефоне и может
     * подключиться снова.
     */
    private fun confirmAppDelete(app: AppGroup) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.app_delete_title)
            .setMessage(getString(R.string.app_delete_message, appLabel(app.appId)))
            .setPositiveButton(R.string.server_list_delete) { _, _ ->
                app.subscriptions.forEach { viewModel.remove(this, it.id) }
            }
            .setNegativeButton(R.string.server_confirm_cancel, null)
            .show()
    }

    private fun toast(message: Int) {
        Toast.makeText(this, getString(message), Toast.LENGTH_LONG).show()
    }

    /** Wynd line icon (24 px, stroke 1.6) tinted with a theme color attribute. */
    private fun setIcon(view: View, @DrawableRes res: Int, @AttrRes colorAttr: Int) {
        val image = view as ImageView
        val drawable = AppCompatResources.getDrawable(view.context, res)?.mutate() ?: return
        drawable.setTint(MaterialColors.getColor(view, colorAttr, Color.BLACK))
        image.setImageDrawable(drawable)
    }

    private fun schedulePeriodicPollWorker() {
        val workerVersion = repository.getPollWorkerVersion()
        val workPolicy = if (workerVersion == PollWorker.VERSION) {
            Log.d(TAG, "Poll worker version matches: choosing KEEP as existing work policy")
            ExistingPeriodicWorkPolicy.KEEP
        } else {
            Log.d(TAG, "Poll worker version DOES NOT MATCH: choosing REPLACE as existing work policy")
            repository.setPollWorkerVersion(PollWorker.VERSION)
            ExistingPeriodicWorkPolicy.REPLACE
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val work = PeriodicWorkRequestBuilder<PollWorker>(POLL_WORKER_INTERVAL_MINUTES, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .addTag(PollWorker.TAG)
            .addTag(PollWorker.WORK_NAME_PERIODIC_ALL)
            .build()
        Log.d(TAG, "Poll worker: Scheduling period work every $POLL_WORKER_INTERVAL_MINUTES minutes")
        workManager!!.enqueueUniquePeriodicWork(PollWorker.WORK_NAME_PERIODIC_ALL, workPolicy, work)
    }

    private fun schedulePeriodicDeleteWorker() {
        val workerVersion = repository.getDeleteWorkerVersion()
        val workPolicy = if (workerVersion == DeleteWorker.VERSION) {
            Log.d(TAG, "Delete worker version matches: choosing KEEP as existing work policy")
            ExistingPeriodicWorkPolicy.KEEP
        } else {
            Log.d(TAG, "Delete worker version DOES NOT MATCH: choosing REPLACE as existing work policy")
            repository.setDeleteWorkerVersion(DeleteWorker.VERSION)
            ExistingPeriodicWorkPolicy.REPLACE
        }
        val work = PeriodicWorkRequestBuilder<DeleteWorker>(DELETE_WORKER_INTERVAL_MINUTES, TimeUnit.MINUTES)
            .addTag(DeleteWorker.TAG)
            .addTag(DeleteWorker.WORK_NAME_PERIODIC_ALL)
            .build()
        Log.d(TAG, "Delete worker: Scheduling period work every $DELETE_WORKER_INTERVAL_MINUTES minutes")
        workManager!!.enqueueUniquePeriodicWork(DeleteWorker.WORK_NAME_PERIODIC_ALL, workPolicy, work)
    }

    private fun schedulePeriodicServiceRestartWorker() {
        val workerVersion = repository.getAutoRestartWorkerVersion()
        val workPolicy = if (workerVersion == SubscriberService.SERVICE_START_WORKER_VERSION) {
            Log.d(TAG, "ServiceStartWorker version matches: choosing KEEP as existing work policy")
            ExistingPeriodicWorkPolicy.KEEP
        } else {
            Log.d(TAG, "ServiceStartWorker version DOES NOT MATCH: choosing REPLACE as existing work policy")
            repository.setAutoRestartWorkerVersion(SubscriberService.SERVICE_START_WORKER_VERSION)
            ExistingPeriodicWorkPolicy.REPLACE
        }
        val work = PeriodicWorkRequestBuilder<SubscriberServiceManager.ServiceStartWorker>(SERVICE_START_WORKER_INTERVAL_MINUTES, TimeUnit.MINUTES)
            .addTag(SubscriberService.TAG)
            .addTag(SubscriberService.SERVICE_START_WORKER_WORK_NAME_PERIODIC)
            .build()
        Log.d(TAG, "ServiceStartWorker: Scheduling period work every $SERVICE_START_WORKER_INTERVAL_MINUTES minutes")
        workManager?.enqueueUniquePeriodicWork(SubscriberService.SERVICE_START_WORKER_WORK_NAME_PERIODIC, workPolicy, work)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main_apps, menu)

        // Tint menu icons based on theme
        val toolbarTextColor = Colors.toolbarTextColor(this, repository.getDynamicColorsEnabled(), isDarkThemeOn(this))
        for (i in 0 until menu.size) {
            menu[i].icon?.setTint(toolbarTextColor)
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.main_menu_settings -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    // FIXME 2026-05-04: Remove this migration after 1 month
    private fun migrateSubscriptionIconsFromCache() {
        lifecycleScope.launch(Dispatchers.IO) {
            delay(5_000) // 5 seconds
            try {
                val oldDir = File(cacheDir, SUBSCRIPTION_ICONS)
                if (!oldDir.exists() || !oldDir.isDirectory) return@launch
                val newDir = File(filesDir, SUBSCRIPTION_ICONS)
                if (!newDir.exists()) newDir.mkdirs()
                oldDir.listFiles()?.forEach { oldFile ->
                    val newFile = File(newDir, oldFile.name)
                    if (newFile.exists()) {
                        oldFile.delete()
                        return@forEach
                    }
                    if (oldFile.renameTo(newFile)) {
                        val subscriptionId = oldFile.name.toLongOrNull() ?: return@forEach
                        val newUri = FileProvider.getUriForFile(
                            this@MainActivity,
                            BuildConfig.APPLICATION_ID + ".provider",
                            newFile
                        )
                        repository.updateSubscriptionIcon(subscriptionId, newUri.toString())
                    }
                }
                oldDir.delete()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to migrate subscription icons", e)
            }
        }
    }

    companion object {
        const val TAG = "NtfyMainActivity"
        const val EXTRA_SUBSCRIPTION_ID = "subscriptionId"
        const val EXTRA_SUBSCRIPTION_BASE_URL = "subscriptionBaseUrl"
        const val EXTRA_SUBSCRIPTION_TOPIC = "subscriptionTopic"
        const val EXTRA_SUBSCRIPTION_DISPLAY_NAME = "subscriptionDisplayName"
        const val EXTRA_SUBSCRIPTION_INSTANT = "subscriptionInstant"
        const val EXTRA_SUBSCRIPTION_MUTED_UNTIL = "subscriptionMutedUntil"
        const val ANIMATION_DURATION = 80L
        const val ONE_DAY_MILLIS = 86400000L

        // Поле настоящего значка приложения в круге 40 dp (8 dp с каждой стороны).
        private const val ICON_PADDING_DP = 8

        // As per documentation: The minimum repeat interval that can be defined is 15 minutes
        // (same as the JobScheduler API), but in practice 15 doesn't work. Using 16 here.
        // Thanks to varunon9 (https://gist.github.com/varunon9/f2beec0a743c96708eb0ef971a9ff9cd) for this!

        const val POLL_WORKER_INTERVAL_MINUTES = 60L
        const val DELETE_WORKER_INTERVAL_MINUTES = 8 * 60L
        const val SERVICE_START_WORKER_INTERVAL_MINUTES = 3 * 60L
    }
}
