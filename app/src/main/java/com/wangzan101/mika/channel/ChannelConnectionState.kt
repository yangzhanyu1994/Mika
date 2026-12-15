package com.wangzan101.mika.channel

/** 四个远程渠道共用的连接状态；绑定、收件规则和授权仍由各渠道独立维护。 */
sealed interface ChannelConnectionState {
    data object Off : ChannelConnectionState
    /** 没绑定,或凭证被撤销/作废:要重新绑定才能再收消息。 */
    data object NeedsBinding : ChannelConnectionState
    data object Connecting : ChannelConnectionState
    data object Connected : ChannelConnectionState
    data class Failed(val message: String) : ChannelConnectionState
}
