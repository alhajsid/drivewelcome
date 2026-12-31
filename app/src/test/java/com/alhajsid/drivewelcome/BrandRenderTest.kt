package com.alhajsid.drivewelcome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Brand-aware startup + make-your-own-render prompt (alhaj 2027-01-01). */
class BrandRenderTest {
    @Test fun detectMakeFromCarName() {
        assertEquals("Hyundai", Brands.detectMake("Hyundai Creta SX"))
        assertEquals("Nissan", Brands.detectMake("Nissan Micra XV"))
        assertEquals("Maruti Suzuki", Brands.detectMake("Maruti Suzuki Swift"))
        assertEquals("Maruti Suzuki", Brands.detectMake("Maruti Baleno"))
        assertEquals("Volkswagen", Brands.detectMake("VW Virtus"))
        assertEquals("", Brands.detectMake("My Car"))
    }

    @Test fun modelStripsMake() {
        assertEquals("Creta SX", Brands.modelOf("Hyundai Creta SX", "Hyundai"))
        assertEquals("Micra XV", Brands.modelOf("Nissan Micra XV", "Nissan"))
    }

    @Test fun brandWelcomeAndSpoken() {
        assertEquals("Welcome to Hyundai, Alhaj",
            Brands.welcomeLine("Alhaj", "Hyundai"))
        assertEquals(
            "Welcome to Hyundai, Alhaj. Your Hyundai Creta SX is ready. " +
                "Have a safe drive.",
            Brands.spokenLine("Alhaj", "Hyundai", "Creta SX"))
        assertEquals("H", Brands.emblemInitial("Hyundai"))
    }

    @Test fun renderPromptSpec() {
        val prompt = CarRenderPrompt.build("Hyundai", "Creta", "SX(O)", "Phantom Black")
        assertTrue(prompt.contains("Hyundai Creta SX(O)"))
        assertTrue(prompt.contains("Phantom Black"))
        assertTrue(prompt.contains("16:9"))
        assertTrue(prompt.contains("facing LEFT"))
        assertTrue(prompt.contains("78%"))
        assertTrue(prompt.contains("#05070A"))
        assertTrue(prompt.contains("reflective floor"))
        assertTrue(prompt.contains("Do not include"))
        assertTrue(prompt.contains("watermark"))
        assertTrue(prompt.contains("number plate"))
    }

    @Test fun singleAppProjectionKnown() {
        assertTrue("com.imotor.phoneconnect" in Apps.SINGLE_APP_PROJECTION)
    }
}
