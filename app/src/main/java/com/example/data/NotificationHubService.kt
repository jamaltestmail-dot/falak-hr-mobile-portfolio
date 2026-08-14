package com.example.data

import android.util.Log
import com.microsoft.signalr.HubConnection
import com.microsoft.signalr.HubConnectionBuilder
import com.microsoft.signalr.HubConnectionState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import io.reactivex.rxjava3.core.Single

class NotificationHubService(private val configManager: BackendConfigManager) {
    private var connection: HubConnection? = null
    private var isConnecting: Boolean = false

    private val _notificationsFlow = MutableSharedFlow<String>(extraBufferCapacity = 10)
    val notificationsFlow: SharedFlow<String> = _notificationsFlow.asSharedFlow()

    private val _workflowUpdates = MutableSharedFlow<String>(extraBufferCapacity = 10)
    val workflowUpdates: SharedFlow<String> = _workflowUpdates.asSharedFlow()

    fun startConnection(accessToken: String, userId: String) {
        if (connection != null && (connection?.connectionState == HubConnectionState.CONNECTED || connection?.connectionState == HubConnectionState.CONNECTING)) return
        if (isConnecting) return
        isConnecting = true

        Thread {
            try {
                val baseUrl = configManager.getApiDomain()
                val url = "$baseUrl/api/v1/hubs/workflow"
                
                connection = HubConnectionBuilder.create(url)
                    .withAccessTokenProvider(Single.defer { Single.just(accessToken) })
                    .build()

                connection?.on("ReceiveNotification", { notificationJson ->
                    Log.d("SignalR", "ReceiveNotification: $notificationJson")
                    // Using tryEmit since it's extraBufferCapacity = 10
                    _notificationsFlow.tryEmit(notificationJson)
                }, String::class.java)

                connection?.on("WorkflowStatusUpdate", { updateJson ->
                    Log.d("SignalR", "WorkflowStatusUpdate: $updateJson")
                    _workflowUpdates.tryEmit(updateJson)
                }, String::class.java)

                // Start connection in background to avoid blocking
                connection?.start()?.subscribe({
                    isConnecting = false
                    Log.d("SignalR", "SignalR Connected.")
                    if (userId.isNotEmpty()) {
                        connection?.invoke("JoinUserGroup", userId)?.subscribe({}, { err ->
                            Log.e("SignalR", "SignalR JoinUserGroup Error: ", err)
                        })
                    }
                }, { error ->
                    isConnecting = false
                    Log.e("SignalR", "SignalR Connection Error: ", error)
                })
                
            } catch (e: Exception) {
                isConnecting = false
                Log.e("SignalR", "SignalR Setup Error: ", e)
            }
        }.start()
    }

    fun stopConnection() {
        val conn = connection
        if (conn != null) {
            Thread {
                try {
                    conn.stop()
                } catch (e: Exception) {
                    Log.e("SignalR", "Error stopping connection", e)
                }
            }.start()
            connection = null
        }
    }
}
