package com.warmuptime.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warmuptime.app.data.AuthStore
import com.warmuptime.app.data.Role
import com.warmuptime.app.data.SettingsStore
import com.warmuptime.app.data.SyncManager
import kotlinx.coroutines.flow.MutableStateFlow

private enum class Tab(val title: String, val icon: ImageVector) {
    TODAY("Сегодня", Icons.Filled.Home),
    WORKOUT("Разминка", Icons.Filled.Favorite),
    STUDY("Исследование", Icons.Filled.Info),
    SETTINGS("Настройки", Icons.Filled.Settings),
    CLIENTS("Клиенты", Icons.Filled.Person),
    PATIENTS("Пациенты", Icons.Filled.Person),
    COACH_WORKOUTS("Комплексы", Icons.Filled.List),
    ACCOUNT("Аккаунт", Icons.Filled.AccountCircle),
}

/** Набор вкладок зависит от роли (Концепция, табл. 4). */
private fun tabsFor(role: Role): List<Tab> = when (role) {
    Role.USER -> listOf(Tab.TODAY, Tab.WORKOUT, Tab.STUDY, Tab.SETTINGS)
    Role.COACH -> listOf(Tab.CLIENTS, Tab.COACH_WORKOUTS, Tab.ACCOUNT)
    Role.DOCTOR -> listOf(Tab.PATIENTS, Tab.ACCOUNT)
    Role.ADMIN -> listOf(Tab.ACCOUNT)
}

class MainActivity : ComponentActivity() {
    /** Нажали на напоминание: открыть вкладку «Разминка». */
    private val openWorkout = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            WarmUpTheme {
                val auth by AuthStore.get(this).state.collectAsStateWithLifecycle()
                val settings by SettingsStore.get(this).settings.collectAsStateWithLifecycle()
                val account = auth.account
                when {
                    !auth.loggedIn || account == null -> AuthScreen()
                    account.role == Role.USER && !settings.onboardingDone -> OnboardingScreen()
                    else -> MainTabs(tabsFor(account.role), openWorkout)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // На любой вкладке: подтянуть изменения с сервера (например, лимит от врача) и отправить свои.
        SyncManager.requestSync(this, delayMillis = 0)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_WORKOUT, false) == true) openWorkout.value = true
    }

    companion object {
        const val EXTRA_OPEN_WORKOUT = "open_workout"
    }
}

@Composable
private fun MainTabs(tabs: List<Tab>, openWorkout: MutableStateFlow<Boolean>) {
    var tab by rememberSaveable(tabs) { mutableIntStateOf(0) }
    val wantWorkout by openWorkout.collectAsStateWithLifecycle()
    LaunchedEffect(wantWorkout) {
        if (wantWorkout) {
            tabs.indexOf(Tab.WORKOUT).takeIf { it >= 0 }?.let { tab = it }
            openWorkout.value = false
        }
    }
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.title) },
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tabs[tab.coerceIn(tabs.indices)]) {
                Tab.TODAY -> TodayScreen()
                Tab.WORKOUT -> WorkoutScreen()
                Tab.STUDY -> StudyScreen()
                Tab.SETTINGS -> SettingsScreen()
                Tab.CLIENTS, Tab.PATIENTS -> ClientsScreen()
                Tab.COACH_WORKOUTS -> CoachWorkoutsScreen()
                Tab.ACCOUNT -> AccountScreen()
            }
        }
    }
}
