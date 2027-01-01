package org.astrbot.mobile.runtime

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ComponentState {
    STOPPED,
    STARTING,
    READY,
    DEGRADED,
    FAILED,
}

data class RuntimeSnapshot(
    val serviceRunning: Boolean = false,
    val astrBot: ComponentState = ComponentState.STOPPED,
    val qqProtocol: ComponentState = ComponentState.STOPPED,
    val selectedPanel: RuntimePanel = RuntimePanel.ASTRBOT,
    val protocolVersion: ProtocolVersion = ProtocolVersion.ONEBOT_11,
    val detail: String = "服务尚未启动",
)

enum class RuntimePanel { ASTRBOT, PROTOCOL }
enum class ProtocolVersion { ONEBOT_11, ONEBOT_12 }

object RuntimeState {
    private val mutableSnapshot = MutableStateFlow(RuntimeSnapshot())
    val snapshot: StateFlow<RuntimeSnapshot> = mutableSnapshot.asStateFlow()

    fun update(transform: (RuntimeSnapshot) -> RuntimeSnapshot) {
        mutableSnapshot.value = transform(mutableSnapshot.value)
    }
}

