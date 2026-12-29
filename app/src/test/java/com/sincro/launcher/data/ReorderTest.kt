package com.sincro.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderTest {
    private val apps = listOf("a", "b", "c", "d")

    @Test fun moveForward() = assertEquals(listOf("b", "c", "a", "d"), apps.moved("a", 2))

    @Test fun moveBackward() = assertEquals(listOf("a", "d", "b", "c"), apps.moved("d", 1))

    @Test fun samePosition() = assertEquals(apps, apps.moved("b", 1))

    @Test fun beyondEndGoesLast() = assertEquals(listOf("a", "c", "d", "b"), apps.moved("b", 99))

    @Test fun unknownItemIsIgnored() = assertEquals(apps, apps.moved("z", 0))
}
