package com.eth3rain.customtailoring.ui

import com.eth3rain.customtailoring.ui.flow.GarmentPhotoUiState
import com.eth3rain.customtailoring.ui.measure.MeasureUiState
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoEntryTest {
    @Test
    fun eachModuleRequiresCompletedImport() {
        for (paths in listOf(emptyList(), listOf("photo.jpg"))) {
            for (importing in listOf(false, true)) {
                for (reviewing in listOf(false, true)) {
                    val ready = paths.isNotEmpty() && !importing && !reviewing
                    assertEquals(ready, MeasureUiState(photoPaths = paths, importing = importing, reviewing = reviewing).canProceed)
                    assertEquals(ready, GarmentPhotoUiState(photoPaths = paths, importing = importing, reviewing = reviewing).canProceed)
                }
            }
        }
    }
}
