package com.glowroutine.app.data.local

import com.glowroutine.app.data.model.ChoiceOption
import com.glowroutine.app.data.model.ProductArtType
import com.glowroutine.app.data.model.RoutineSlot
import com.glowroutine.app.data.model.RoutineStepDef
import com.glowroutine.app.data.model.ShelfProduct

object RoutineCatalogue {

    const val STEP_AM_CLEANSE = "am_cleanse"
    const val STEP_AM_ESSENCE = "am_essence"
    const val STEP_AM_CREAM = "am_cream"
    const val STEP_AM_SPF = "am_spf"

    const val STEP_MIDDAY_SPF = "midday_spf"

    const val STEP_PM_CLEANSE = "pm_cleanse"
    const val STEP_PM_ESSENCE = "pm_essence"
    const val STEP_PM_CREAM = "pm_cream"

    fun stepsForSlot(slot: RoutineSlot): List<RoutineStepDef> {
        return when (slot) {
            RoutineSlot.MORNING -> listOf(
                RoutineStepDef(
                    id = STEP_AM_CLEANSE,
                    slot = RoutineSlot.MORNING,
                    stepNumber = 1,
                    stepTitle = "1. Rinse / Cleanser",
                    productName = "Lukewarm Water Rinse",
                    brandName = "AM Default",
                    artType = ProductArtType.WATER_RINSE,
                    helperTip = "Use plain lukewarm water to preserve overnight lipids (switch to Bioderma after gym).",
                    choices = listOf(
                        ChoiceOption(
                            id = "am_water",
                            productName = "Lukewarm Water Rinse",
                            brandName = "Barrier-safe AM default",
                            artType = ProductArtType.WATER_RINSE,
                        ),
                        ChoiceOption(
                            id = "am_bioderma",
                            productName = "Sensibio Gel Moussant",
                            brandName = "Bioderma (Post-Gym)",
                            artType = ProductArtType.BIODERMA_CLEANSER,
                        ),
                    ),
                    defaultChoiceId = "am_water",
                ),
                RoutineStepDef(
                    id = STEP_AM_ESSENCE,
                    slot = RoutineSlot.MORNING,
                    stepNumber = 2,
                    stepTitle = "2. Glow Essence",
                    productName = "Galactomyces 95 Essence",
                    brandName = "COSRX",
                    artType = ProductArtType.COSRX_ESSENCE,
                    helperTip = "1–2 pumps pressed onto lightly damp skin; wait 60 sec.",
                ),
                RoutineStepDef(
                    id = STEP_AM_CREAM,
                    slot = RoutineSlot.MORNING,
                    stepNumber = 3,
                    stepTitle = "3. Barrier Cream",
                    productName = "Moisturising Cream",
                    brandName = "CeraVe",
                    artType = ProductArtType.ILLIYOON_CREAM,
                    helperTip = "Small pea-sized dot; scoop with a clean spatula and wait 3–5 min before SPF.",
                ),
                RoutineStepDef(
                    id = STEP_AM_SPF,
                    slot = RoutineSlot.MORNING,
                    stepNumber = 4,
                    stepTitle = "4. Sun protection",
                    productName = "SPF 50 Multi-Vitamin",
                    brandName = "Minimalist",
                    artType = ProductArtType.MINIMALIST_SPF,
                    helperTip = "2-finger dose; pat & press gently over set CeraVe.",
                ),
            )

            RoutineSlot.MIDDAY -> listOf(
                RoutineStepDef(
                    id = STEP_MIDDAY_SPF,
                    slot = RoutineSlot.MIDDAY,
                    stepNumber = 1,
                    stepTitle = "1. Sun Reapplication",
                    productName = "SPF 50 Multi-Vitamin",
                    brandName = "Minimalist",
                    artType = ProductArtType.MINIMALIST_SPF,
                    helperTip = "Blot shine lightly with tissue, then pat 1.5–2 fingers of SPF.",
                )
            )

            RoutineSlot.EVENING -> listOf(
                RoutineStepDef(
                    id = STEP_PM_CLEANSE,
                    slot = RoutineSlot.EVENING,
                    stepNumber = 1,
                    stepTitle = "1. Cleanser",
                    productName = "Sensibio Gel Moussant",
                    brandName = "Bioderma",
                    artType = ProductArtType.BIODERMA_CLEANSER,
                    helperTip = "Massage 30–45 sec to remove SPF; rinse with lukewarm water.",
                ),
                RoutineStepDef(
                    id = STEP_PM_ESSENCE,
                    slot = RoutineSlot.EVENING,
                    stepNumber = 2,
                    stepTitle = "2. Glow Essence",
                    productName = "Galactomyces 95 Essence",
                    brandName = "COSRX",
                    artType = ProductArtType.COSRX_ESSENCE,
                    helperTip = "1–2 pumps pressed onto damp skin; wait 60 sec.",
                ),
                RoutineStepDef(
                    id = STEP_PM_CREAM,
                    slot = RoutineSlot.EVENING,
                    stepNumber = 3,
                    stepTitle = "3. Barrier Seal",
                    productName = "Moisturising Cream",
                    brandName = "CeraVe",
                    artType = ProductArtType.ILLIYOON_CREAM,
                    helperTip = "Almond-sized layer scooped with a clean spatula to lock in hydration overnight.",
                ),
            )
        }
    }

    val shelfProducts: List<ShelfProduct> = listOf(
        ShelfProduct(
            name = "Sensibio Gel Moussant",
            brand = "Bioderma",
            packSize = "500 ml pump",
            estimatedDays = 330,
            monthlyCostInr = "Rs. 135 – 165/mo",
            role = "PM hard-water soap-free cleanser",
            artType = ProductArtType.BIODERMA_CLEANSER,
        ),
        ShelfProduct(
            name = "Galactomyces 95 Tone Balancing Essence",
            brand = "COSRX",
            packSize = "100 ml",
            estimatedDays = 100,
            monthlyCostInr = "Rs. 360 – 435/mo",
            role = "2× daily Korean glass-skin ferment",
            artType = ProductArtType.COSRX_ESSENCE,
        ),
        ShelfProduct(
            name = "Moisturising Cream",
            brand = "CeraVe",
            packSize = "454 g tub",
            estimatedDays = 450,
            monthlyCostInr = "Rs. 110 – 120/mo",
            role = "2× daily 3-ceramide matte-satin barrier seal",
            artType = ProductArtType.ILLIYOON_CREAM,
        ),
        ShelfProduct(
            name = "SPF 50 Multi-Vitamin Sunscreen",
            brand = "Minimalist",
            packSize = "100 g tube",
            estimatedDays = 50,
            monthlyCostInr = "Rs. 390 – 480/mo",
            role = "2× daily broad-spectrum UV shield",
            artType = ProductArtType.MINIMALIST_SPF,
        ),
    )
}
