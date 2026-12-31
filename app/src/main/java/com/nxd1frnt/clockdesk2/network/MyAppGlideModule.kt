package com.nxd1frnt.clockdesk2.network

import android.content.Context
import com.nxd1frnt.clockdesk2.utils.Logger
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.annotation.GlideModule
import com.bumptech.glide.module.AppGlideModule
import com.bumptech.glide.request.RequestOptions

@GlideModule
class MyAppGlideModule : AppGlideModule() {
    override fun applyOptions(context: Context, builder: GlideBuilder) {
        // Set a custom timeout for Glide image requests
        val timeoutMs = 15000
        val requestOptions = RequestOptions().timeout(timeoutMs)
        builder.setDefaultRequestOptions(requestOptions)
        Logger.d("MyAppGlideModule") { "Glide timeout set to $timeoutMs ms" }
    }
}