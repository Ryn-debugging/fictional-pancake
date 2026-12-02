package com.mangaflow.app.presentation.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import kotlinx.coroutines.delay

/**
 * Centralized Kotatsu-inspired navigation transitions replacing Compose Navigation's slow 700ms
 * default cross-fade with crisp directional tab switching, smooth horizontal slide push/pop
 * transitions for secondary routes, and subtle scale/fade for immersive routes.
 */
object NavigationTransitions {

    const val DEFAULT_TAB_SETTLE_DELAY_MS: Long = 180L
    private const val TAB_ENTER_MS = 200
    private const val TAB_EXIT_MS = 120
    private const val PUSH_ENTER_MS = 240
    private const val PUSH_EXIT_MS = 180
    private const val POP_ENTER_MS = 220
    private const val POP_EXIT_MS = 190
    private const val IMMERSIVE_ENTER_MS = 180
    private const val IMMERSIVE_EXIT_MS = 150

    fun topLevelRouteIndex(destination: NavDestination?): Int = when {
        destination == null -> -1
        destination.hasRoute<HomeRoute>() -> 0
        destination.hasRoute<LibraryRoute>() -> 1
        destination.hasRoute<SearchRoute>() -> 2
        destination.hasRoute<SettingsRoute>() -> 3
        else -> -1
    }

    fun isImmersiveRoute(destination: NavDestination?): Boolean = when {
        destination == null -> false
        destination.hasRoute<ReaderRoute>() -> true
        destination.hasRoute<InAppBrowserRoute>() -> true
        else -> false
    }

    fun enterTransition(
        scope: AnimatedContentTransitionScope<NavBackStackEntry>
    ): EnterTransition {
        val fromIndex = topLevelRouteIndex(scope.initialState.destination)
        val toIndex = topLevelRouteIndex(scope.targetState.destination)
        return when {
            fromIndex >= 0 && toIndex >= 0 -> {
                val direction = if (toIndex >= fromIndex) 1 else -1
                slideInHorizontally(
                    animationSpec = tween(TAB_ENTER_MS, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> (fullWidth * 0.06f).toInt() * direction }
                ) + scaleIn(
                    initialScale = 0.985f,
                    animationSpec = tween(TAB_ENTER_MS, easing = FastOutSlowInEasing)
                ) + fadeIn(
                    animationSpec = tween(TAB_ENTER_MS, easing = FastOutSlowInEasing)
                )
            }
            isImmersiveRoute(scope.targetState.destination) -> {
                fadeIn(
                    animationSpec = tween(IMMERSIVE_ENTER_MS, easing = FastOutSlowInEasing)
                ) + scaleIn(
                    initialScale = 0.97f,
                    animationSpec = tween(IMMERSIVE_ENTER_MS, easing = FastOutSlowInEasing)
                )
            }
            else -> {
                slideInHorizontally(
                    animationSpec = tween(PUSH_ENTER_MS, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> fullWidth / 5 }
                ) + fadeIn(
                    animationSpec = tween(200, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    fun exitTransition(
        scope: AnimatedContentTransitionScope<NavBackStackEntry>
    ): ExitTransition {
        val fromIndex = topLevelRouteIndex(scope.initialState.destination)
        val toIndex = topLevelRouteIndex(scope.targetState.destination)
        return when {
            fromIndex >= 0 && toIndex >= 0 -> {
                fadeOut(animationSpec = tween(TAB_EXIT_MS, easing = FastOutLinearInEasing))
            }
            isImmersiveRoute(scope.targetState.destination) -> {
                fadeOut(animationSpec = tween(IMMERSIVE_EXIT_MS, easing = FastOutLinearInEasing))
            }
            else -> {
                slideOutHorizontally(
                    animationSpec = tween(PUSH_EXIT_MS, easing = FastOutSlowInEasing),
                    targetOffsetX = { fullWidth -> -fullWidth / 12 }
                ) + fadeOut(
                    animationSpec = tween(150, easing = FastOutLinearInEasing)
                )
            }
        }
    }

    fun popEnterTransition(
        scope: AnimatedContentTransitionScope<NavBackStackEntry>
    ): EnterTransition {
        val fromIndex = topLevelRouteIndex(scope.initialState.destination)
        val toIndex = topLevelRouteIndex(scope.targetState.destination)
        return when {
            fromIndex >= 0 && toIndex >= 0 -> {
                val direction = if (toIndex >= fromIndex) 1 else -1
                slideInHorizontally(
                    animationSpec = tween(TAB_ENTER_MS, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> (fullWidth * 0.06f).toInt() * direction }
                ) + fadeIn(animationSpec = tween(TAB_ENTER_MS, easing = FastOutSlowInEasing))
            }
            isImmersiveRoute(scope.initialState.destination) -> {
                fadeIn(animationSpec = tween(IMMERSIVE_ENTER_MS, easing = FastOutSlowInEasing))
            }
            else -> {
                slideInHorizontally(
                    animationSpec = tween(POP_ENTER_MS, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> -fullWidth / 12 }
                ) + fadeIn(
                    animationSpec = tween(180, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    fun popExitTransition(
        scope: AnimatedContentTransitionScope<NavBackStackEntry>
    ): ExitTransition {
        val fromIndex = topLevelRouteIndex(scope.initialState.destination)
        val toIndex = topLevelRouteIndex(scope.targetState.destination)
        return when {
            fromIndex >= 0 && toIndex >= 0 -> {
                fadeOut(animationSpec = tween(TAB_EXIT_MS, easing = FastOutLinearInEasing))
            }
            isImmersiveRoute(scope.initialState.destination) -> {
                fadeOut(
                    animationSpec = tween(IMMERSIVE_EXIT_MS, easing = FastOutLinearInEasing)
                ) + scaleOut(
                    targetScale = 0.97f,
                    animationSpec = tween(IMMERSIVE_EXIT_MS, easing = FastOutLinearInEasing)
                )
            }
            else -> {
                slideOutHorizontally(
                    animationSpec = tween(POP_EXIT_MS, easing = FastOutLinearInEasing),
                    targetOffsetX = { fullWidth -> fullWidth / 4 }
                ) + fadeOut(
                    animationSpec = tween(150, easing = FastOutLinearInEasing)
                )
            }
        }
    }

    fun smoothContentTransitionSpec(): ContentTransform =
        fadeIn(animationSpec = tween(180, easing = FastOutSlowInEasing)) togetherWith
            fadeOut(animationSpec = tween(110, easing = FastOutLinearInEasing))
}

/**
 * Brief Kotatsu-style settling host for top-level tab switches: shows a crisp lightweight loading
 * indicator for [delayMillis] when switching between bottom-bar tabs (skipped on initial cold start)
 * and then reveals [content] with a clean cross-fade without screen-to-screen bleed-through.
 */
@Composable
fun KotatsuTabTransitionHost(
    tabKey: String,
    enableBriefLoading: Boolean,
    delayMillis: Long = NavigationTransitions.DEFAULT_TAB_SETTLE_DELAY_MS,
    content: @Composable () -> Unit
) {
    var isSettling by remember(tabKey, enableBriefLoading) {
        mutableStateOf(enableBriefLoading && delayMillis > 0L)
    }

    LaunchedEffect(tabKey, enableBriefLoading, delayMillis) {
        if (enableBriefLoading && delayMillis > 0L) {
            isSettling = true
            delay(delayMillis)
            isSettling = false
        } else {
            isSettling = false
        }
    }

    AnimatedContent(
        targetState = isSettling,
        transitionSpec = { NavigationTransitions.smoothContentTransitionSpec() },
        label = "kotatsu_tab_settle_$tabKey",
        modifier = Modifier.fillMaxSize()
    ) { loading ->
        if (loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .testTag("tab_transition_loading")
            ) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(3.dp)
                        .align(Alignment.TopCenter)
                )
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(30.dp)
                        .align(Alignment.Center),
                    strokeWidth = 3.dp
                )
            }
        } else {
            content()
        }
    }
}
