package com.websocketsmsgateway.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.websocketsmsgateway.R
import com.websocketsmsgateway.model.WebSocketLog

class WebSocketLogAdapter : ListAdapter<WebSocketLog, WebSocketLogAdapter.LogViewHolder>(LogDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LogViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_log_entry, parent, false)
        return LogViewHolder(view)
    }

    override fun onBindViewHolder(holder: LogViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class LogViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val tvTimestamp: TextView = itemView.findViewById(R.id.tvTimestamp)
        private val tvType: TextView = itemView.findViewById(R.id.tvType)
        private val tvLogMessage: TextView = itemView.findViewById(R.id.tvLogMessage)

        fun bind(log: WebSocketLog) {
            tvTimestamp.text = "[${log.getFormattedTimestamp()}]"
            tvType.text = log.getTypeLabel()
            tvLogMessage.text = "${log.clientIp} - ${log.message}"

            val typeColor = when (log.type) {
                WebSocketLog.LogType.CONNECTED -> Color.parseColor("#4CAF50")
                WebSocketLog.LogType.DISCONNECTED -> Color.parseColor("#FF9800")
                WebSocketLog.LogType.SEND_SMS -> Color.parseColor("#2196F3")
                WebSocketLog.LogType.RECEIVED_SMS -> Color.parseColor("#9C27B0")
                WebSocketLog.LogType.ERROR -> Color.parseColor("#F44336")
                WebSocketLog.LogType.INFO -> Color.parseColor("#00BCD4")
            }
            tvType.setTextColor(typeColor)

            val messageColor = when (log.type) {
                WebSocketLog.LogType.ERROR -> Color.parseColor("#F44336")
                WebSocketLog.LogType.RECEIVED_SMS -> Color.parseColor("#9C27B0")
                else -> Color.parseColor("#00FF00")
            }
            tvLogMessage.setTextColor(messageColor)
        }
    }

    class LogDiffCallback : DiffUtil.ItemCallback<WebSocketLog>() {
        override fun areItemsTheSame(oldItem: WebSocketLog, newItem: WebSocketLog): Boolean {
            return oldItem.timestamp == newItem.timestamp
        }

        override fun areContentsTheSame(oldItem: WebSocketLog, newItem: WebSocketLog): Boolean {
            return oldItem == newItem
        }
    }
}