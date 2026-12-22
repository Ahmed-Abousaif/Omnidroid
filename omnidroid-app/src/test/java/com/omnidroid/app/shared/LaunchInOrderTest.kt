package com.omnidroid.app.shared

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchInOrderTest {
    @Test
    fun `quick taps are saved in the order they were made`() =
        runBlocking {
            val scope = CoroutineScope(Dispatchers.Default)
            val order = Mutex()
            val written = mutableListOf<Int>()
            (0 until 50)
                .map { tap ->
                    scope.launchInOrder(order) {
                        // Earlier writes take longer, which used to let a later tap overtake them.
                        delay((50 - tap) / 10L)
                        written += tap
                    }
                }.joinAll()
            assertEquals((0 until 50).toList(), written)
        }
}
