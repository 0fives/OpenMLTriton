package au.openmltriton.core

/**
 * Starting intervals, each naming where it came from. Neither source is Mitsubishi Australia's schedule for
 * the 2007 ML petrol:
 *  - L200 chart: Mitsubishi periodic inspection manual 4352KA_09_003 (L200 KA series, diesel-oriented).
 *  - Petrol chart: a 2013 third-party Mitsubishi maintenance chart with petrol and diesel columns.
 * The owner edits them to match the service book.
 */
object DefaultService {
    private const val L200 = "Source: L200 KA periodic maintenance manual (4352KA)"
    private const val PETROL = "Source: third-party Mitsubishi petrol chart (2013) - confirm in your service book"
    private const val APP = "Source: app suggestion - confirm in your service book"

    private fun item(name: String, km: Int?, months: Int?, search: String, vararg checks: String) =
        Maintenance.Item(name, km, months, null, null, checks.joinToString("\n"), search)

    val items = listOf(
        item("Engine oil & filter", 15000, 12, "engine oil", "Replace engine oil and oil filter",
            "Hard use (dust, towing, short trips, rough roads): every 7,500 km or 6 months", PETROL),
        item("General under-bonnet check", 20000, 12, "drive belt", "Drive belts: cracks, wear and tension",
            "Radiator hoses and coolant level", "Brake and clutch fluid level", "Battery condition", L200),
        item("Tyres", 10000, 6, "tyre", "Pressures including spare", "Tread depth and uneven wear", "Rotate tyres", "Wheel nut tightness", APP),
        item("Brakes", 20000, 12, "brake pad", "Front pads and discs (hard use: 10,000 km)", "Rear linings and drums (every 40,000 km)",
            "Brake hoses and pipes for leaks", "Pedal free play and park brake travel", L200),
        item("Steering, suspension & drive line", 20000, 12, "ball joint", "Suspension for damage and looseness",
            "Ball joints, steering linkage and boots", "Grease the propeller shaft", "Gearbox, transfer and diff for oil leaks", L200),
        item("Air filter", 30000, 24, "air cleaner", "Replace the element", "Inspect more often in dust", PETROL),
        item("Spark plugs", 30000, 24, "spark plug", "Replace standard plugs (iridium: 60,000 km)", "Check high-tension leads", PETROL),
        item("Brake & clutch fluid", 30000, 24, "brake fluid", "Replace fluid and bleed", PETROL),
        item("Fuel filter", 60000, 48, "fuel filter", "Replace the external filter", "Check fuel hoses and pipes", PETROL),
        item("Coolant", 60000, 48, "coolant", "Replace coolant", "Check hoses, cap and water pump", PETROL),
        item("Wheel bearings", 60000, 36, "wheel bearing", "Check front and rear wheel bearings for play", L200),
        item("Differential oil", 80000, 48, "differential oil", "Replace front and rear differential oil",
            "Hard use: 40,000 km (LSD: 60,000, or 20,000 in hard use)", L200),
        item("Gearbox & transfer oil", 100000, null, "gear oil", "Replace manual gearbox and transfer oil", "Hard use: every 40,000 km", L200),
        item("Timing belts", 90000, 72, "timing belt", "Replace timing belt and balancer shaft belt", "Check tensioners and water pump",
            "A missed belt can destroy the engine", PETROL),
    )
}
