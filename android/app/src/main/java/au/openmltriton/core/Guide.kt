package au.openmltriton.core

/**
 * General first checks for a fault code, written for this app. NOT from the workshop manual:
 * the app shows the owner's manual pages alongside these.
 */
object Guide {
    private val common = "Note the code and when it happens, then check the related wiring and plugs for damage, corrosion or looseness."

    private val ranges: List<Pair<IntRange, List<String>>> = listOf(
        100..104 to listOf("Check the air filter and intake pipe for splits or loose clamps.", "Check the air flow sensor plug and wiring."),
        105..109 to listOf("Check the pressure sensor's plug and any vacuum hose for splits."),
        110..114 to listOf("Check the intake air temperature sensor plug and wiring.", "With a cold engine, its reading should be close to outside temperature."),
        115..119 to listOf("Check coolant level (cold engine only).", "Check the coolant temperature sensor plug.", "With a cold engine, coolant reading should be close to outside temperature."),
        120..124 to listOf("Check the throttle position sensor plug.", "Watch throttle on the Drive screen: it should rise smoothly from idle to full."),
        125..128 to listOf("The engine may not be warming up: check the thermostat and coolant level."),
        130..167 to listOf("Check for exhaust leaks ahead of the oxygen sensor.", "Check the oxygen sensor wiring is not melted or rubbing.", "A warm sensor reading should keep moving."),
        170..175 to listOf("Check for vacuum or intake leaks, and exhaust leaks.", "Check the air filter, fuel filter and fuel pressure.", "Watch fuel trims on the Drive screen: beyond about ±10% points to a real fault."),
        200..272 to listOf("Check the injector plug and wiring for the cylinder named.", "Do not unplug components with the ignition on."),
        300..314 to listOf("A flashing engine light means stop driving hard: misfire can damage the catalytic converter.", "Check spark plugs, ignition leads and coil.", "Check for vacuum leaks and fuel delivery."),
        325..328 to listOf("Check the knock sensor wiring and plug."),
        335..344 to listOf("Check the crank or cam sensor plug and wiring.", "Check for oil contamination around the sensor."),
        350..354 to listOf("Check ignition coil plugs, leads and spark plugs."),
        400..406 to listOf("Check EGR valve wiring and hoses; carbon build-up can make the valve stick."),
        420..434 to listOf("Fix any misfire or oxygen sensor fault first.", "Check for exhaust leaks."),
        440..457 to listOf("Check the fuel cap seal and that the cap clicks closed.", "Check fuel vapour hoses."),
        480..485 to listOf("Check the cooling fan, its fuse and relay. Watch coolant temperature."),
        500..503 to listOf("Check the speed sensor plug and wiring."),
        505..511 to listOf("Check for intake leaks and a dirty throttle body or idle control valve."),
        560..563 to listOf("Check battery condition, terminals and earth straps.", "Check alternator charging: voltage on the Drive screen should be about 13.5 to 14.5 V running."),
    )

    private val engineWords = listOf("engine", "spark plug", "timing belt", "fuel", "air cleaner", "coolant", "drive belt", "injector", "ignition")

    /** Engine fault codes and engine jobs must not be answered from a diesel manual: this ute is petrol. */
    fun aboutEngine(topic: String, search: String): Boolean {
        if (topic.uppercase().matches(Regex("P[0-9A-F]{4}"))) return true
        val text = "$topic $search".lowercase()
        return engineWords.any { it in text }
    }

    fun checks(code: String): List<String> {
        val c = code.uppercase()
        val number = if (c.length == 5 && c.startsWith("P0")) c.substring(2).toIntOrNull() else null
        val specific = number?.let { n -> ranges.firstOrNull { n in it.first }?.second }
        return (specific ?: emptyList()) + common
    }
}
