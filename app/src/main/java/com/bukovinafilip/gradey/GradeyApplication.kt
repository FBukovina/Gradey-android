package com.bukovinafilip.gradey

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import com.bukovinafilip.gradey.data.AndroidGradeyConfig
import com.bukovinafilip.gradey.data.AndroidGradeyGraph
import com.revenuecat.purchases.Purchases
import com.revenuecat.purchases.PurchasesConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GradeyApplication : Application() {
    val updates by lazy { com.bukovinafilip.gradey.updates.AppUpdateManager(this) }
    val absenceOverrides by lazy { com.bukovinafilip.gradey.data.AndroidAbsenceOverrideRepository(this) }
    val demoAbsenceOverrides by lazy { com.bukovinafilip.gradey.data.InMemoryAbsenceOverrideRepository() }
    val personalPlanner by lazy { com.bukovinafilip.gradey.data.AndroidPersonalPlannerRepository(this) }
    val plannerCalendarMirror by lazy { com.bukovinafilip.gradey.domain.PlannerCalendarMirror(
        personalPlanner, com.bukovinafilip.gradey.data.AndroidPlannerCalendarStateStore(this),
        com.bukovinafilip.gradey.data.AndroidPlannerCalendarAdapter(this),
    ) }
    val demoPlanner by lazy { com.bukovinafilip.gradey.data.InMemoryPersonalPlannerRepository() }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var graph: AndroidGradeyGraph
        private set

    lateinit var activeGraph: AndroidGradeyGraph
    val localGraph: AndroidGradeyGraph by lazy {
        if (!graph.isDemo) graph else AndroidGradeyGraph.create(this, AndroidGradeyConfig("", "", "", "", useMockData = false))
    }
    fun createDemoGraph(): AndroidGradeyGraph = AndroidGradeyGraph.create(this, AndroidGradeyConfig("", "", "", "", useMockData = true))

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel(this)
        com.bukovinafilip.gradey.feature.support.GradeySupport.initialize(this,
            com.bukovinafilip.gradey.feature.support.SupportConfiguration.from(BuildConfig.INTERCOM_ANDROID_API_KEY, BuildConfig.INTERCOM_APP_ID))

        if (BuildConfig.REVENUECAT_ANDROID_KEY.isNotBlank()) {
            Purchases.configure(PurchasesConfiguration.Builder(this, BuildConfig.REVENUECAT_ANDROID_KEY).build())
        }

        graph = AndroidGradeyGraph.create(
            context = this,
            config = AndroidGradeyConfig(
                supabaseUrl = BuildConfig.SUPABASE_URL,
                supabaseAnonKey = BuildConfig.SUPABASE_ANON_KEY,
                webBaseURL = BuildConfig.GRADEY_WEB_URL,
                googleWebClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID,
                appleOAuthClientId = BuildConfig.APPLE_OAUTH_CLIENT_ID,
                revenueCatAndroidKey = BuildConfig.REVENUECAT_ANDROID_KEY,
                useMockData = BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_ANON_KEY.isBlank(),
            ),
        )
        activeGraph = if (getSharedPreferences("gradey-mode", 0).getBoolean("guest", false)) localGraph else graph
        updates.start()
        retryPendingSignOutsWhenOnline()
    }

    /** The first callback arrives right away when online, so this also covers app start. */
    private fun retryPendingSignOutsWhenOnline() {
        val connectivity = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    appScope.launch { runCatching { graph.gradeyAuthRepository.retryPendingSignOuts() } }
                }
            })
        }
    }
}
