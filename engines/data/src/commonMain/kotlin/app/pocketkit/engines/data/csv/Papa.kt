package app.pocketkit.engines.data.csv

/**
 * The parts of PapaParse 5 the site uses, with the same results on every input, malformed ones
 * included: line-ending and delimiter detection, the quoted-field parser, greedy skipping of blank
 * rows, and `unparse` for export.
 */
internal object Papa {
    const val BOM = '﻿'
    private const val QUOTE = '"'
    private val badDelimiters = listOf('\r', '\n', '"', BOM)

    /** A parsed row and the messages of the parse errors raised while reading it. */
    class Row(val fields: MutableList<String>, val errors: List<String>)

    class Result(val rows: List<Row>, val delimiter: String)

    /**
     * `Papa.parse(text, { delimiter: "", delimitersToGuess, skipEmptyLines: "greedy", step })`:
     * the rows handed to `step`, in order, with the errors that came with each.
     */
    fun parse(text: String, delimitersToGuess: List<String>): Result {
        val input = if (text.isNotEmpty() && text[0] == BOM) text.substring(1) else text
        if (input.isEmpty()) return Result(emptyList(), ",")
        val newline = guessLineEndings(input)
        val guessed = guessDelimiter(input, newline, delimitersToGuess)
        val delimiter = guessed ?: ","
        var undetectable = guessed == null
        val rows = ArrayList<Row>()
        Parser(delimiter, newline, preview = 0).parse(input) { fields, errors ->
            var allErrors = errors
            if (undetectable) {
                allErrors = errors + "Unable to auto-detect delimiting character; defaulted to ','"
                undetectable = false
            }
            if (!isGreedyEmpty(fields)) rows.add(Row(fields, allErrors))
            true
        }
        return Result(rows, delimiter)
    }

    private fun isGreedyEmpty(fields: List<String>): Boolean = JsText.trim(fields.joinToString("")).isEmpty()

    /** `ParserHandle.guessLineEndings`. */
    fun guessLineEndings(text: String): String {
        var s = if (text.length > 1_048_576) text.substring(0, 1_048_576) else text
        s = removeQuotedSections(s)
        val byCr = s.split('\r')
        val byLf = s.split('\n')
        val lfFirst = byLf.size > 1 && byLf[0].length < byCr[0].length
        if (byCr.size == 1 || lfFirst) return "\n"
        var startsWithLf = 0
        for (part in byCr) if (part.isNotEmpty() && part[0] == '\n') startsWithLf++
        return if (startsWithLf >= byCr.size / 2.0) "\r\n" else "\r"
    }

    /** `s.replace(/"([^]*?)"/gm, "")`. */
    private fun removeQuotedSections(s: String): String {
        if (QUOTE !in s) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val open = s.indexOf(QUOTE, i)
            if (open < 0) break
            val close = s.indexOf(QUOTE, open + 1)
            if (close < 0) break
            sb.append(s, i, open)
            i = close + 1
        }
        sb.append(s, i, s.length)
        return sb.toString()
    }

    /** The delimiter guess: the most consistent field count over the first 10 rows, with more than 1.99 fields. */
    private fun guessDelimiter(input: String, newline: String, candidates: List<String>): String? {
        var bestDelimiter: String? = null
        var bestDelta: Int? = null
        var bestAvg = 0.0
        for (delimiter in candidates) {
            val rows = ArrayList<List<String>>()
            Parser(delimiter, newline, preview = 10).parse(input) { fields, _ ->
                rows.add(fields)
                true
            }
            var delta = 0
            var avg = 0.0
            var emptyLines = 0
            var previous: Int? = null
            for (row in rows) {
                if (isGreedyEmpty(row)) {
                    emptyLines++
                } else {
                    val count = row.size
                    avg += count
                    if (previous == null) {
                        previous = count
                    } else if (count > 0) {
                        delta += kotlin.math.abs(count - previous)
                        previous = count
                    }
                }
            }
            if (rows.isNotEmpty()) avg /= (rows.size - emptyLines)
            if (avg > 1.99 && (bestDelta == null || delta < bestDelta || (delta == bestDelta && bestAvg < avg))) {
                bestDelta = delta
                bestDelimiter = delimiter
                bestAvg = avg
            }
        }
        return bestDelimiter
    }

    /**
     * PapaParse's `Parser`. [onRow] gets each completed row and the errors raised since the
     * previous row; returning false stops parsing.
     */
    private class Parser(delimiter: String, newline: String, private val preview: Int) {
        private val delim: String = if (delimiter.isEmpty() || badDelimiters.any { delimiter == it.toString() }) "," else delimiter
        private val newline: String = if (newline == "\n" || newline == "\r" || newline == "\r\n") newline else "\n"

        fun parse(input: String, onRow: (MutableList<String>, List<String>) -> Boolean) {
            val inputLen = input.length
            val delimLen = delim.length
            val newlineLen = newline.length
            var emitted = 0
            var errors = ArrayList<String>()

            fun emit(row: MutableList<String>): Boolean {
                emitted++
                val e = errors
                errors = ArrayList()
                return onRow(row, e)
            }

            if (input.isEmpty()) return
            if (input.indexOf(QUOTE) == -1) {
                // Fast mode: no quotes anywhere.
                val lines = input.split(newline)
                for ((i, line) in lines.withIndex()) {
                    if (!emit(line.split(delim).toMutableList())) return
                    if (preview > 0 && i + 1 >= preview) return
                }
                return
            }

            var cursor = 0
            var row = ArrayList<String>()
            var nextDelim = input.indexOf(delim, cursor)
            var nextNewline = input.indexOf(newline, cursor)
            var quoteSearch: Int

            fun unescape(s: String) = s.replace("\"\"", "\"")

            fun extraSpaces(index: Int, quoteAt: Int): Int {
                if (index == -1) return 0
                val between = input.substring(quoteAt + 1, maxOf(quoteAt + 1, index).coerceAtMost(inputLen))
                return if (between.isNotEmpty() && JsText.trim(between).isEmpty()) between.length else 0
            }

            fun substr(start: Int, length: Int): String {
                val s = start.coerceIn(0, inputLen)
                return input.substring(s, (s + length).coerceAtMost(inputLen))
            }

            fun saveRow(newCursor: Int): Boolean {
                cursor = newCursor
                val done = row
                row = ArrayList()
                nextNewline = input.indexOf(newline, cursor)
                return emit(done)
            }

            fun finish(value: String?) {
                row.add(value ?: input.substring(cursor))
                cursor = inputLen
                emit(row)
            }

            while (true) {
                if (cursor < inputLen && input[cursor] == QUOTE) {
                    quoteSearch = cursor
                    cursor++
                    while (true) {
                        quoteSearch = input.indexOf(QUOTE, quoteSearch + 1)
                        if (quoteSearch == -1) {
                            errors.add("Quoted field unterminated")
                            finish(null)
                            return
                        }
                        if (quoteSearch == inputLen - 1) {
                            finish(unescape(input.substring(cursor, quoteSearch)))
                            return
                        }
                        if (input[quoteSearch + 1] == QUOTE) {
                            quoteSearch++
                            continue
                        }
                        if (nextDelim != -1 && nextDelim < quoteSearch + 1) nextDelim = input.indexOf(delim, quoteSearch + 1)
                        if (nextNewline != -1 && nextNewline < quoteSearch + 1) nextNewline = input.indexOf(newline, quoteSearch + 1)
                        val checkUpTo = if (nextNewline == -1) nextDelim else minOf(nextDelim, nextNewline)
                        val spacesBeforeDelim = extraSpaces(checkUpTo, quoteSearch)
                        if (substr(quoteSearch + 1 + spacesBeforeDelim, delimLen) == delim) {
                            row.add(unescape(input.substring(cursor, quoteSearch)))
                            cursor = quoteSearch + 1 + spacesBeforeDelim + delimLen
                            nextDelim = input.indexOf(delim, cursor)
                            nextNewline = input.indexOf(newline, cursor)
                            break
                        }
                        val spacesBeforeNewline = extraSpaces(nextNewline, quoteSearch)
                        val nlStart = quoteSearch + 1 + spacesBeforeNewline
                        if (substr(nlStart, newlineLen) == newline && nlStart + newlineLen <= inputLen) {
                            row.add(unescape(input.substring(cursor, quoteSearch)))
                            if (!saveRow(nlStart + newlineLen)) return
                            nextDelim = input.indexOf(delim, cursor)
                            if (preview > 0 && emitted >= preview) return
                            break
                        }
                        errors.add("Trailing quote on quoted field is malformed")
                        quoteSearch++
                    }
                    continue
                }
                if (nextDelim != -1 && (nextDelim < nextNewline || nextNewline == -1)) {
                    row.add(input.substring(cursor, nextDelim))
                    cursor = nextDelim + delimLen
                    nextDelim = input.indexOf(delim, cursor)
                    continue
                }
                if (nextNewline != -1) {
                    row.add(input.substring(cursor, nextNewline))
                    if (!saveRow(nextNewline + newlineLen)) return
                    if (preview > 0 && emitted >= preview) return
                    continue
                }
                break
            }
            finish(null)
        }
    }

    /**
     * `Papa.unparse({ fields, data }, { delimiter, newline: "\n" })`: a header line, then one line per
     * row, joined by "\n" with no newline after the last row.
     */
    fun unparse(fields: List<String>, data: List<List<String>>, delimiter: String): String {
        val delim = if (badDelimiters.any { delimiter.contains(it) }) "," else delimiter
        // An empty data array becomes one empty row, as in PapaParse.
        val rows: List<List<String>> = data.ifEmpty { listOf(emptyList()) }
        val sb = StringBuilder()
        val hasHeader = fields.isNotEmpty()
        if (hasHeader) {
            fields.forEachIndexed { i, f ->
                if (i > 0) sb.append(delim)
                sb.append(quoteValue(f, delim))
            }
            sb.append('\n')
        }
        for ((h, row) in rows.withIndex()) {
            val count = if (hasHeader) fields.size else row.size
            val emptyRow = row.isEmpty()
            for (i in 0 until count) {
                if (i > 0 && !emptyRow) sb.append(delim)
                sb.append(quoteValue(row.getOrNull(i), delim))
            }
            if (h < rows.size - 1) sb.append('\n')
        }
        return sb.toString()
    }

    private fun quoteValue(value: String?, delim: String): String {
        if (value == null) return ""
        val escaped = value.replace("\"", "\"\"")
        val needsQuotes = badDelimiters.any { escaped.indexOf(it) >= 0 } ||
            escaped.contains(delim) ||
            value.indexOf(QUOTE) >= 0 ||
            (escaped.isNotEmpty() && (escaped[0] == ' ' || escaped[escaped.length - 1] == ' '))
        return if (needsQuotes) "\"" + escaped + "\"" else escaped
    }
}
