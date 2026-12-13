package com.example.myomprengmobile

import android.content.Context
import org.json.JSONObject

data class InfoGizi(
    val className: String,
    val kategori: String,
    val porsi: String,
    val energi: Double,
    val karbohidrat: Double,
    val protein: Double,
    val lemak: Double
)

data class HasilEvaluasiGizi(
    val daftarItem: List<InfoGizi>,
    val totalEnergi: Double,
    val totalKarbohidrat: Double,
    val totalProtein: Double,
    val totalLemak: Double,
    val skorKelengkapan: Int,
    val persentaseKelengkapan: Int,
    val kategoriTerpenuhi: List<String>,
    val kategoriKurang: List<String>,
    val adaSusu: Boolean
)

class NutritionCalculator(context: Context) {

    private val kamusGizi: Map<String, InfoGizi>

    companion object {
        val KATEGORI_UTAMA_ISI_PIRINGKU = listOf(
            "Karbohidrat",
            "Protein Hewani",
            "Protein Nabati",
            "Sayur",
            "Buah"
        )
    }

    init {
        val jsonText = context.assets.open("gizi.json")
            .bufferedReader()
            .use { it.readText() }
        val root = JSONObject(jsonText)
        val map = mutableMapOf<String, InfoGizi>()

        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = root.getJSONObject(key)
            map[key] = InfoGizi(
                className = key,
                kategori = obj.getString("kategori"),
                porsi = obj.getString("porsi"),
                energi = obj.getDouble("energi"),
                karbohidrat = obj.getDouble("karbohidrat"),
                protein = obj.getDouble("protein"),
                lemak = obj.getDouble("lemak")
            )
        }
        kamusGizi = map
    }

    fun getInfoItem(className: String): InfoGizi? = kamusGizi[className]

    fun hitungEvaluasi(detections: List<DetectionResult>): HasilEvaluasiGizi {
        val items = detections
            .sortedByDescending { it.confidence }
            .map { it.label.trim() }
            .distinct()
            .mapNotNull { kamusGizi[it] }

        val totalEnergi = items.sumOf { it.energi }
        val totalKarbo = items.sumOf { it.karbohidrat }
        val totalProtein = items.sumOf { it.protein }
        val totalLemak = items.sumOf { it.lemak }

        val kategoriAdaSet = items
            .map { it.kategori }
            .filter { it in KATEGORI_UTAMA_ISI_PIRINGKU }
            .toSet()

        val kategoriTerpenuhi = KATEGORI_UTAMA_ISI_PIRINGKU.filter { it in kategoriAdaSet }
        val kategoriKurang = KATEGORI_UTAMA_ISI_PIRINGKU.filter { it !in kategoriAdaSet }

        val skor = kategoriTerpenuhi.size
        val persen = (skor * 100) / KATEGORI_UTAMA_ISI_PIRINGKU.size
        val adaSusu = items.any { it.className.equals("Susu", ignoreCase = true) }

        return HasilEvaluasiGizi(
            daftarItem = items,
            totalEnergi = totalEnergi,
            totalKarbohidrat = totalKarbo,
            totalProtein = totalProtein,
            totalLemak = totalLemak,
            skorKelengkapan = skor,
            persentaseKelengkapan = persen,
            kategoriTerpenuhi = kategoriTerpenuhi,
            kategoriKurang = kategoriKurang,
            adaSusu = adaSusu
        )
    }
}