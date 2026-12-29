package com.anup.chatme

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private val BG = Color(0xFF080B14)
private val CARD = Color(0xFF141B2D)
private val ACCENT = Color(0xFF9585FF)
private val MUTED = Color(0xFFABB4C8)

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
    MaterialTheme(colorScheme = darkColorScheme(primary = ACCENT, background = BG, surface = CARD)) {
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
                Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(BG, Color(0xFF1D1738)))).padding(25.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text("ChatMe", fontSize = 43.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Text("PRIVATE REAL-TIME NETWORK", color = ACCENT, fontSize = 11.sp)
                    Spacer(Modifier.height(28.dp))
                    Text(if (page == "welcome") "Conversations\nwithout limits." else "Choose your identity.",
                        fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Text(notice.ifBlank { "Find your people and talk in real time." }, color = MUTED)
                    Spacer(Modifier.height(22.dp))
                    when (page) {
                        "welcome" -> Button(onClick = {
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
                        else -> {
                            OutlinedTextField(nameInput, { nameInput = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(20) }, label = { Text("Unique username") }, singleLine = true)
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
                    if (page != "welcome") TextButton(onClick = { page = "welcome" }) { Text("Back") }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(15.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column { Text("ChatMe", fontSize = 27.sp, fontWeight = FontWeight.Black); Text("@" + myName + " · LIVE", color = ACCENT, fontSize = 12.sp) }
                        IconButton(onClick = { stop(); auth.signOut(); uid = ""; myName = ""; peer = null; page = "welcome" }) {
                            Icon(Icons.Default.Logout, contentDescription = "Sign out", tint = MUTED)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = Color(0xFF303A55), thickness = 1.dp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Community", "Friends", "Search").forEach { label ->
                            FilterChip(selected = tab == label, onClick = {
                                tab = label
                                peer = null
                                directSubscription?.remove()
                                directSubscription = null
                                direct = emptyList()
                            }, label = { Text(label) })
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
                                Modifier.fillMaxWidth().background(Color(0xFF171D31), RoundedCornerShape(14.dp)).padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(9.dp).background(Color(0xFF5DE2B5), RoundedCornerShape(50)))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(if (peer == null) "COMMUNITY LOUNGE" else "DIRECT MESSAGE", color = ACCENT, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(if (peer == null) "Everyone can join the conversation" else "Chatting with @" + peer!!.username, color = MUTED, fontSize = 11.sp)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = Color(0xFF303A55), thickness = 1.dp)
                            val lines = if (peer == null) community else direct
                            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
                                items(lines, key = { it.id }) { line ->
                                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        horizontalArrangement = if (line.senderId == uid) Arrangement.End else Arrangement.Start) {
                                        Column(
                                            Modifier.widthIn(max = 300.dp)
                                                .background(
                                                    if (line.senderId == uid) Brush.linearGradient(listOf(Color(0xFF5140A8), Color(0xFF30265F)))
                                                    else Brush.linearGradient(listOf(Color(0xFF202A40), Color(0xFF182235))),
                                                    RoundedCornerShape(
                                                        topStart = 16.dp, topEnd = 16.dp,
                                                        bottomStart = if (line.senderId == uid) 16.dp else 5.dp,
                                                        bottomEnd = if (line.senderId == uid) 5.dp else 16.dp
                                                    )
                                                ).padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Text(if (line.senderId == uid) "YOU" else "@" + line.sender,
                                                color = if (line.senderId == uid) Color(0xFFD7CEFF) else Color(0xFF70DCCB),
                                                fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.height(3.dp))
                                            Text(line.text, color = Color.White, fontSize = 14.sp)
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = Color(0xFF303A55), thickness = 1.dp)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(draft, { draft = it.take(2000) },
                                    modifier = Modifier.weight(1f), placeholder = { Text("Message…") },
                                    maxLines = 4, shape = RoundedCornerShape(18.dp))
                                Spacer(Modifier.width(8.dp))
                                FilledIconButton(onClick = { send() }, enabled = draft.isNotBlank(),
                                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = ACCENT, contentColor = Color.White)) {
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
