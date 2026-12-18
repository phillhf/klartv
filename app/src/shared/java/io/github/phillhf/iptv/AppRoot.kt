package io.github.phillhf.iptv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import io.github.phillhf.iptv.data.Kind
import io.github.phillhf.iptv.platform.BackHandler
import io.github.phillhf.iptv.platform.LocalAppContext
import io.github.phillhf.iptv.platform.ServerPermission
import io.github.phillhf.iptv.ui.ActorScreen
import io.github.phillhf.iptv.ui.AddAccountScreen
import io.github.phillhf.iptv.ui.HomeScreen
import io.github.phillhf.iptv.ui.LogScreen
import io.github.phillhf.iptv.ui.MovieScreen
import io.github.phillhf.iptv.ui.MultiViewScreen
import io.github.phillhf.iptv.ui.DataWarning
import io.github.phillhf.iptv.ui.PinRequest
import io.github.phillhf.iptv.ui.ProfilePicker
import io.github.phillhf.iptv.ui.ReminderPopup
import io.github.phillhf.iptv.ui.SeriesScreen
import io.github.phillhf.iptv.ui.SyncScreen

@Composable
internal fun App(vm: AppViewModel) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            BackHandler(enabled = vm.syncOpen) { vm.closeSync() }
            if (vm.syncOpen) {
                SyncScreen(vm)
            } else if (vm.active == null) {
                AddAccountScreen(vm, onCancel = null)
            } else if (vm.choosingProfile) {
                BackHandler(enabled = true) { vm.chooseProfile(vm.profileId) }
                ProfilePicker(vm)
            } else {
                BackHandler(enabled = vm.stack.size > 1) { vm.back() }
                when (val top = vm.stack.last()) {
                    Screen.Home -> HomeScreen(vm)
                    Screen.AddAccount -> AddAccountScreen(vm, onCancel = { vm.back() })
                    Screen.MultiView -> MultiViewScreen(vm)
                    Screen.Log -> LogScreen(onBack = { vm.back() })
                    is Screen.Movie -> MovieScreen(vm, top.stream)
                    is Screen.Series -> SeriesScreen(vm, top.stream)
                    is Screen.Actor -> ActorScreen(vm, top.person)
                }
            }
            PinRequest(vm)
            DataWarning(vm)
            ReminderPopup(vm)
            val context = LocalAppContext.current
            val live = vm.readyCatalog(Kind.LIVE)
            LaunchedEffect(vm.pendingChannel, live) { if (live != null) vm.playPending(context) }
        }
        ServerPermission(vm.active?.let { it.server.ifBlank { it.m3uUrl } })
    }
}
