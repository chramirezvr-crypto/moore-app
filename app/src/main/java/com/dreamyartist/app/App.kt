package com.dreamyartist.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory

class App : Application(), ImageLoaderFactory {
    // Las URLs de las imágenes no cambian: se guardan en caché y aparecen con fundido
    override fun newImageLoader() = ImageLoader.Builder(this)
        .crossfade(250)
        .respectCacheHeaders(false)
        .build()
}
