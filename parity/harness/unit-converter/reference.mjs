// Reference logic for the `unit-converter` implementation, copied from the local Jellykit mirror.
// PRIVATE: extracted from an unlicensed site; never publish or upload this file.
//
// Sources (logic kept byte-for-byte, only names made readable; UI and icons left out):
//   readable/chunks/3--dhe23_-jdn.js, module 330091  (unit tables `u`, factory `m`, convert `p`,
//                                                      formatter `x`, component state + derivations)
//   readable/chunks/3--dhe23_-jdn.js, module 354167  (`presetString`)
//   readable/chunks/1df2bk56bfhqj.js, `ad` factory     (the seven preset tools)

// ---- module 330091: `m` and `u` ----
const unit = (e, t, a, i) => ({ id: e, name: t, symbol: a, factor: i });
export const CATEGORIES = [
  {
    id: "length",
    name: "Length",
    units: [
      unit("nm", "Nanometer", "nm", 1e-9),
      unit("um", "Micrometer", "µm", 1e-6),
      unit("mm", "Millimeter", "mm", 0.001),
      unit("cm", "Centimeter", "cm", 0.01),
      unit("m", "Meter", "m", 1),
      unit("km", "Kilometer", "km", 1e3),
      unit("in", "Inch", "in", 0.0254),
      unit("ft", "Foot", "ft", 0.3048),
      unit("yd", "Yard", "yd", 0.9144),
      unit("mi", "Mile", "mi", 1609.344),
      unit("nmi", "Nautical mile", "nmi", 1852),
      unit("pt", "Point (typographic)", "pt", 0.0254 / 72),
      unit("px", "CSS pixel (96 dpi)", "px", 0.0254 / 96),
    ],
  },
  {
    id: "area",
    name: "Area",
    units: [
      unit("mm2", "Square millimeter", "mm²", 1e-6),
      unit("cm2", "Square centimeter", "cm²", 1e-4),
      unit("m2", "Square meter", "m²", 1),
      unit("ha", "Hectare", "ha", 1e4),
      unit("km2", "Square kilometer", "km²", 1e6),
      unit("in2", "Square inch", "in²", 64516e-8),
      unit("ft2", "Square foot", "ft²", 0.09290304),
      unit("yd2", "Square yard", "yd²", 0.83612736),
      unit("ac", "Acre", "ac", 4046.8564224),
      unit("mi2", "Square mile", "mi²", 2589988.110336),
    ],
  },
  {
    id: "volume",
    name: "Volume",
    units: [
      unit("ml", "Milliliter", "mL", 0.001),
      unit("l", "Liter", "L", 1),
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
    ],
  },
  {
    id: "mass",
    name: "Mass",
    units: [
      unit("mg", "Milligram", "mg", 1e-6),
      unit("g", "Gram", "g", 0.001),
      unit("kg", "Kilogram", "kg", 1),
      unit("t", "Metric ton", "t", 1e3),
      unit("oz", "Ounce", "oz", 0.028349523125),
      unit("lb", "Pound", "lb", 0.45359237),
      unit("st", "Stone", "st", 6.35029318),
      unit("ton", "Short ton (US)", "ton", 907.18474),
    ],
  },
  {
    id: "temperature",
    name: "Temperature",
    units: [
      { id: "c", name: "Celsius", symbol: "°C", toBase: (e) => e, fromBase: (e) => e },
      {
        id: "f",
        name: "Fahrenheit",
        symbol: "°F",
        toBase: (e) => ((e - 32) * 5) / 9,
        fromBase: (e) => (9 * e) / 5 + 32,
      },
      { id: "k", name: "Kelvin", symbol: "K", toBase: (e) => e - 273.15, fromBase: (e) => e + 273.15 },
      {
        id: "r",
        name: "Rankine",
        symbol: "°R",
        toBase: (e) => ((e - 491.67) * 5) / 9,
        fromBase: (e) => ((e + 273.15) * 9) / 5,
      },
    ],
  },
  {
    id: "speed",
    name: "Speed",
    units: [
      unit("mps", "Meters per second", "m/s", 1),
      unit("kph", "Kilometers per hour", "km/h", 1 / 3.6),
      unit("mph", "Miles per hour", "mph", 0.44704),
      unit("kn", "Knot", "kn", 1852 / 3600),
      unit("fps", "Feet per second", "ft/s", 0.3048),
    ],
  },
  {
    id: "time",
    name: "Time",
    units: [
      unit("ns", "Nanosecond", "ns", 1e-9),
      unit("us", "Microsecond", "µs", 1e-6),
      unit("ms", "Millisecond", "ms", 0.001),
      unit("s", "Second", "s", 1),
      unit("min", "Minute", "min", 60),
      unit("h", "Hour", "h", 3600),
      unit("d", "Day", "d", 86400),
      unit("wk", "Week", "wk", 604800),
      unit("mo", "Month (avg)", "mo", 2629746),
      unit("yr", "Year (avg)", "yr", 0x1e18558),
    ],
  },
  {
    id: "data",
    name: "Data",
    units: [
      unit("bit", "Bit", "bit", 1 / 8),
      unit("B", "Byte", "B", 1),
      unit("KB", "Kilobyte", "KB", 1e3),
      unit("MB", "Megabyte", "MB", 1e6),
      unit("GB", "Gigabyte", "GB", 1e9),
      unit("TB", "Terabyte", "TB", 1e12),
      unit("KiB", "Kibibyte", "KiB", 1024),
      unit("MiB", "Mebibyte", "MiB", 1048576),
      unit("GiB", "Gibibyte", "GiB", 0x40000000),
      unit("TiB", "Tebibyte", "TiB", 0x10000000000),
    ],
  },
  {
    id: "pressure",
    name: "Pressure",
    units: [
      unit("pa", "Pascal", "Pa", 1),
      unit("kpa", "Kilopascal", "kPa", 1e3),
      unit("bar", "Bar", "bar", 1e5),
      unit("atm", "Atmosphere", "atm", 101325),
      unit("psi", "Pounds per sq inch", "psi", 6894.757293168),
      unit("mmhg", "mm of mercury", "mmHg", 133.322387415),
    ],
  },
  {
    id: "energy",
    name: "Energy",
    units: [
      unit("j", "Joule", "J", 1),
      unit("kj", "Kilojoule", "kJ", 1e3),
      unit("cal", "Calorie", "cal", 4.184),
      unit("kcal", "Kilocalorie", "kcal", 4184),
      unit("wh", "Watt-hour", "Wh", 3600),
      unit("kwh", "Kilowatt-hour", "kWh", 36e5),
      unit("btu", "BTU", "BTU", 1055.05585262),
    ],
  },
  {
    id: "angle",
    name: "Angle",
    units: [
      unit("deg", "Degree", "°", Math.PI / 180),
      unit("rad", "Radian", "rad", 1),
      unit("grad", "Gradian", "grad", Math.PI / 200),
      unit("turn", "Turn", "turn", 2 * Math.PI),
      unit("arcmin", "Arcminute", "′", Math.PI / 10800),
      unit("arcsec", "Arcsecond", "″", Math.PI / 648e3),
    ],
  },
];

// ---- module 330091: `p` ----
export function convert(e, t, a) {
  let i = t.toBase ? t.toBase(e) : e * t.factor;
  return a.fromBase ? a.fromBase(i) : i / a.factor;
}

// ---- module 330091: `x` ----
export function formatNumber(e, t = 10) {
  if (!Number.isFinite(e)) return "-";
  if (0 === e) return "0";
  let a = Math.abs(e);
  return a >= 1e15 || a < 1e-9
    ? e.toExponential(6).replace(/\.?0+e/, "e")
    : Number(e.toPrecision(t)).toLocaleString(void 0, { maximumFractionDigits: 12 });
}

// ---- module 354167: `presetString` ----
export function presetString(e, t, a) {
  let i = e?.[t];
  if ("string" == typeof i) return !a || a.includes(i) ? i : void 0;
}

// ---- module 330091: the component's useState initialisers ----
// [h, b] = category, [v, g] = from unit, [y, k] = to unit, [j, N] = value text.
export function initialState(preset) {
  const u = CATEGORIES;
  let m = u.find((t) => t.id === presetString(preset, "category")) ?? u[0];
  return {
    category: m.id,
    from: "length" === m.id ? "m" : m.units[0].id,
    to: "length" === m.id ? "ft" : (m.units[1]?.id ?? m.units[0].id),
    value: "1",
  };
}

// ---- module 330091: the category tab's onClick ----
export function selectCategory(state, t) {
  const u = CATEGORIES;
  let a = u.find((e) => e.id === t);
  return { ...state, category: t, from: a.units[0].id, to: a.units[1]?.id ?? a.units[0].id };
}

// ---- module 330091: the swap button's onClick: (g(C.id), k(w.id)) ----
export function swapUnits(state) {
  const { from: w, to: C } = resolveUnits(state);
  return { ...state, from: C.id, to: w.id };
}

function resolveUnits({ category: h, from: v, to: y }) {
  const u = CATEGORIES;
  let f = u.find((e) => e.id === h),
    w = f.units.find((e) => e.id === v) ?? f.units[0],
    C = f.units.find((e) => e.id === y) ?? f.units[1] ?? f.units[0];
  return { f, w, C };
}

// ---- module 330091: everything the component renders from its state ----
export function deriveView({ category: h, from: v, to: y, value: j }) {
  const u = CATEGORIES;
  const p = convert;
  const x = formatNumber;
  let f = u.find((e) => e.id === h),
    w = f.units.find((e) => e.id === v) ?? f.units[0],
    C = f.units.find((e) => e.id === y) ?? f.units[1] ?? f.units[0],
    B = Number(j.replace(/,/g, "")),
    S = "" !== j.trim() && Number.isFinite(B),
    M = S ? p(B, w, C) : NaN;
  return {
    parsed: B,
    valid: S,
    from: w.id,
    to: C.id,
    // useToolStatus(...)
    status: S ? `${x(B)} ${w.symbol} = ${x(M)} ${C.symbol}` : { text: "Enter a number", tone: "error" },
    // the result box and its copy button
    result: S ? x(M) : "-",
    resultCopy: S ? String(Number(M.toPrecision(12))) : "",
    // the "every unit" list
    heading: S ? `${x(B)} ${w.symbol} in every ${f.name.toLowerCase()} unit` : "All units",
    rows: f.units.map((e) => {
      let a = S ? p(B, w, e) : NaN;
      return {
        id: e.id,
        name: e.name,
        value: S ? x(a) : "-",
        symbol: e.symbol,
        current: e.id === w.id,
        copy: S ? String(Number(a.toPrecision(12))) : "",
      };
    }),
    note: "data" === f.id ? "KB/MB/GB are decimal (1000); KiB/MiB/GiB are binary (1024)." : null,
  };
}

// ---- 1df2bk56bfhqj.js: the `ad` factory (icon dropped) and the tools built with it ----
const ad = (e, t, a, o, i) => ({
  id: e,
  name: t,
  description: `Convert ${t.replace(" Converter", "").toLowerCase()} units instantly`,
  category: "utilities",
  icon: o,
  impl: "unit-converter",
  preset: { category: a },
  keywords: [...i, "convert", "units"],
});

export const TOOLS = [
  {
    id: "unit-converter",
    name: "Unit Converter",
    description: "Length, mass, temperature, data, speed and more",
    category: "utilities",
    impl: "unit-converter",
    keywords: ["unit", "convert", "metric", "imperial", "conversion"],
  },
  ad("length-converter", "Length Converter", "length", null, ["length", "meters", "feet", "inches", "miles", "km"]),
  ad("weight-converter", "Weight Converter", "mass", null, ["weight", "mass", "kg", "pounds", "ounces", "grams"]),
  ad("temperature-converter", "Temperature Converter", "temperature", null, [
    "temperature",
    "celsius",
    "fahrenheit",
    "kelvin",
  ]),
  ad("speed-converter", "Speed Converter", "speed", null, ["speed", "mph", "km/h", "knots", "m/s"]),
  ad("area-converter", "Area Converter", "area", null, ["area", "square meters", "acres", "hectares", "sq ft"]),
  ad("volume-converter", "Volume Converter", "volume", null, ["volume", "liters", "gallons", "cups", "ml"]),
  ad("bytes-converter", "Bytes Converter", "data", null, [
    "bytes",
    "kb",
    "mb",
    "gb",
    "tb",
    "kib",
    "mib",
    "data size",
  ]),
];
