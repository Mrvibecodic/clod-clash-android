package com.github.kr328.clash.design.compose.component

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.design.util.GroupIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// cached — уже декодированная картинка, без диска: с ней появившийся элемент сразу
// целый, а не мигает запасным значком, пока loader сверяет её с файлом
@Composable
fun rememberImage(
    key: String?,
    vararg extra: Any?,
    cached: (String) -> ImageBitmap?,
    loader: suspend (String) -> ImageBitmap?,
): ImageBitmap? {
    val target = key?.takeIf { it.isNotBlank() }
    var image by remember(target) { mutableStateOf(target?.let(cached)) }

    LaunchedEffect(target, *extra) {
        image = target?.let {
            withContext(Dispatchers.IO) { loader(it) }
        }
    }

    return image
}

@Composable
fun rememberGroupIcon(url: String?): ImageBitmap? {
    val context = LocalContext.current

    return rememberImage(url, cached = GroupIcons::cached) { GroupIcons.load(context, it) }
}

@Composable
fun GroupIcon(url: String?, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    val bitmap = rememberGroupIcon(url)

    if (bitmap == null) {
        Spacer(modifier = modifier.size(size))

        return
    }

    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}
