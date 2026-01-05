package com.ben.amori.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ben.amori.datastore.GroupsDataStore
import com.ben.amori.model.Group
import com.ben.amori.util.CryptoHelper
import com.ben.amori.widgets.ListWidgetProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.google.firebase.firestore.FieldPath


class GroupsViewModel(application: Application, private val userId: String) : AndroidViewModel(application) {

    private val firestore = FirebaseFirestore.getInstance()
    private val _groups = MutableStateFlow<List<Group>>(emptyList())
    val groups: StateFlow<List<Group>> = _groups

    private var currentUsername: String? = null
    private val groupsDataStore = GroupsDataStore(application, userId)

    // Keep Firestore listeners for each group to remove later
    private val groupListeners = mutableMapOf<String, ListenerRegistration>()

    private val context = application.applicationContext

    init {
        // Load cached groups first
        viewModelScope.launch {
            groupsDataStore.groupsFlow.collect { cachedGroups ->
                if (cachedGroups.isNotEmpty() && _groups.value.isEmpty()) {
                    _groups.value = cachedGroups.sortedByDescending { it.createdAt }
                }
            }
        }
        fetchCurrentUsername()
    }

    private fun fetchCurrentUsername() {
        firestore.collection("users")
            .document(userId)
            .collection("public")
            .document("profile")
            .get()
            .addOnSuccessListener { doc ->
                currentUsername = doc.getString("username") ?: "unknown"
                fetchGroups()
            }
            .addOnFailureListener {
                currentUsername = "unknown"
                fetchGroups()
            }
    }


    /** Fetch groups where current user is a member using UID */
    private fun fetchGroups() {
        firestore.collection("groups")
            .whereArrayContains("membersUids", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener

                val groupList = snapshot.documents.map { doc ->
                    Group(
                        id = doc.id,
                        name = doc.getString("name") ?: "",
                        members = (doc.get("members") as? List<String>)?.toMutableList() ?: mutableListOf(),
                        createdAt = doc.getLong("createdAt") ?: 0L
                    )
                }.toMutableList()

                // Include groups where user is the creator but not yet in membersUids
                firestore.collection("groups")
                    .whereEqualTo("createdBy", userId)
                    .get()
                    .addOnSuccessListener { creatorDocs ->
                        creatorDocs.documents.forEach { doc ->
                            if (!groupList.any { it.id == doc.id }) {
                                groupList.add(
                                    Group(
                                        id = doc.id,
                                        name = doc.getString("name") ?: "",
                                        members = (doc.get("members") as? List<String>)?.toMutableList() ?: mutableListOf(),
                                        createdAt = doc.getLong("createdAt") ?: 0L
                                    )
                                )
                            }
                        }

                        _groups.value = groupList.sortedByDescending { it.createdAt }

                        // Save to DataStore
                        viewModelScope.launch {
                            groupsDataStore.saveGroups(_groups.value)
                        }
                    }
            }
    }


    /**
     * Listen for changes in the group's list widget data and update cache + notify widget
     */
    private fun startListeningToGroupWidgetList(groupId: String) {
        if (groupListeners.containsKey(groupId)) return

        val registration = firestore.collection("groups").document(groupId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null && snapshot.exists()) {
                    val items = (snapshot.get("widgetListItems") as? List<String>) ?: emptyList()
                    cacheListItems(context, groupId, items)

                    val updateIntent = Intent(context, ListWidgetProvider::class.java).apply {
                        action = ListWidgetProvider.ACTION_UPDATE_LIST
                        putExtra("groupId", groupId)
                    }
                    context.sendBroadcast(updateIntent)
                }
            }

        groupListeners[groupId] = registration
    }

    override fun onCleared() {
        super.onCleared()
        groupListeners.values.forEach { it.remove() }
        groupListeners.clear()
    }

    /** Cache list widget items for widget to read */
    private fun cacheListItems(context: Context, groupId: String, items: List<String>) {
        val prefs = context.getSharedPreferences(ListWidgetProvider.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(groupId, items.joinToString("|"))
            .apply()
    }

    /** Add new group with current user as first member */
    fun addGroup(name: String) {
        viewModelScope.launch {
            firestore.collection("users")
                .document(userId)
                .collection("public")
                .document("profile")
                .get()
                .addOnSuccessListener { doc ->
                    val creatorUsername = doc.getString("username") ?: "unknown"
                    val creatorUid = userId
                    val groupKey = CryptoHelper.generateKey()

                    val newGroup = hashMapOf(
                        "name" to name,
                        "members" to listOf(creatorUsername),
                        "membersUids" to listOf(creatorUid),
                        "createdBy" to creatorUid,
                        "createdAt" to System.currentTimeMillis(),
                        "groupKey" to groupKey
                    )

                    firestore.collection("groups").add(newGroup)
                }
        }
    }

    /** Delete group */
    fun deleteGroup(group: Group) {
        viewModelScope.launch {
            firestore.collection("groups").document(group.id).delete()
            _groups.value = _groups.value.filter { it.id != group.id }
        }
    }

    /** Add user to shared group */
    fun addUserToGroup(
        group: Group,
        userName: String,
        onResult: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            println("DEBUG: Attempting to add user $userName to group ${group.id}")

            firestore.collectionGroup("public")
                .whereEqualTo("username", userName)
                .limit(1)
                .get()
                .addOnSuccessListener { snapshot ->
                    if (snapshot.isEmpty) {
                        println("DEBUG: No user found with username '$userName'")
                        onResult(false, "User '$userName' not found")
                        return@addOnSuccessListener
                    }

                    val profileDoc = snapshot.documents.first()
                    println("DEBUG: Found public document path: ${profileDoc.reference.path}")

                    // Safely extract UID from path
                    val publicRef = profileDoc.reference.parent         // /users/{uid}/public
                    val userDocRef = publicRef?.parent                 // /users/{uid}
                    val userUid = userDocRef?.id
                    if (userUid.isNullOrBlank()) {
                        println("DEBUG: Failed to resolve UID from path: ${profileDoc.reference.path}")
                        onResult(false, "Failed to resolve user UID")
                        return@addOnSuccessListener
                    }
                    println("DEBUG: Resolved user UID: $userUid")

                    // Proceed to fetch group and append
                    firestore.collection("groups")
                        .document(group.id)
                        .get()
                        .addOnSuccessListener { groupDoc ->
                            if (!groupDoc.exists()) {
                                println("DEBUG: Group document not found: ${group.id}")
                                onResult(false, "Group not found")
                                return@addOnSuccessListener
                            }

                            val currentUids = (groupDoc.get("membersUids") as? List<String>) ?: emptyList()
                            if (userUid in currentUids) {
                                println("DEBUG: User $userUid already in group")
                                onResult(false, "User is already a member")
                                return@addOnSuccessListener
                            }

                            firestore.collection("groups")
                                .document(group.id)
                                .update(
                                    "members", FieldValue.arrayUnion(userName),
                                    "membersUids", FieldValue.arrayUnion(userUid)
                                )
                                .addOnSuccessListener {
                                    println("DEBUG: Successfully added $userName ($userUid) to group ${group.id}")
                                    onResult(true, "User added successfully")
                                }
                                .addOnFailureListener { e ->
                                    println("DEBUG: Failed updating group: ${e.message}")
                                    onResult(false, "Failed to add user: ${e.message}")
                                }
                        }
                        .addOnFailureListener { e ->
                            println("DEBUG: Failed fetching group: ${e.message}")
                            onResult(false, "Failed to fetch group: ${e.message}")
                        }
                }
                .addOnFailureListener { e ->
                    println("DEBUG: Error querying username: ${e.message}")
                    onResult(false, "Error finding user: ${e.message}")
                }
        }
    }


}
