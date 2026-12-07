package com.wangzan101.mika.wechat

import com.wangzan101.mika.channel.prepareInboundImage
import com.wangzan101.mika.core.wechat.WechatDownloadedImage

internal fun prepareWechatImage(image: WechatDownloadedImage): PreparedWechatImage =
    prepareInboundImage(image.bytes, image.extension)
