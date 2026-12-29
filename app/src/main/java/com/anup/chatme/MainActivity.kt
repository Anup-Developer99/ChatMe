package com.anup.chatme

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initFirebase()
        setContent { ChatMeApp() }
    }
    private fun initFirebase() {
        if (FirebaseApp.getApps(this).isNotEmpty()) return
        val key = BuildConfig.FIREBASE_API_KEY
        val project = BuildConfig.FIREBASE_PROJECT_ID
        val appId = BuildConfig.FIREBASE_APP_ID
        if (key.isBlank() || project.isBlank() || appId.isBlank()) return
        FirebaseApp.initializeApp(this, FirebaseOptions.Builder()
            .setApiKey(key).setApplicationId(appId).setProjectId(project)
            .setGcmSenderId(BuildConfig.FIREBASE_MESSAGING_SENDER_ID).build())
    }
}

@Composable
private fun ChatMeApp() {
    var page by remember { mutableStateOf("welcome") }
    var code by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Private real-time messaging") }
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8B7CFF))) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF080B14), Color(0xFF17142C)))).padding(24.dp), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("ChatMe", fontSize = 42.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text("PRIVATE REAL-TIME NETWORK", color = Color(0xFF9B91FF))
                Text(if (page == "welcome") "Conversations\nwithout limits." else if (page == "password") "Private access." else "Choose your identity.", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text(message, color = Color(0xFFB8BED0))
                when (page) {
                    "welcome" -> Button(onClick = { page = "password" }, modifier = Modifier.fillMaxWidth()) { Text("ENTER CHATME") }
                    "password" -> {
                        OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Access code") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                        Button(onClick = { message = "Waiting for secure Firebase configuration." }, modifier = Modifier.fillMaxWidth()) { Text("UNLOCK CHATME") }
                    }
                    else -> {
                        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Unique username") }, singleLine = true)
                        Button(onClick = { message = "Account registration is not connected yet." }, modifier = Modifier.fillMaxWidth()) { Text("CREATE ACCOUNT") }
                    }
                }
            }
        }
    }
}
