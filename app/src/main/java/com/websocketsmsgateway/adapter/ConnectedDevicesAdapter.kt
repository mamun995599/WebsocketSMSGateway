package com.websocketsmsgateway.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.websocketsmsgateway.R
import com.websocketsmsgateway.model.ConnectedDevice

class ConnectedDevicesAdapter : ListAdapter<ConnectedDevice, ConnectedDevicesAdapter.DeviceViewHolder>(DeviceDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_connected_device, parent, false)
        return DeviceViewHolder(view)
    }

    override fun onBindViewHolder(holder: DeviceViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class DeviceViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val tvDeviceIp: TextView = itemView.findViewById(R.id.tvDeviceIp)
        private val tvConnectedTime: TextView = itemView.findViewById(R.id.tvConnectedTime)

        fun bind(device: ConnectedDevice) {
            tvDeviceIp.text = device.ipAddress
            tvConnectedTime.text = "Connected at ${device.getFormattedConnectedTime()} (${device.getConnectionDuration()})"
        }
    }

    class DeviceDiffCallback : DiffUtil.ItemCallback<ConnectedDevice>() {
        override fun areItemsTheSame(oldItem: ConnectedDevice, newItem: ConnectedDevice): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: ConnectedDevice, newItem: ConnectedDevice): Boolean {
            return oldItem == newItem
        }
    }
}