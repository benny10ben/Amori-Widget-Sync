package com.ben.amori.widgets

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.ben.amori.R
import com.ben.amori.model.Group

class GroupAdapter(
    private val groupList: List<Group>,
    private val onGroupSelected: (Group) -> Unit // Callback for immediate selection
) : RecyclerView.Adapter<GroupAdapter.GroupViewHolder>() {

    private var selectedPosition = RecyclerView.NO_POSITION

    inner class GroupViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val nameTextView: TextView = view.findViewById(R.id.groupName)

        init {
            view.setOnClickListener {
                val previousPosition = selectedPosition
                selectedPosition = bindingAdapterPosition
                notifyItemChanged(previousPosition)
                notifyItemChanged(selectedPosition)
                onGroupSelected(groupList[bindingAdapterPosition])
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GroupViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_group, parent, false)
        return GroupViewHolder(view)
    }

    override fun onBindViewHolder(holder: GroupViewHolder, position: Int) {
        val group = groupList[position]
        holder.nameTextView.text = group.name

        val isSelected = position == selectedPosition
        holder.itemView.setBackgroundColor(
            ContextCompat.getColor(
                holder.itemView.context,
                if (isSelected) R.color.teal_200 else android.R.color.transparent
            )
        )
    }

    override fun getItemCount(): Int = groupList.size

    fun getSelectedGroup(): Group? {
        return if (selectedPosition != RecyclerView.NO_POSITION) groupList[selectedPosition] else null
    }
}