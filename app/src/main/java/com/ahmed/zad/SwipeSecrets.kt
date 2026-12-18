package com.ahmed.zad

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Secret 8: three pull-downs at the top of the home list on the same day.
 * One pull counts each time the finger drags the list down past a short distance while it sits at
 * the very top, so ordinary scrolling through the list never counts.
 */
@Composable
internal fun rememberPullDownSecret(
    vm: MainViewModel,
    listState: LazyListState,
    secretId: Int = 8,
): NestedScrollConnection {
    val threshold = with(LocalDensity.current) { 110.dp.toPx() }
    return remember(vm, listState, secretId, threshold) {
        object : NestedScrollConnection {
            private var pulled = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag) {
                    val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                    if (available.y > 0f && atTop) {
                        pulled += available.y
                        if (pulled >= threshold) {
                            pulled = 0f
                            vm.noteHomePullDown(secretId)
                        }
                    } else if (available.y < 0f) {
                        pulled = 0f
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
}

/**
 * Secret 21: five fast swipes inside the reports screen. A swipe only counts when the list starts
 * flinging with real speed, so a slow drag or a small nudge never counts.
 */
@Composable
internal fun rememberFastSwipeSecret(
    vm: MainViewModel,
    secretId: Int = 21,
): NestedScrollConnection {
    val minVelocity = with(LocalDensity.current) { 900.dp.toPx() }
    return remember(vm, secretId, minVelocity) {
        object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (abs(available.y) >= minVelocity) vm.noteReportsSwipe(secretId)
                return Velocity.Zero
            }
        }
    }
}
