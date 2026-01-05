package com.ben.amori.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class Group(
    val id: String = "",
    val groupId: String = "",
    val name: String = "",
    val members: MutableList<String> = mutableListOf(),   // usernames
    val membersUids: MutableList<String> = mutableListOf(), // Firebase UIDs
    val createdBy: String = "", // UID of the creator
    val createdAt: Long = 0L,
    val groupKey: String = "",  // encryption key for group
) : Parcelable
