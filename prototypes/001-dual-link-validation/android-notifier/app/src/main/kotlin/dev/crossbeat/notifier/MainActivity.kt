package dev.crossbeat.notifier

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Single screen: schedule a series, send 3 test notifications, see what was sent. */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var count: EditText
    private lateinit var interval: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifier.ensureChannel(this)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 3, pad, pad)
        }
        fun label(text: String) = TextView(this).apply { this.text = text; textSize = 16f }
        fun button(text: String, action: () -> Unit) = Button(this).apply {
            this.text = text
            setOnClickListener { action(); refresh() }
        }

        column.addView(label("CB Notifier: notificações de teste CB-AND para a validação da spec 001. App descartável."))
        column.addView(label("Quantidade"))
        count = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText("24") }
        column.addView(count)
        column.addView(label("Intervalo (minutos)"))
        interval = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText("10") }
        column.addView(interval)
        column.addView(button("Agendar série (#0001 em diante)") {
            val n = count.text.toString().toIntOrNull()?.coerceIn(1, 60) ?: 24
            val m = interval.text.toString().toIntOrNull()?.coerceIn(1, 120) ?: 10
            Notifier.scheduleSeries(this, n, m)
        })
        column.addView(button("Cancelar série") { Notifier.cancelSeries(this) })
        column.addView(button("Teste: 3 notificações (#9001 em diante)") { Notifier.scheduleTest(this) })
        column.addView(button("Atualizar") {})
        status = label("")
        column.addView(status)

        setContentView(ScrollView(this).apply {
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val s = Notifier.status(this)
        status.text = buildString {
            if (s.count > 0) {
                append("Série: ${s.count} notificações a cada ${s.interval} min\n")
                append("Primeira: ${Notifier.iso(s.first)}\n")
            } else {
                append("Nenhuma série agendada\n")
            }
            append("Enviadas da série (--android-sent): ${s.sent}\n\n")
            append(s.log)
        }
    }
}
