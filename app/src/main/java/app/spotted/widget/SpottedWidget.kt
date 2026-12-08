package app.spotted.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.spotted.MainActivity
import app.spotted.core.Catalog
import app.spotted.core.ShadowPortfolio
import app.spotted.ui.money
import app.spotted.ui.pct

/** What the home-screen widget shows, written by the app whenever the shadow portfolio changes. */
object WidgetSnapshot {
    data class Data(val value: Double, val spent: Double, val gainPct: Double, val companies: Int, val top: List<String>)

    suspend fun publish(context: Context, p: ShadowPortfolio, catalog: Catalog) {
        val top = p.positions.filter { it.spentUsd > 0 }.take(3).joinToString("|") { pos ->
            val name = catalog.byTicker[pos.t]?.short ?: pos.t
            "$name\t${pct(pos.gainPct)}"
        }
        context.getSharedPreferences("widget", Context.MODE_PRIVATE).edit()
            .putFloat("value", p.valueUsd.toFloat()).putFloat("spent", p.spentUsd.toFloat())
            .putFloat("gain", p.gainPct.toFloat()).putInt("n", p.positions.size).putString("top", top).apply()
        runCatching { SpottedWidget().updateAll(context) }
    }

    fun read(context: Context): Data {
        val sp = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
        return Data(
            sp.getFloat("value", 0f).toDouble(), sp.getFloat("spent", 0f).toDouble(), sp.getFloat("gain", 0f).toDouble(),
            sp.getInt("n", 0), sp.getString("top", "").orEmpty().split('|').filter { it.isNotBlank() },
        )
    }
}

class SpottedWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val d = WidgetSnapshot.read(context)
        provideContent { Content(d) }
    }

    private val paper = ColorProvider(Color(0xFFF2F3EE))
    private val ink = ColorProvider(Color(0xFF16181D))
    private val faded = ColorProvider(Color(0xFF6B6F78))
    private val up = ColorProvider(Color(0xFF11823B))
    private val down = ColorProvider(Color(0xFFC2361F))

    @Composable
    private fun Content(d: WidgetSnapshot.Data) {
        Column(
            GlanceModifier.fillMaxSize().background(paper).cornerRadius(20.dp).padding(16.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Text("If you'd owned what you bought", style = TextStyle(color = faded, fontSize = 12.sp))
            if (d.spent <= 0) {
                Spacer(GlanceModifier.height(6.dp))
                Text("Scan a receipt", style = TextStyle(color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold))
                Text("See who gets your money, and what it would be worth as their stock.", style = TextStyle(color = faded, fontSize = 12.sp))
                return@Column
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(money(d.value), style = TextStyle(color = ink, fontSize = 28.sp, fontWeight = FontWeight.Bold))
                Text("  " + pct(d.gainPct), style = TextStyle(color = if (d.gainPct >= 0) up else down, fontSize = 14.sp, fontWeight = FontWeight.Bold))
            }
            Text("on ${money(d.spent)} spent at ${d.companies} companies", style = TextStyle(color = faded, fontSize = 12.sp))
            Spacer(GlanceModifier.height(8.dp))
            for (line in d.top) {
                val parts = line.split('\t')
                Row(GlanceModifier.fillMaxWidth()) {
                    Text(parts[0], style = TextStyle(color = ink, fontSize = 13.sp), modifier = GlanceModifier.defaultWeight())
                    val g = parts.getOrNull(1).orEmpty()
                    Text(g, style = TextStyle(color = if (g.startsWith("-")) down else up, fontSize = 13.sp, fontWeight = FontWeight.Medium))
                }
            }
            Spacer(GlanceModifier.height(4.dp))
            Text("Data provided by CoinGecko", style = TextStyle(color = faded, fontSize = 10.sp))
        }
    }
}

class SpottedWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SpottedWidget()
}
