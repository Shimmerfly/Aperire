package com.dollchestra.aperire.ui.designsystem.kit

import org.junit.Assert.assertEquals
import org.junit.Test

class AperireSortOptionsTest {

    @Test
    fun sortOrderOptionNextCyclesThroughAllThreeStates() {
        assertEquals(AperireSortOrderOption.Descending, AperireSortOrderOption.Ascending.next())
        assertEquals(AperireSortOrderOption.Random, AperireSortOrderOption.Descending.next())
        assertEquals(AperireSortOrderOption.Ascending, AperireSortOrderOption.Random.next())
    }
}
