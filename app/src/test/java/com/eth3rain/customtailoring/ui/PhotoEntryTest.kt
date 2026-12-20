package com.eth3rain.customtailoring.ui

import com.eth3rain.customtailoring.ui.flow.GarmentPhotoUiState
import com.eth3rain.customtailoring.ui.measure.MeasureUiState
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoEntryTest {
    @Test
    fun deletingRejectedPhotoOnlyUnlocksReviewedRemainder() {
        val batch = GarmentPhotoUiState(photoPaths = listOf("a", "b", "c"))
        val mixed = batch.copy(photoProblems = mapOf("a" to "不清晰", "c" to "不是服装"))
        assertEquals(false, mixed.withoutPhoto("a").canProceed)
        assertEquals(true, mixed.withoutPhoto("a").withoutPhoto("c").canProceed)
        assertEquals(false, mixed.withoutPhoto("a").withoutPhoto("c").withoutPhoto("b").canProceed)
        assertEquals(false, batch.copy(reviewError = "请重试").withoutPhoto("a").canProceed)
        assertEquals(false, batch.withoutPhoto("a").canProceed)
        assertEquals(batch.copy(reviewing = true), batch.copy(reviewing = true).withoutPhoto("a"))
    }

    @Test
    fun eachModuleRequiresCompletedImport() {
        for (paths in listOf(emptyList(), listOf("photo.jpg"))) {
            for (importing in listOf(false, true)) {
                for (reviewing in listOf(false, true)) {
                    val ready = paths.isNotEmpty() && !importing && !reviewing
                    assertEquals(ready, MeasureUiState(photoPaths = paths, importing = importing, reviewing = reviewing).canProceed)
                    val batch = GarmentPhotoUiState(photoPaths = paths, importing = importing, reviewing = reviewing)
                    assertEquals(false, batch.canProceed)
                    assertEquals(ready, batch.copy(approved = true).canProceed)
                }
            }
        }
    }
}
