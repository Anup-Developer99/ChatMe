package com.anup.chatme

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private val BG = Color(0xFF0B1020)
private val CARD = Color(0xFF151E31)
private val CARD_SOFT = Color(0xFF1B2740)
private val ACCENT = Color(0xFF8B7CFF)
private val ACCENT_BRIGHT = Color(0xFFB2A8FF)
private val MINT = Color(0xFF69E0C1)
private val MUTED = Color(0xFFAAB6CC)
private val OUTLINE = Color(0xFF2A3852)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Firebase is configured by the Google Services plugin from
        // app/google-services.json. This is a safe fallback if auto-init
        // has not run yet.
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(this)
        }
        setContent { ChatMeApp() }
    }
}

private data class Person(val uid: String, val username: String)
private data class ChatLine(val id: String, val senderId: String, val sender: String, val text: String)

@Composable
private fun ChatMeApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (FirebaseApp.getApps(context).isEmpty()) {
    MaterialTheme(colorScheme = darkColorScheme(primary = ACCENT, onPrimary = Color.White, secondary = MINT, background = BG, onBackground = Color.White, surface = CARD, onSurface = Color.White, surfaceVariant = CARD_SOFT, onSurfaceVariant = MUTED, outline = OUTLINE)) {
            Surface(Modifier.fillMaxSize(), color = BG) {
                Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ChatMe", fontSize = 42.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Spacer(Modifier.height(16.dp))
                    Text("Firebase configuration is not connected yet.", color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text("Firebase could not initialize. Verify app/google-services.json matches com.anup.chatme, then rebuild.", color = MUTED)
                }
            }
        }
        return
    }
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf("welcome") }
    var uid by remember { mutableStateOf(auth.currentUser?.uid.orEmpty()) }
    var myName by remember { mutableStateOf("") }
    var nameInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var loginEmail by remember { mutableStateOf("") }
    var loginPassword by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("Community") }
    var peer by remember { mutableStateOf<Person?>(null) }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var people by remember { mutableStateOf(listOf<Person>()) }
    var friends by remember { mutableStateOf(listOf<Person>()) }
    var requests by remember { mutableStateOf(listOf<Person>()) }
    var community by remember { mutableStateOf(listOf<ChatLine>()) }
    var direct by remember { mutableStateOf(listOf<ChatLine>()) }
    var subscriptions by remember { mutableStateOf(listOf<ListenerRegistration>()) }
    var directSubscription by remember { mutableStateOf<ListenerRegistration?>(null) }

    fun stop() {
        subscriptions.forEach { it.remove() }
        subscriptions = emptyList()
        directSubscription?.remove()
        directSubscription = null
    }
    fun load() {
        stop()
        val req = db.collection("users").document(uid).collection("requests")
            .whereEqualTo("status", "pending").addSnapshotListener { snap, err ->
                if (err != null) { notice = err.localizedMessage ?: "Requests unavailable"; return@addSnapshotListener }
                requests = snap?.documents?.map { Person(it.id, it.getString("fromUsername").orEmpty()) } ?: emptyList()
            }
        val fr = db.collection("users").document(uid).collection("friends").addSnapshotListener { snap, err ->
            if (err != null) { notice = err.localizedMessage ?: "Friends unavailable"; return@addSnapshotListener }
            val ids = snap?.documents?.map { it.id } ?: emptyList()
            friends = friends.filter { ids.contains(it.uid) }
            ids.forEach { id ->
                db.collection("users").document(id).get().addOnSuccessListener { doc ->
                    if (doc.exists()) friends = (friends.filterNot { it.uid == id } + Person(id, doc.getString("username").orEmpty())).sortedBy { it.username }
                }
            }
        }
        val cm = db.collection("communityMessages").orderBy("createdAt", Query.Direction.ASCENDING).limitToLast(150)
            .addSnapshotListener { snap, err ->
                if (err != null) { notice = err.localizedMessage ?: "Community unavailable"; return@addSnapshotListener }
                community = snap?.documents?.map { ChatLine(it.id, it.getString("senderId").orEmpty(), it.getString("senderName").orEmpty(), it.getString("text").orEmpty()) } ?: emptyList()
            }
        subscriptions = listOf(req, fr, cm)
    }
    fun openChat(person: Person) {
        peer = person
        tab = "Direct"
        val chatId = listOf(uid, person.uid).sorted().joinToString("_")
        val listener = db.collection("chats").document(chatId).collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING).limitToLast(200)
            .addSnapshotListener { snap, err ->
                if (err != null) { notice = err.localizedMessage ?: "Chat unavailable"; return@addSnapshotListener }
                direct = snap?.documents?.map { ChatLine(it.id, it.getString("senderId").orEmpty(), it.getString("senderName").orEmpty(), it.getString("text").orEmpty()) } ?: emptyList()
            }
        directSubscription?.remove()
        directSubscription = listener
    }
    fun send() {
        val body = draft.trim()
        if (body.isEmpty()) return
        val data = mapOf("text" to body, "senderId" to uid, "senderName" to myName, "createdAt" to FieldValue.serverTimestamp())
        val ref = if (peer == null) db.collection("communityMessages") else {
            val chatId = listOf(uid, peer!!.uid).sorted().joinToString("_")
            db.collection("chats").document(chatId).collection("messages")
        }
        ref.add(data).addOnSuccessListener { draft = "" }.addOnFailureListener { notice = it.localizedMessage ?: "Send failed." }
    }

    LaunchedEffect(Unit) {
        val existingUser = auth.currentUser ?: return@LaunchedEffect
        uid = existingUser.uid
        try {
            val profile = db.collection("users").document(existingUser.uid).get().await()
            if (profile.exists()) {
                myName = profile.getString("username").orEmpty()
                page = "home"
                load()
            } else {
                page = "username"
            }
        } catch (e: Exception) {
            notice = e.localizedMessage ?: "Could not restore your account. Check your internet connection."
            page = "username"
        }
    }

    DisposableEffect(Unit) {
        onDispose { stop() }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = ACCENT, background = BG, surface = CARD)) {
        Surface(Modifier.fillMaxSize(), color = BG) {
            if (page != "home") {
                Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0A1020), Color(0xFF171B38), Color(0xFF111A2B)))).padding(horizontal = 25.dp, vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(76.dp).background(Brush.linearGradient(listOf(ACCENT, Color(0xFF5D55C8))), RoundedCornerShape(26.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Forum, contentDescription = null, tint = Color.White, modifier = Modifier.size(37.dp))
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("ChatMe", fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, letterSpacing = (-1).sp)
                    Text("YOUR SPACE TO CONNECT", color = ACCENT_BRIGHT, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(34.dp))
                    Text(when (page) { "welcome" -> "Good conversations.\nBetter connections."; "login" -> "Welcome\nback."; "account" -> "Secure your\nChatMe account."; else -> "Create your\nChatMe identity." }, fontSize = 29.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Text(notice.ifBlank { when (page) { "welcome" -> "A simple place to catch up with friends and your community."; "login" -> "Sign in with the email and password linked to your account."; "account" -> "Add an email and password so you can sign in again after logging out."; else -> "Choose a unique username to get started." } }, color = MUTED, fontSize = 14.sp, lineHeight = 21.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(26.dp))
                    when (page) {
                        "welcome" -> {
                            Button(onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        val current = auth.currentUser
                                        if (current != null) {
                                            val profile = db.collection("users").document(current.uid).get().await()
                                            if (profile.exists()) {
                                                uid = current.uid
                                                myName = profile.getString("username").orEmpty()
                                                page = "home"
                                                load()
                                            } else page = "username"
                                        } else page = "username"
                                    } catch (e: Exception) {
                                        notice = e.localizedMessage ?: "Could not check your saved account."
                                    }
                                    busy = false
                                }
                            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                Text(if (busy) "CHECKING ACCOUNT…" else "GET STARTED")
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(onClick = { notice = ""; page = "login" }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.LockOpen, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("LOGIN WITH PASSWORD")
                            }
                        }
                        "login" -> {
                            OutlinedTextField(value = loginEmail, onValueChange = { loginEmail = it.trim() }, modifier = Modifier.fillMaxWidth(), label = { Text("Email address") }, leadingIcon = { Icon(Icons.Default.Email, null) }, singleLine = true, shape = RoundedCornerShape(16.dp))
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(value = loginPassword, onValueChange = { loginPassword = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Password") }, leadingIcon = { Icon(Icons.Default.Lock, null) }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), shape = RoundedCornerShape(16.dp))
                            Spacer(Modifier.height(14.dp))
                            Button(enabled = loginEmail.contains("@") && loginPassword.isNotEmpty() && !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    notice = ""
                                    try {
                                        val user = auth.signInWithEmailAndPassword(loginEmail.trim(), loginPassword).await().user
                                            ?: error("Login failed. Please try again.")
                                        val profile = db.collection("users").document(user.uid).get().await()
                                        if (!profile.exists()) {
                                            auth.signOut()
                                            error("Account profile was not found. Contact support before creating another account.")
                                        }
                                        uid = user.uid
                                        myName = profile.getString("username").orEmpty()
                                        page = "home"
                                        loginPassword = ""
                                        load()
                                    } catch (e: Exception) {
                                        notice = e.localizedMessage ?: "Login failed. Check your email and password."
                                    }
                                    busy = false
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "SIGNING IN…" else "LOGIN") }
                            TextButton(onClick = { page = "username"; notice = ""; nameInput = "" }) { Text("New here? Create an account") }
                        }
                        "account" -> {
                            OutlinedTextField(value = emailInput, onValueChange = { emailInput = it.trim() }, modifier = Modifier.fillMaxWidth(), label = { Text("Email address") }, leadingIcon = { Icon(Icons.Default.Email, null) }, singleLine = true, shape = RoundedCornerShape(16.dp))
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(value = passwordInput, onValueChange = { passwordInput = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Create password (6+ characters)") }, leadingIcon = { Icon(Icons.Default.Lock, null) }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), shape = RoundedCornerShape(16.dp))
                            Spacer(Modifier.height(14.dp))
                            Button(enabled = emailInput.contains("@") && passwordInput.length >= 6 && !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    notice = ""
                                    try {
                                        val current = auth.currentUser ?: error("Your session expired. Please log in again.")
                                        val credential = EmailAuthProvider.getCredential(emailInput.trim(), passwordInput)
                                        current.linkWithCredential(credential).await()
                                        passwordInput = ""
                                        emailInput = ""
                                        notice = "Account secured. You can now log in with your email and password."
                                        page = "home"
                                    } catch (e: Exception) {
                                        notice = when {
                                            e.message?.contains("already in use", ignoreCase = true) == true -> "This email is already linked to another account. Try a different email."
                                            e.message?.contains("credential is already", ignoreCase = true) == true -> "These login details are already linked to another account."
                                            else -> e.localizedMessage ?: "Could not secure your account."
                                        }
                                    }
                                    busy = false
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "SECURING ACCOUNT…" else "SAVE EMAIL & PASSWORD") }
                            Text("Your existing username, friends and chats stay on this account.", color = MUTED, fontSize = 12.sp, lineHeight = 18.sp)
                        }
                        else -> {
                            OutlinedTextField(value = nameInput, onValueChange = { nameInput = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(20) }, modifier = Modifier.fillMaxWidth(), label = { Text("Unique username") }, leadingIcon = { Icon(Icons.Default.AlternateEmail, contentDescription = null) }, supportingText = { Text("3–20 characters · letters, numbers or underscore") }, singleLine = true, shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ACCENT, focusedLabelColor = ACCENT, cursorColor = ACCENT, unfocusedBorderColor = OUTLINE))
                            Button(enabled = nameInput.length >= 3 && !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        val user = auth.currentUser ?: auth.signInAnonymously().await().user ?: error("Authentication failed.")
                                        val normalized = nameInput.trim().lowercase()
                                        val userRef = db.collection("users").document(user.uid)
                                        val nameRef = db.collection("usernames").document(normalized)
                                        db.runTransaction { tx ->
                                            check(!tx.get(userRef).exists()) { "This device already has an account. Tap GET STARTED to continue with your saved username." }
                                            check(!tx.get(nameRef).exists()) { "Username is already taken. Choose a different username." }
                                            tx.set(nameRef, mapOf("uid" to user.uid))
                                            tx.set(userRef, mapOf("uid" to user.uid, "username" to normalized, "usernameLower" to normalized, "createdAt" to FieldValue.serverTimestamp()))
                                        }.await()
                                        uid = user.uid; myName = normalized; page = "home"; notice = ""; load()
                                    } catch (e: Exception) { notice = e.localizedMessage ?: "Registration failed." }
                                    busy = false
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "CREATING…" else "CREATE ACCOUNT") }
                        }
                    }
                    if (page != "welcome") TextButton(onClick = { page = if (page == "account") "home" else "welcome"; notice = "" }) { Text(if (page == "account") "Back to ChatMe" else "Back") }
                }
            } else {
                Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1120), BG))).padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(46.dp).background(Brush.linearGradient(listOf(ACCENT, Color(0xFF5D55C8))), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Forum, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                            Column {
                                Text("ChatMe", fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, letterSpacing = (-0.6).sp)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(6.dp).background(MINT, RoundedCornerShape(50.dp)))
                                    Spacer(Modifier.width(6.dp))
                                    Text("@$myName  ·  ACTIVE", color = MUTED, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(onClick = { notice = ""; page = "account" }, modifier = Modifier.background(CARD, RoundedCornerShape(14.dp))) {
                                Icon(Icons.Default.Security, contentDescription = "Secure account", tint = MINT)
                            }
                            IconButton(onClick = { stop(); auth.signOut(); uid = ""; myName = ""; peer = null; page = "welcome"; loginEmail = ""; loginPassword = "" }, modifier = Modifier.background(CARD, RoundedCornerShape(14.dp))) {
                                Icon(Icons.Default.Logout, contentDescription = "Sign out", tint = MUTED)
                            }
                        }
                    }
                    HorizontalDivider(color = OUTLINE, thickness = 1.dp)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Community", "Friends", "Search").forEach { label ->
                            val selected = tab == label
                            val icon = when (label) { "Community" -> Icons.Default.Group; "Friends" -> Icons.Default.Person; else -> Icons.Default.Search }
                            FilterChip(selected = selected, onClick = { tab = label; peer = null; directSubscription?.remove(); directSubscription = null; direct = emptyList() },
                                label = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp)) },
                                shape = RoundedCornerShape(14.dp),
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF322B68), selectedLabelColor = Color.White, selectedLeadingIconColor = ACCENT_BRIGHT, containerColor = CARD, labelColor = MUTED, iconColor = MUTED),
                                border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selected, borderColor = OUTLINE, selectedBorderColor = ACCENT.copy(alpha = 0.65f)))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    when (tab) {
                        "Search" -> {
                            OutlinedTextField(search, { value ->
                                search = value
                                val term = value.trim().removePrefix("@").lowercase()
                                if (term.length >= 2) db.collection("users").orderBy("usernameLower").startAt(term).endAt(term + "\uf8ff").limit(12).get()
                                    .addOnSuccessListener { result -> people = result.documents.filter { it.id != uid }.map { Person(it.id, it.getString("username").orEmpty()) } }
                                    .addOnFailureListener { notice = it.localizedMessage ?: "Search failed." }
                                else people = emptyList()
                            }, modifier = Modifier.fillMaxWidth(), label = { Text("Search username") }, singleLine = true)
                            LazyColumn { items(people) { person ->
                                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("@" + person.username)
                                    TextButton(onClick = {
                                        db.collection("users").document(person.uid).collection("requests").document(uid)
                                            .set(mapOf("fromUid" to uid, "fromUsername" to myName, "status" to "pending", "createdAt" to FieldValue.serverTimestamp()))
                                            .addOnSuccessListener { notice = "Friend request sent." }
                                            .addOnFailureListener { notice = it.localizedMessage ?: "Request failed." }
                                    }) { Icon(Icons.Default.PersonAdd, null); Text(" Add") }
                                }
                                HorizontalDivider()
                            } }
                        }
                        "Friends" -> {
                            Text("FRIEND REQUESTS (" + requests.size + ")", color = ACCENT, fontWeight = FontWeight.Bold)
                            LazyColumn(Modifier.weight(1f, false)) { items(requests) { request ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("@" + request.username)
                                    TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                val batch = db.batch()
                                                val requestRef = db.collection("users").document(uid)
                                                    .collection("requests").document(request.uid)
                                                val myFriendRef = db.collection("users").document(uid)
                                                    .collection("friends").document(request.uid)
                                                val theirFriendRef = db.collection("users").document(request.uid)
                                                    .collection("friends").document(uid)
                                                val chatId = listOf(uid, request.uid).sorted().joinToString("_")
                                                val chatRef = db.collection("chats").document(chatId)
                                                batch.update(requestRef, "status", "accepted")
                                                batch.set(myFriendRef, mapOf("since" to FieldValue.serverTimestamp()))
                                                batch.set(theirFriendRef, mapOf("since" to FieldValue.serverTimestamp()))
                                                batch.set(chatRef, mapOf(
                                                    "members" to listOf(uid, request.uid).sorted(),
                                                    "createdAt" to FieldValue.serverTimestamp()
                                                ))
                                                batch.commit().await()
                                                notice = "Friend request accepted."
                                            } catch (e: Exception) {
                                                notice = e.localizedMessage ?: "Could not accept request."
                                            }
                                        }
                                    }) { Icon(Icons.Default.Check, null); Text(" Accept") }
                                }
                            } }
                            HorizontalDivider()
                            Text("YOUR FRIENDS", color = ACCENT, fontWeight = FontWeight.Bold)
                            LazyColumn { items(friends) { friend -> TextButton(onClick = { openChat(friend) }, modifier = Modifier.fillMaxWidth()) { Text("@" + friend.username + " · Open chat") } } }
                        }
                        else -> {
                            Row(
                                Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xFF24234B), Color(0xFF18283A))), RoundedCornerShape(18.dp)).padding(15.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(9.dp).background(MINT, RoundedCornerShape(50)))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(if (peer == null) "COMMUNITY LOUNGE" else "DIRECT MESSAGE", color = ACCENT_BRIGHT, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, letterSpacing = 0.8.sp)
                                    Text(if (peer == null) "Everyone can join the conversation" else "Chatting with @" + peer!!.username, color = MUTED, fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = OUTLINE, thickness = 1.dp)
                            val lines = if (peer == null) community else direct
                            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
                                items(lines, key = { it.id }) { line ->
                                    AnimatedVisibility(visible = true, enter = fadeIn(animationSpec = tween(180)) + slideInVertically(initialOffsetY = { it / 5 }, animationSpec = tween(180))) {
                                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).animateContentSize(), horizontalArrangement = if (line.senderId == uid) Arrangement.End else Arrangement.Start) {
                                        Column(Modifier.widthIn(max = 310.dp).background(
                                                    if (line.senderId == uid) Brush.linearGradient(listOf(Color(0xFF7568F2), Color(0xFF4C42B2)))
                                                    else Brush.linearGradient(listOf(Color(0xFF202D45), Color(0xFF182338))),
                                                    RoundedCornerShape(
                                                        topStart = 16.dp, topEnd = 16.dp,
                                                        bottomStart = if (line.senderId == uid) 16.dp else 5.dp,
                                                        bottomEnd = if (line.senderId == uid) 5.dp else 16.dp
                                                    )
                                                ).padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Text(if (line.senderId == uid) "YOU" else "@" + line.sender,
                                                color = if (line.senderId == uid) Color(0xFFE3DFFF) else MINT,
                                                fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.65.sp)
                                            Spacer(Modifier.height(3.dp))
                                            Text(line.text, color = Color(0xFFF7F7FF), fontSize = 14.sp, lineHeight = 21.sp)
                                        }
                                    }
                                    }
                                }
                            }
                            HorizontalDivider(color = Color(0xFF303A55), thickness = 1.dp)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = draft, onValueChange = { draft = it.take(2000) }, modifier = Modifier.weight(1f),
                                    placeholder = { Text("Write a message…", color = MUTED) },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = MUTED, modifier = Modifier.size(18.dp)) },
                                    maxLines = 4, shape = RoundedCornerShape(18.dp),
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ACCENT, unfocusedBorderColor = OUTLINE, focusedContainerColor = CARD, unfocusedContainerColor = CARD, cursorColor = ACCENT))
                                Spacer(Modifier.width(8.dp))
                                FilledIconButton(onClick = { send() }, enabled = draft.isNotBlank(), modifier = Modifier.size(52.dp),
                                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = ACCENT, contentColor = Color.White, disabledContainerColor = CARD_SOFT, disabledContentColor = MUTED)) {
                                    Icon(Icons.Default.Send, contentDescription = "Send message")
                                }
                            }
                        }
                    }
                    if (notice.isNotBlank()) TextButton(onClick = { notice = "" }) { Text(notice, color = MUTED) }
                }
            }
        }
    }
}
