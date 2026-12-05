package app.pocketkit.engines.utilities.units

import kotlin.math.PI

/** A unit the converter knows. Every category converts through one base unit (metre, kilogram, °C...). */
internal sealed class MeasureUnit(val id: String, val name: String, val symbol: String) {
    abstract fun toBase(value: Double): Double
    abstract fun fromBase(value: Double): Double

    /** "Meter (m)", as the site's unit dropdowns show it. */
    val label: String get() = "$name ($symbol)"
}

/** A unit that is a fixed multiple of the base unit. */
internal class FactorUnit(id: String, name: String, symbol: String, val factor: Double) : MeasureUnit(id, name, symbol) {
    override fun toBase(value: Double): Double = value * factor
    override fun fromBase(value: Double): Double = value / factor
}

/** A unit with an offset, converted by formula (the temperature scales). */
internal class FormulaUnit(
    id: String,
    name: String,
    symbol: String,
    private val toBaseFormula: (Double) -> Double,
    private val fromBaseFormula: (Double) -> Double,
) : MeasureUnit(id, name, symbol) {
    override fun toBase(value: Double): Double = toBaseFormula(value)
    override fun fromBase(value: Double): Double = fromBaseFormula(value)
}

internal class UnitCategory(val id: String, val name: String, val units: List<MeasureUnit>) {
    fun unit(id: String): MeasureUnit? = units.firstOrNull { it.id == id }
}

/** Converts [value] from one unit to another of the same category, with the site's exact arithmetic. */
internal fun convert(value: Double, from: MeasureUnit, to: MeasureUnit): Double = to.fromBase(from.toBase(value))

/** The site's eleven categories and 92 units, in its order, with its names, symbols and factors. */
internal object UnitCatalog {
    private fun unit(id: String, name: String, symbol: String, factor: Double) = FactorUnit(id, name, symbol, factor)

    val categories: List<UnitCategory> = listOf(
        UnitCategory(
            "length", "Length",
            listOf(
                unit("nm", "Nanometer", "nm", 1e-9),
                unit("um", "Micrometer", "µm", 1e-6),
                unit("mm", "Millimeter", "mm", 0.001),
                unit("cm", "Centimeter", "cm", 0.01),
                unit("m", "Meter", "m", 1.0),
                unit("km", "Kilometer", "km", 1e3),
                unit("in", "Inch", "in", 0.0254),
                unit("ft", "Foot", "ft", 0.3048),
                unit("yd", "Yard", "yd", 0.9144),
                unit("mi", "Mile", "mi", 1609.344),
                unit("nmi", "Nautical mile", "nmi", 1852.0),
                unit("pt", "Point (typographic)", "pt", 0.0254 / 72),
                unit("px", "CSS pixel (96 dpi)", "px", 0.0254 / 96),
            ),
        ),
        UnitCategory(
            "area", "Area",
            listOf(
                unit("mm2", "Square millimeter", "mm²", 1e-6),
                unit("cm2", "Square centimeter", "cm²", 1e-4),
                unit("m2", "Square meter", "m²", 1.0),
                unit("ha", "Hectare", "ha", 1e4),
                unit("km2", "Square kilometer", "km²", 1e6),
                unit("in2", "Square inch", "in²", 64516e-8),
                unit("ft2", "Square foot", "ft²", 0.09290304),
                unit("yd2", "Square yard", "yd²", 0.83612736),
                unit("ac", "Acre", "ac", 4046.8564224),
                unit("mi2", "Square mile", "mi²", 2589988.110336),
            ),
        ),
        UnitCategory(
            "volume", "Volume",
            listOf(
                unit("ml", "Milliliter", "mL", 0.001),
                unit("l", "Liter", "L", 1.0),
                unit("m3", "Cubic meter", "m³", 1e3),
                unit("tsp", "Teaspoon (US)", "tsp", 0.00492892159375),
                unit("tbsp", "Tablespoon (US)", "tbsp", 0.01478676478125),
                unit("floz", "Fluid ounce (US)", "fl oz", 0.0295735295625),
                unit("cup", "Cup (US)", "cup", 0.2365882365),
                unit("pt", "Pint (US)", "pt", 0.473176473),
                unit("qt", "Quart (US)", "qt", 0.946352946),
                unit("gal", "Gallon (US)", "gal", 3.785411784),
                unit("galuk", "Gallon (UK)", "gal (UK)", 4.54609),
                unit("in3", "Cubic inch", "in³", 0.016387064),
                unit("ft3", "Cubic foot", "ft³", 28.316846592),
            ),
        ),
        UnitCategory(
            "mass", "Mass",
            listOf(
                unit("mg", "Milligram", "mg", 1e-6),
                unit("g", "Gram", "g", 0.001),
                unit("kg", "Kilogram", "kg", 1.0),
                unit("t", "Metric ton", "t", 1e3),
                unit("oz", "Ounce", "oz", 0.028349523125),
                unit("lb", "Pound", "lb", 0.45359237),
                unit("st", "Stone", "st", 6.35029318),
                unit("ton", "Short ton (US)", "ton", 907.18474),
            ),
        ),
        UnitCategory(
            "temperature", "Temperature",
            // Base unit °C. Operation order is the site's, so results match to the last bit.
            listOf(
                FormulaUnit("c", "Celsius", "°C", { it }, { it }),
                FormulaUnit("f", "Fahrenheit", "°F", { (it - 32) * 5 / 9 }, { 9 * it / 5 + 32 }),
                FormulaUnit("k", "Kelvin", "K", { it - 273.15 }, { it + 273.15 }),
                FormulaUnit("r", "Rankine", "°R", { (it - 491.67) * 5 / 9 }, { (it + 273.15) * 9 / 5 }),
            ),
        ),
        UnitCategory(
            "speed", "Speed",
            listOf(
                unit("mps", "Meters per second", "m/s", 1.0),
                unit("kph", "Kilometers per hour", "km/h", 1 / 3.6),
                unit("mph", "Miles per hour", "mph", 0.44704),
                unit("kn", "Knot", "kn", 1852.0 / 3600),
                unit("fps", "Feet per second", "ft/s", 0.3048),
            ),
        ),
        UnitCategory(
            "time", "Time",
            listOf(
                unit("ns", "Nanosecond", "ns", 1e-9),
                unit("us", "Microsecond", "µs", 1e-6),
                unit("ms", "Millisecond", "ms", 0.001),
                unit("s", "Second", "s", 1.0),
                unit("min", "Minute", "min", 60.0),
                unit("h", "Hour", "h", 3600.0),
                unit("d", "Day", "d", 86400.0),
                unit("wk", "Week", "wk", 604800.0),
                unit("mo", "Month (avg)", "mo", 2629746.0),
                unit("yr", "Year (avg)", "yr", 31556952.0),
            ),
        ),
        UnitCategory(
            "data", "Data",
            listOf(
                unit("bit", "Bit", "bit", 1.0 / 8),
                unit("B", "Byte", "B", 1.0),
                unit("KB", "Kilobyte", "KB", 1e3),
                unit("MB", "Megabyte", "MB", 1e6),
                unit("GB", "Gigabyte", "GB", 1e9),
                unit("TB", "Terabyte", "TB", 1e12),
                unit("KiB", "Kibibyte", "KiB", 1024.0),
                unit("MiB", "Mebibyte", "MiB", 1048576.0),
                unit("GiB", "Gibibyte", "GiB", 1073741824.0),
                unit("TiB", "Tebibyte", "TiB", 1099511627776.0),
            ),
        ),
        UnitCategory(
            "pressure", "Pressure",
            listOf(
                unit("pa", "Pascal", "Pa", 1.0),
                unit("kpa", "Kilopascal", "kPa", 1e3),
                unit("bar", "Bar", "bar", 1e5),
                unit("atm", "Atmosphere", "atm", 101325.0),
                unit("psi", "Pounds per sq inch", "psi", 6894.757293168),
                unit("mmhg", "mm of mercury", "mmHg", 133.322387415),
            ),
        ),
        UnitCategory(
            "energy", "Energy",
            listOf(
                unit("j", "Joule", "J", 1.0),
                unit("kj", "Kilojoule", "kJ", 1e3),
                unit("cal", "Calorie", "cal", 4.184),
                unit("kcal", "Kilocalorie", "kcal", 4184.0),
                unit("wh", "Watt-hour", "Wh", 3600.0),
                unit("kwh", "Kilowatt-hour", "kWh", 36e5),
                unit("btu", "BTU", "BTU", 1055.05585262),
            ),
        ),
        UnitCategory(
            "angle", "Angle",
            listOf(
                unit("deg", "Degree", "°", PI / 180),
                unit("rad", "Radian", "rad", 1.0),
                unit("grad", "Gradian", "grad", PI / 200),
                unit("turn", "Turn", "turn", 2 * PI),
                unit("arcmin", "Arcminute", "′", PI / 10800),
                unit("arcsec", "Arcsecond", "″", PI / 648e3),
            ),
        ),
    )

    fun category(id: String): UnitCategory? = categories.firstOrNull { it.id == id }
}
