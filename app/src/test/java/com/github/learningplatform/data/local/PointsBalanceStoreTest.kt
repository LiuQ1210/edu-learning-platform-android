package com.github.learningplatform.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PointsBalanceStoreTest {

    @Test
    fun `update publishes latest server balance`() {
        val store = PointsBalanceStore()

        store.update(18)
        assertEquals(18, store.balance.value)

        store.update(8)
        assertEquals(8, store.balance.value)
    }

    @Test
    fun `negative balance is ignored and clear resets to unknown`() {
        val store = PointsBalanceStore()

        store.update(8)
        store.update(-1)
        assertEquals(8, store.balance.value)

        store.clear()
        assertNull(store.balance.value)
    }
}
