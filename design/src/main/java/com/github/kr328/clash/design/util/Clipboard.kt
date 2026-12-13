package com.github.kr328.clash.design.util

import android.content.ClipboardManager
import android.content.Context
import androidx.core.content.getSystemService

// Первая непустая строка: ссылку часто копируют вместе с подписью или
// переводом строки; null — вставлять нечего
fun firstLineOf(text: CharSequence?): String? =
    text?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }

fun Context.clipboardText(): CharSequence? {
    val clip = getSystemService<ClipboardManager>()?.primaryClip ?: return null

    if (clip.itemCount == 0) return null

    val item = clip.getItemAt(0)

    // Ссылку иногда кладут адресом, а не текстом; содержимое content:// не
    // читается — это файл, а не ссылка
    return item.text?.takeIf { it.isNotBlank() } ?: item.uri?.takeIf { it.scheme != "content" }?.toString()
}
