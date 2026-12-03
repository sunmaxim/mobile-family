package ru.ite.family.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Открывает адрес в картах: сначала системный geo-intent (Яндекс.Карты, Google Maps,
 * 2ГИС — что установлено), иначе веб-версию Яндекс.Карт в браузере.
 */
fun openAddressInMaps(context: Context, address: String) {
    val query = Uri.encode(address.trim())
    if (query.isEmpty()) return
    val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$query"))
    if (runCatching { context.startActivity(geo) }.isSuccess) return
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://yandex.ru/maps/?text=$query"))
    if (runCatching { context.startActivity(web) }.isSuccess) return
    Toast.makeText(context, "Нет приложения для карт", Toast.LENGTH_SHORT).show()
}
