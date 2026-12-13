package com.renat.calculator

import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

class MainActivity : AppCompatActivity() {

    private lateinit var display: TextView
    private val expression = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        display = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            setTextColor(Color.WHITE)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setSingleLine()
            setHorizontallyScrolling(true)
            text = "0"
            val pad = dp(20)
            setPadding(pad, dp(24), pad, dp(12))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1B1B1F"))
        }

        root.addView(
            display,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val rows = listOf(
            listOf("C", "(", ")", "\u00F7"),
            listOf("7", "8", "9", "\u00D7"),
            listOf("4", "5", "6", "-"),
            listOf("1", "2", "3", "+"),
            listOf(".", "0", "=", "<")
        )

        for (row in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            root.addView(
                rowLayout,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            )
            for (key in row) {
                val button = Button(this).apply {
                    text = key
                    textSize = 22f
                    setTextColor(Color.WHITE)
                    setBackgroundColor(
                        when (key) {
                            "=" -> Color.parseColor("#F57C00")
                            "C", "<" -> Color.parseColor("#3C3C44")
                            else -> Color.parseColor("#26262C")
                        }
                    )
                }
                button.setOnClickListener { onKey(key) }
                rowLayout.addView(
                    button,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                )
            }
        }

        setContentView(root)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun onKey(key: String) {
        when (key) {
            "C" -> {
                expression.setLength(0)
                updateDisplay()
            }
            "<" -> {
                if (expression.isNotEmpty()) expression.deleteCharAt(expression.length - 1)
                updateDisplay()
            }
            "=" -> evaluate()
            else -> {
                expression.append(key)
                updateDisplay()
            }
        }
    }

    private fun evaluate() {
        val text = expression.toString().filterNot { it.isWhitespace() }
        if (text.isEmpty()) return
        try {
            val result = Parser(text).parse().stripTrailingZeros().toPlainString()
            expression.setLength(0)
            expression.append(result)
            updateDisplay()
        } catch (e: Exception) {
            display.text = "\u041E\u0448\u0438\u0431\u043A\u0430"
        }
    }

    private fun updateDisplay() {
        display.text = if (expression.isEmpty()) "0" else expression.toString()
    }
}

private class Parser(private val input: String) {

    companion object {
        private val MC = MathContext(28, RoundingMode.HALF_UP)
    }

    private var pos = 0

    fun parse(): BigDecimal {
        val value = expr()
        if (pos != input.length) throw IllegalArgumentException("unexpected characters at position $pos")
        return value
    }

    private fun expr(): BigDecimal {
        var value = term()
        while (true) {
            when (peek()) {
                '+' -> { pos++; value += term() }
                '-', '\u2212' -> { pos++; value -= term() }
                else -> return value
            }
        }
    }

    private fun term(): BigDecimal {
        var value = factor()
        while (true) {
            when (peek()) {
                '*', '\u00D7' -> { pos++; value *= factor() }
                '/', '\u00F7' -> {
                    pos++
                    val divisor = factor()
                    if (divisor.signum() == 0) throw ArithmeticException("division by zero")
                    value = value.divide(divisor, MC)
                }
                else -> return value
            }
        }
    }

    private fun factor(): BigDecimal {
        when (peek()) {
            '-', '\u2212' -> { pos++; return factor().negate() }
            '+' -> { pos++; return factor() }
            else -> return primary()
        }
    }

    private fun primary(): BigDecimal {
        val c = peek() ?: throw IllegalArgumentException("unexpected end of input")
        if (c == '(') {
            pos++
            val value = expr()
            if (peek() != ')') throw IllegalArgumentException("expected ')'")
            pos++
            return value
        }
        return number()
    }

    private fun number(): BigDecimal {
        val start = pos
        var dotSeen = false
        while (pos < input.length) {
            val c = input[pos]
            if (c.isDigit()) {
                pos++
            } else if (c == '.' && !dotSeen) {
                dotSeen = true
                pos++
            } else {
                break
            }
        }
        var token = input.substring(start, pos)
        if (token.endsWith(".")) token = token.dropLast(1)
        if (token.isEmpty()) throw IllegalArgumentException("expected number")
        return try {
            BigDecimal(token)
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("invalid number: $token")
        }
    }

    private fun peek(): Char? = if (pos < input.length) input[pos] else null
}