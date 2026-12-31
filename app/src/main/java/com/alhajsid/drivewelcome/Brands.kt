package com.alhajsid.drivewelcome

/**
 * Brand-aware startup (alhaj 2027-01-01): DriveWelcome is open for
 * everyone, so a Hyundai Creta owner should be greeted like one —
 * "Welcome to Hyundai, <name>" with a brand emblem at startup, not
 * a generic launcher greeting. We ship NO trademark logo artwork:
 * the emblem is the make's initial in our own ring, the wordmark is
 * plain typography, and users can upload their own logo image.
 */
object Brands {
    val MAKES = listOf(
        "Hyundai", "Kia", "Nissan", "Honda", "Toyota", "Maruti Suzuki",
        "Tata", "Mahindra", "MG", "Skoda", "Volkswagen", "Ford",
        "Renault", "Jeep", "BMW", "Mercedes-Benz", "Audi", "Tesla",
    )

    /** Detect make from a free-text car name ("Hyundai Creta SX"). */
    fun detectMake(carName: String): String {
        val name = carName.trim()
        if (name.isBlank()) return ""
        // Longest first so "Maruti Suzuki" beats "Maruti".
        for (make in MAKES.sortedByDescending { it.length }) {
            if (name.startsWith(make, ignoreCase = true)) return make
        }
        if (name.startsWith("Maruti", ignoreCase = true)) return "Maruti Suzuki"
        if (name.startsWith("VW", ignoreCase = true)) return "Volkswagen"
        if (name.startsWith("Merc", ignoreCase = true)) return "Mercedes-Benz"
        return ""
    }

    /** Model part of a car name once the make is stripped. */
    fun modelOf(carName: String, make: String): String {
        val name = carName.trim()
        if (make.isBlank()) return name
        return if (name.startsWith(make, ignoreCase = true))
            name.substring(make.length).trim() else name
    }

    fun emblemInitial(make: String): String =
        make.trim().firstOrNull()?.uppercase() ?: "D"

    /** Splash headline: "Welcome to Hyundai, Alhaj". */
    fun welcomeLine(ownerName: String, make: String): String = when {
        make.isNotBlank() && ownerName.isNotBlank() -> "Welcome to $make, $ownerName"
        make.isNotBlank() -> "Welcome to $make"
        else -> Greeting.greetingLine(ownerName)
    }

    /** Spoken greeting: brand + model + owner. */
    fun spokenLine(ownerName: String, make: String, model: String): String {
        if (make.isBlank()) return Greeting.spokenLine(ownerName, model)
        val welcome = if (ownerName.isNotBlank())
            "Welcome to $make, $ownerName." else "Welcome to $make."
        val car = listOf(make, model).filter { it.isNotBlank() }.joinToString(" ")
        return "$welcome Your $car is ready. Have a safe drive."
    }
}

/**
 * "Make your own car render" prompt (alhaj 2027-01-01): we cannot
 * bundle every car, so the app generates a precise prompt the user
 * pastes into Gemini / any AI image tool, then uploads the result.
 * The framing spec matches CarView's plate mask exactly, so the
 * generated image drops into home/greeting with no seams.
 */
object CarRenderPrompt {
    fun build(make: String, model: String, variant: String, colour: String): String {
        val car = listOf(make, model, variant)
            .map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString(" ").ifBlank { "my car" }
        val paint = colour.trim().ifBlank { "silver" }
        return """
            Photorealistic studio render of a $car in $paint, exact factory
            design, wheels, lights and proportions for that model and variant.
            Composition (follow exactly): 16:9 landscape image, 1920x1080 or
            larger; pure side profile, car facing LEFT, camera at door-handle
            height, no perspective angle, no three-quarter view. Car centred
            horizontally, occupying about 78% of the image width; roofline at
            about 26% of image height, tyre contact patch at about 80% of
            image height, generous dark space above and below; whole car
            inside the frame, nothing cropped at nose or tail.
            Studio and light: near-black background (#05070A), seamless
            studio backdrop, dark reflective floor with a soft mirror
            reflection of the car, one soft key light from above, gentle rim
            light along the roof, very subtle teal glow at the floor horizon
            behind the car. Clean premium automotive advertising look.
            Do not include: any text, letters, numbers, logo, badge close-up,
            watermark, number plate, people, other cars, buildings, trees,
            road, sky, or daytime scenery. No cartoon or illustration style.
        """.trimIndent()
    }

    /** Human colour name for a stored paint colour. */
    fun colourName(color: Int): String =
        Themes.CAR_COLORS.firstOrNull { it.first == color }?.second ?: "Silver"
}
