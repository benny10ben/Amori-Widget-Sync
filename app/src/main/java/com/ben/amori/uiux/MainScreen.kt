package com.ben.amori.uiux

//noinspection UsingMaterialAndMaterial3Libraries
//noinspection UsingMaterialAndMaterial3Libraries
//noinspection UsingMaterialAndMaterial3Libraries
//noinspection UsingMaterialAndMaterial3Libraries
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.TextField
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavController
import com.ben.amori.model.Group
import com.ben.amori.viewmodel.AuthViewModel
import com.ben.amori.viewmodel.GroupsViewModel
import com.ben.amori.viewmodel.UserViewModel
import com.google.accompanist.pager.ExperimentalPagerApi
import com.google.accompanist.pager.HorizontalPager
import com.google.accompanist.pager.PagerState
import com.google.accompanist.pager.calculateCurrentOffsetForPage
import com.google.accompanist.pager.rememberPagerState
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue


@OptIn
    (ExperimentalMaterial3Api::class)
@Composable

fun MainScreen(navController: NavController) {
    val userId = FirebaseAuth.getInstance().currentUser?.uid ?: "guest"
    val context = LocalContext.current
    val groupsViewModel: GroupsViewModel = viewModel(
        factory = viewModelFactory {
            initializer { GroupsViewModel(context.applicationContext as android.app.Application, userId) }
        }
    )
    var showCreateDialog by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ProfileDrawerContent(
                navController = navController,
                onClose = { scope.launch { drawerState.close() } }
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFABABDC),
                            Color(0xFFFFFFFF)
                        )
                    )
                )
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                modifier = Modifier.padding(top = 24.dp),
                topBar = {
                    // Custom top bar with hamburger
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .padding(top = 16.dp, start = 16.dp, end = 16.dp)
                        ) {
                            // Hamburger icon aligned left
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.align(Alignment.CenterStart)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Menu",
                                    tint = Color.Black
                                )
                            }
                        }
                    }
                }

            ) { innerPadding ->
                // Custom padding to respect top bar (including status bar) but not bottom bar
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .padding(innerPadding)
                            .fillMaxSize()
                    ) {
                        GroupsTab(groupsViewModel) { showCreateDialog = true }
                    }
                }
            }
        }

        if (showCreateDialog) {
            CreateGroupDialog(
                onDismiss = { showCreateDialog = false },
                onCreate = { groupName ->
                    groupsViewModel.addGroup(groupName)
                    showCreateDialog = false
                }
            )
        }
    }}


@OptIn(ExperimentalPagerApi::class)
@Composable
fun GroupsTab(viewModel: GroupsViewModel, onCreateClick: () -> Unit) {
    val groups by viewModel.groups.collectAsState()
    var selectedGroup by remember { mutableStateOf<Group?>(null) }
    val pagerState = rememberPagerState(initialPage = 0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly // 🔹 Evenly distributes items
    ) {
        // --- Card Section ---
        if (groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text("No groups yet. Tap + to create one.")
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                HorizontalPager(
                    state = pagerState,
                    count = groups.size,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 32.dp),
                    itemSpacing = 6.dp
                ) { page ->
                    val pageOffset = calculateCurrentOffsetForPage(page).absoluteValue
                    val scale = 1f - (0.1f * pageOffset.coerceIn(0f, 1f))

                    Card(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .fillMaxWidth()
                            .aspectRatio(0.65f)
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { selectedGroup = groups[page] },
                        shape = RoundedCornerShape(28.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
//                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            Color(0xFFABABDC),
                                            Color(0xFFD6BBDA)
                                        )
                                    ),
                                    shape = RoundedCornerShape(20.dp)
                                )
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = groups[page].name,
                                color = Color.White,
                                style = MaterialTheme.typography.headlineMedium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),

            ) {
            Text(
                text = "Groups",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.Black
            )
            Text(
                text = "Subscribe now to unlock unlimited group creation and stay connected with everyone!",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Black,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 5.dp)
            )
        }

        // --- Button ---
        Button(
            onClick = onCreateClick,
            modifier = Modifier
                .width(200.dp)
                .height(50.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFFABABDC),
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(
                text = "Create Group",
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }

    selectedGroup?.let { group ->
        GroupDetailsDialog(
            group = group,
            viewModel = viewModel,
            onDismiss = { selectedGroup = null }
        )
    }
}

@Composable
fun CreateGroupDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var groupName by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = true)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(28.dp)) // bigger rounding
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFB0AEEB), // top light purple
                            Color(0xFFD6B4E4)  // bottom pink
                        )
                    )
                )
                .padding(24.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Create New Group",
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = Color.White.copy(alpha = 0.85f)
                    ),
                    modifier = Modifier.align(Alignment.Start)
                )

                Spacer(Modifier.height(16.dp))

                Text(
                    text = "What should we call it?",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    ),
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(16.dp))

                // Minimal text field style
                TextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    placeholder = { Text("Friends/Sister...", color = Color.White.copy(alpha = 0.6f)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.15f)),
                    colors = TextFieldDefaults.textFieldColors(
                        textColor = Color.White,
                        cursorColor = Color.White,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    )
                )

                Spacer(Modifier.height(20.dp))

                // Soft button
                Button(
                    onClick = {
                        if (groupName.isNotBlank()) {
                            isLoading = true
                            onCreate(groupName)
                            isLoading = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.25f),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(16.dp),
                    elevation = ButtonDefaults.buttonElevation(0.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text("Create", fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}


@Composable
fun GroupDetailsDialog(
    group: Group,
    viewModel: GroupsViewModel,
    onDismiss: () -> Unit
) {
    var newUser by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var isVisible by remember { mutableStateOf(true) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val groups by viewModel.groups.collectAsState()
    val currentGroup = groups.find { it.id == group.id } ?: group

    Dialog(
        onDismissRequest = { closeWithAnimation(scope, onDismiss) { isVisible = false } },
        properties = DialogProperties(dismissOnClickOutside = true)
    ) {
        AnimatedVisibility(
            visible = isVisible,
            enter = fadeIn(animationSpec = tween(300)),
            exit = fadeOut(animationSpec = tween(300))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFB0AEEB), // top light purple
                                Color(0xFFD6B4E4)  // bottom pink
                            )
                        )
                    )
                    .padding(24.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {

                    // Header row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = currentGroup.name,
                            style = MaterialTheme.typography.titleLarge.copy(
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { closeWithAnimation(scope, onDismiss) { isVisible = false } },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Text(
                        "Members:",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Spacer(Modifier.height(4.dp))

                    if (currentGroup.members.isEmpty()) {
                        Text("No members yet", color = Color.White.copy(alpha = 0.7f))
                    } else {
                        currentGroup.members.forEach {
                            Text("• $it", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // Minimal styled text field
                    TextField(
                        value = newUser,
                        onValueChange = {
                            newUser = it
                            errorMessage = null
                        },
                        placeholder = { Text("Add User", color = Color.White.copy(alpha = 0.6f)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.15f)),
                        colors = TextFieldDefaults.textFieldColors(
                            textColor = Color.White,
                            cursorColor = Color.White,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        )
                    )

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage ?: "",
                            color = Color.Red,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    // Add User button
                    Button(
                        onClick = {
                            if (newUser.isNotBlank()) {
                                isLoading = true
                                viewModel.addUserToGroup(currentGroup, newUser) { success, message ->
                                    isLoading = false
                                    if (success) {
                                        newUser = ""
                                        errorMessage = null
                                    } else {
                                        errorMessage = message
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        enabled = !isLoading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.25f),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(16.dp),
                        elevation = ButtonDefaults.buttonElevation(0.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Text("Add User", fontWeight = FontWeight.Medium)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Delete Group button
                    Button(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFF6B6B).copy(alpha = 1f),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(16.dp),
                        elevation = ButtonDefaults.buttonElevation(0.dp)
                    ) {
                        Text("Delete Group", fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Confirm Delete", color = Color.Black) },
            text = { Text("Are you sure you want to delete this group?", color = Color.Black) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteGroup(currentGroup)
                        closeWithAnimation(scope, onDismiss) { isVisible = false }
                    }
                ) {
                    Text("Delete", color = Color.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = Color.Black)
                }
            },
            containerColor = Color.White
        )
    }
}



fun closeWithAnimation(
    scope: CoroutineScope,
    onDismiss: () -> Unit,
    setVisible: () -> Unit
) {
    scope.launch {
        setVisible()
        delay(60)
        onDismiss()
    }
}

@OptIn(ExperimentalPagerApi::class)
@Composable
fun DashPagerIndicator(
    pagerState: PagerState,
    activeColor: Color = Color(0xFFC8C6F4),
    inactiveColor: Color = Color.Gray,
    dashWidth: Dp = 20.dp,
    dashHeight: Dp = 2.dp,
    spacing: Dp = 6.dp
) {
    Row(
        modifier = Modifier.wrapContentWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(pagerState.pageCount) { index ->
            val isSelected = pagerState.currentPage == index
            Box(
                modifier = Modifier
                    .width(dashWidth)
                    .height(dashHeight)
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) activeColor else inactiveColor)
            )
        }
    }
}

@Composable
fun ProfileDrawerContent(
    navController: NavController,
    onClose: () -> Unit,
    userViewModel: UserViewModel = viewModel(),
    authViewModel: AuthViewModel = viewModel()  // <-- get instance here

) {
    val user = FirebaseAuth.getInstance().currentUser
    val email = user?.email ?: "Unknown"
    var username by remember { mutableStateOf("Loading...")
    }

// Load username on first composition (cached or Firestore)
    LaunchedEffect(Unit) {
        userViewModel.loadUsername { loadedUsername ->
            username = loadedUsername
        }
    }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(300.dp)
            .background(Color.White)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header with avatar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFECECEC)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = username.firstOrNull()?.uppercase() ?: "",
                    color = Color.Black,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = username,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.Black
                )
                Text(email, color = Color.Gray, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(8.dp))
        Divider(color = Color(0xFFE0E0E0), thickness = 1.dp)
        Spacer(Modifier.height(8.dp))

        // Privacy Policy in gray box
        DrawerOptionCard("Privacy Policy") {
            navController.navigate("privacy")
            onClose()
        }

        // Help and Theme side by side inside gray boxes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                DrawerOptionCard("Help") {
                    navController.navigate("help")
                    onClose()
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                DrawerOptionCard("Theme") {
                    navController.navigate("theme")
                    onClose()
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Divider(color = Color(0xFFE0E0E0), thickness = 1.dp)
        Spacer(Modifier.height(8.dp))

        // Other options without gray background
        PlainDrawerOption("Account Deletion") {
            navController.navigate("delete_account")
            onClose()
        }
        PlainDrawerOption("Terms of Service") {
            navController.navigate("terms")
            onClose()
        }
        PlainDrawerOption("Subscription") {
            navController.navigate("subscription")
            onClose()
        }

        Spacer(Modifier.weight(1f))

        // Logout in red text without gray box
        PlainDrawerOption(
            label = "Logout",
            color = Color.Red
        ) {
            // Show loading state or disable the button to prevent multiple clicks
            // You might want to add a loading state here

            try {
                // Method 1: Use the improved signOut method from AuthViewModel (recommended)
                authViewModel.signOut() // This handles FCM token removal internally

                // Clear other ViewModels
                userViewModel.clearCache()

                // Clear any billing-related cached data
                // Note: BillingManager doesn't need explicit cleanup for logout
                // The subscription status will be re-checked when user logs back in

                // Navigate to welcome screen and clear the back stack
                navController.navigate("welcome") {
                    popUpTo(0) { inclusive = true } // Clear entire back stack
                    launchSingleTop = true
                }

                onClose()

            } catch (e: Exception) {
                // Handle any errors during logout
                Log.e("Logout", "Error during logout: ${e.message}", e)

                // Even if there's an error, still try to sign out and navigate
                try {
                    FirebaseAuth.getInstance().signOut()
                    navController.navigate("welcome") {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                    onClose()
                } catch (navError: Exception) {
                    Log.e("Logout", "Navigation error during logout: ${navError.message}")
                }
            }
        }
    }
}

// Same as before for gray box style
@Composable
fun DrawerOptionCard(
    label: String,
    color: Color = Color.Black,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFF5F5F5))  // Gray background
            .clickable { onClick() }
            .padding(vertical = 14.dp, horizontal = 16.dp)
    ) {
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

// New composable for plain text options without background box
@Composable
fun PlainDrawerOption(
    label: String,
    color: Color = Color.Black,
    onClick: () -> Unit
) {
    Text(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 14.dp, horizontal = 16.dp),
        text = label,
        color = color,
        style = MaterialTheme.typography.bodyLarge
    )
}


