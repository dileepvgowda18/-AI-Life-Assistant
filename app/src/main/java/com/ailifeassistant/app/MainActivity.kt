package com.ailifeassistant.app

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.util.Log
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.ailifeassistant.app.ui.theme.AILifeAssistantTheme
import com.ailifeassistant.app.network.BackendRepository
import com.ailifeassistant.app.network.ChatResult
import kotlinx.coroutines.launch
import java.util.Locale

private data class VoiceLanguage(
    val name: String,
    val localeTag: String
)

private val voiceLanguages = listOf(
    VoiceLanguage("English", "en-US"),
    VoiceLanguage("Hindi", "hi-IN"),
    VoiceLanguage("Kannada", "kn-IN"),
    VoiceLanguage("Tamil", "ta-IN"),
    VoiceLanguage("Telugu", "te-IN"),
    VoiceLanguage("Malayalam", "ml-IN")
)

private fun speechErrorMessage(errorCode: Int): String =
    when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone error. Check that it is working."
        SpeechRecognizer.ERROR_CLIENT -> "Voice recognition stopped unexpectedly."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK ->
            "Network error. Check your internet connection."
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "The voice request timed out. Please try again."
        SpeechRecognizer.ERROR_NO_MATCH ->
            "No speech was recognized. Please try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "Speech recognition is busy. Please try again."
        SpeechRecognizer.ERROR_SERVER ->
            "The speech recognition service had an error."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "No speech detected. Tap the microphone and speak again."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
            "The selected language is not supported by speech recognition."
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "The selected language is unavailable. Install or select another language."
        else -> "Speech recognition failed with error code $errorCode."
    }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            AILifeAssistantTheme {
                AssistantHomeScreen()
            }
        }
    }
}

private const val VOICE_LOG_TAG = "AILifeAssistantVoice"

@Composable
fun AssistantHomeScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var message by remember { mutableStateOf("") }
    var response by remember {
        mutableStateOf("Hello! I'm your AI Life Assistant. How can I help you today?")
    }
    var selectedLanguage by remember { mutableStateOf(voiceLanguages.first()) }
    var voiceStatus by remember { mutableStateOf("Tap the microphone to speak") }
    var isListening by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsStatus by remember { mutableStateOf("") }
    var isSpeaking by remember { mutableStateOf(false) }
    var startListeningAfterPermission by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var fallbackAttempted by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val backendRepository = remember { BackendRepository() }

    val actions = listOf(
        "Gmail" to Icons.Default.Email,
        "Maps" to Icons.Default.LocationOn,
        "Calendar" to Icons.Default.DateRange,
        "Reminders" to Icons.Default.Notifications,
        "Documents" to Icons.Default.Description,
        "Settings" to Icons.Default.Settings
    )

    val speechRecognizer = remember(context) {
        val available = SpeechRecognizer.isRecognitionAvailable(context)
        Log.i(
            VOICE_LOG_TAG,
            "SpeechRecognizer available=$available package=" +
                context.packageName
        )
        if (available) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            null
        }
    }

    val textToSpeech = remember(context) {
        TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (status != TextToSpeech.SUCCESS) {
                ttsStatus = "Speech output is unavailable on this device."
            }
        }
    }

    fun sendRecognizedMessage(recognizedText: String) {
        val sentMessage = recognizedText.trim()
        if (sentMessage.isBlank()) {
            response = "Please speak a message first."
            return
        }
        if (isLoading) return

        isLoading = true
        response = "Thinking..."
        coroutineScope.launch {
            val result = backendRepository.sendMessage(sentMessage)
            isLoading = false
            response = when (result) {
                is ChatResult.Success -> result.response
                is ChatResult.Failure -> result.message
            }
            if (result is ChatResult.Success) {
                message = ""
            }
        }
    }

    val googleSpeechFallbackLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        fallbackAttempted = false
        isListening = false
        isProcessing = false
        val extras = result.data?.extras
        val extraKeys = extras?.keySet()?.joinToString(separator = ",").orEmpty()

        Log.i(
            VOICE_LOG_TAG,
            "Google fallback result: resultCode=${result.resultCode}, " +
                "intentData=${result.data != null}, extrasAvailable=${extras != null}, " +
                "extraKeys=$extraKeys"
        )

        if (result.resultCode != Activity.RESULT_OK) {
            voiceStatus = if (result.resultCode == Activity.RESULT_CANCELED) {
                "Voice input was cancelled."
            } else {
                "Voice input ended without a result (code ${result.resultCode})."
            }
            Log.w(
                VOICE_LOG_TAG,
                "Google speech fallback did not return OK; resultCode=${result.resultCode}"
            )
            return@rememberLauncherForActivityResult
        }

        val recognizedResults =
            result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?: extras?.getStringArrayList(RecognizerIntent.EXTRA_RESULTS)
                .orEmpty()
        val fallbackText = recognizedResults.firstOrNull().orEmpty()

        Log.i(
            VOICE_LOG_TAG,
            "Google fallback transcript result: resultCount=${recognizedResults.size}, " +
                "transcriptLength=${fallbackText.length}"
        )
        if (fallbackText.isBlank()) {
            voiceStatus = "No speech was recognized. Please try again."
        } else {
            message = fallbackText
            voiceStatus = "Recognized: $fallbackText"
            sendRecognizedMessage(fallbackText)
        }
    }

    fun launchGoogleSpeechFallback(reason: String) {
        if (fallbackAttempted) {
            Log.w(
                VOICE_LOG_TAG,
                "Fallback suppressed because it was already attempted; reason=$reason"
            )
            return
        }

        val fallbackIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLanguage.localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, selectedLanguage.localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to AI Life Assistant")
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }

        val resolvedActivities =
            context.packageManager.queryIntentActivities(fallbackIntent, 0)
        val resolvedPackages =
            resolvedActivities.joinToString { resolveInfo ->
                "${resolveInfo.activityInfo.packageName}/${resolveInfo.activityInfo.name}"
            }
        val defaultResolve =
            context.packageManager.resolveActivity(fallbackIntent, 0)
        Log.i(
            VOICE_LOG_TAG,
            "Fallback resolution reason=$reason locale=${selectedLanguage.localeTag} " +
                "resolvedCount=${resolvedActivities.size} matches=$resolvedPackages " +
                "default=${defaultResolve?.activityInfo?.packageName}/${defaultResolve?.activityInfo?.name}"
        )

        if (resolvedActivities.isEmpty() && defaultResolve == null) {
            isListening = false
            isProcessing = false
            voiceStatus =
                "Speech recognition interface is unavailable. Update Google app or Google Voice services."
            Log.e(
                VOICE_LOG_TAG,
                "No ACTION_RECOGNIZE_SPEECH activity is visible; " +
                    "resolvedCount=0 matches=$resolvedPackages"
            )
            return
        }

        fallbackAttempted = true
        isListening = false
        isProcessing = false
        voiceStatus = "Opening Google voice input..."
        Log.i(
            VOICE_LOG_TAG,
            "Speech fallback launch: locale=${selectedLanguage.localeTag}, reason=$reason, " +
                "defaultPackage=${defaultResolve?.activityInfo?.packageName}"
        )
        try {
            googleSpeechFallbackLauncher.launch(fallbackIntent)
        } catch (exception: ActivityNotFoundException) {
            fallbackAttempted = false
            isListening = false
            isProcessing = false
            voiceStatus =
                "The voice recognition interface could not be opened. Update Google Voice services."
            Log.e(
                VOICE_LOG_TAG,
                "Speech fallback launch failed with ActivityNotFoundException",
                exception
            )
        } catch (exception: Exception) {
            fallbackAttempted = false
            isListening = false
            isProcessing = false
            voiceStatus =
                "Unable to open voice recognition: ${exception.javaClass.simpleName}"
            Log.e(
                VOICE_LOG_TAG,
                "Speech fallback launch failed; exception=${exception.javaClass.simpleName}",
                exception
            )
        }
    }

    DisposableEffect(speechRecognizer, textToSpeech, lifecycleOwner) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                speechRecognizer?.cancel()
                textToSpeech.stop()
                isListening = false
                isProcessing = false
            }
            if (event == Lifecycle.Event.ON_DESTROY) {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
                textToSpeech.stop()
                textToSpeech.shutdown()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            textToSpeech.stop()
            textToSpeech.shutdown()
        }
    }

    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                Log.i(
                    VOICE_LOG_TAG,
                    "Recognition ready for locale=${selectedLanguage.localeTag}"
                )
                isListening = true
                isProcessing = false
                voiceStatus = "Listening..."
            }

            override fun onBeginningOfSpeech() {
                Log.i(VOICE_LOG_TAG, "Beginning of speech")
                isListening = true
                voiceStatus = "Listening..."
            }

            override fun onRmsChanged(rmsdB: Float) {
                Log.v(VOICE_LOG_TAG, "Microphone RMS=$rmsdB")
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                Log.i(VOICE_LOG_TAG, "End of speech")
                isListening = false
                isProcessing = true
                voiceStatus = "Processing speech..."
            }

            override fun onError(error: Int) {
                Log.e(
                    VOICE_LOG_TAG,
                    "Recognition error=$error (${speechErrorMessage(error)}) " +
                        "locale=${selectedLanguage.localeTag}"
                )
                isListening = false
                isProcessing = false
                voiceStatus = "${speechErrorMessage(error)} (Android error $error)"
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    SpeechRecognizer.ERROR_CLIENT,
                    SpeechRecognizer.ERROR_AUDIO,
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                        launchGoogleSpeechFallback("error=$error")
                    }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                val partialText =
                    partialResults
                        ?.getStringArrayList(RecognizerIntent.EXTRA_RESULTS)
                        ?.firstOrNull()
                Log.i(
                    VOICE_LOG_TAG,
                    "Partial results count=${partialResults?.getStringArrayList(RecognizerIntent.EXTRA_RESULTS)?.size ?: 0} " +
                        "textLength=${partialText?.length ?: 0}"
                )
                if (!partialText.isNullOrBlank()) {
                    message = partialText
                    isProcessing = true
                    voiceStatus = "Processing: $partialText"
                }
            }

            override fun onResults(results: Bundle?) {
                val recognizedResults =
                    results?.getStringArrayList(RecognizerIntent.EXTRA_RESULTS).orEmpty()
                val recognizedText = recognizedResults.firstOrNull().orEmpty()
                Log.i(
                    VOICE_LOG_TAG,
                    "Final recognition results=${recognizedResults.size} " +
                        "textLength=${recognizedText.length} " +
                        "locale=${selectedLanguage.localeTag}"
                )
                if (recognizedText.isNotBlank()) {
                    message = recognizedText
                    voiceStatus = "Recognized: $recognizedText"
                    sendRecognizedMessage(recognizedText)
                } else {
                    voiceStatus =
                        "No speech was recognized. Please try again. (empty Android result bundle)"
                    launchGoogleSpeechFallback("empty-results")
                }
                isListening = false
                isProcessing = false
            }
        })

        onDispose {
            speechRecognizer?.cancel()
        }
    }

    textToSpeech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            isSpeaking = true
            ttsStatus = "Speaking..."
        }

        override fun onDone(utteranceId: String?) {
            isSpeaking = false
            ttsStatus = ""
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            isSpeaking = false
            ttsStatus = "Unable to play the response."
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            isSpeaking = false
            ttsStatus = "Unable to play the response."
        }
    })

    fun speakResponse() {
        if (!ttsReady) {
            ttsStatus = "Speech output is unavailable or still loading."
            return
        }
        val localeResult = textToSpeech.setLanguage(Locale.forLanguageTag(selectedLanguage.localeTag))
        if (localeResult == TextToSpeech.LANG_MISSING_DATA ||
            localeResult == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            ttsStatus =
                "${selectedLanguage.name} speech output is not installed on this device."
            return
        }
        textToSpeech.speak(
            response,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "assistant-response"
        )
    }

    val startListening: () -> Unit = {
        fallbackAttempted = false
        val available = SpeechRecognizer.isRecognitionAvailable(context)
        val locale = Locale.forLanguageTag(selectedLanguage.localeTag)
        Log.i(
            VOICE_LOG_TAG,
            "Starting SpeechRecognizer available=$available " +
                "selected=${selectedLanguage.name}/${selectedLanguage.localeTag} " +
                "resolvedLocale=${locale.toLanguageTag()}"
        )
        if (!available) {
            isListening = false
            isProcessing = false
            launchGoogleSpeechFallback("recognizer-unavailable")
        } else if (speechRecognizer == null) {
            isListening = false
            isProcessing = false
            launchGoogleSpeechFallback("recognizer-create-failed")
        } else {
            val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLanguage.localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, selectedLanguage.localeTag)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try {
                speechRecognizer.cancel()
                speechRecognizer.startListening(recognizerIntent)
                Log.i(
                    VOICE_LOG_TAG,
                    "SpeechRecognizer.startListening succeeded locale=${selectedLanguage.localeTag}"
                )
            } catch (exception: Exception) {
                Log.e(
                    VOICE_LOG_TAG,
                    "SpeechRecognizer.startListening threw ${exception.javaClass.simpleName}: " +
                        "${exception.message}",
                    exception
                )
                isListening = false
                isProcessing = false
                launchGoogleSpeechFallback("startException=${exception.javaClass.simpleName}")
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Log.i(VOICE_LOG_TAG, "RECORD_AUDIO permission granted")
            startListeningAfterPermission = true
        } else {
            Log.w(VOICE_LOG_TAG, "RECORD_AUDIO permission denied")
            isListening = false
            isProcessing = false
            voiceStatus =
                "Microphone permission denied. Enable it in Android app settings to use voice."
        }
    }

    LaunchedEffect(startListeningAfterPermission) {
        if (startListeningAfterPermission) {
            startListeningAfterPermission = false
            startListening()
        }
    }

    LaunchedEffect(selectedLanguage) {
        Log.i(
            VOICE_LOG_TAG,
            "Language selection changed selected=${selectedLanguage.name}/${selectedLanguage.localeTag}"
        )
        voiceStatus = "Voice language changed to ${selectedLanguage.name}"
        if (ttsReady) {
            val result =
                textToSpeech.setLanguage(Locale.forLanguageTag(selectedLanguage.localeTag))
            ttsStatus = if (
                result == TextToSpeech.LANG_MISSING_DATA ||
                result == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                "${selectedLanguage.name} speech output is not installed."
            } else {
                ""
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color(0xFFF5F7FB)
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp)
                .imePadding()
                .verticalScroll(rememberScrollState())
        ) {

            Text(
                text = "AI Life Assistant",
                fontSize = 27.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF172554)
            )

            Text(
                text = "Your personal smart companion",
                fontSize = 14.sp,
                color = Color.Gray
            )

            Spacer(modifier = Modifier.height(25.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF2563EB)
                )
            ) {
                Column(
                    modifier = Modifier.padding(20.dp)
                ) {

                    Text(
                        text = "Good day! 👋",
                        color = Color.White,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "What would you like me to do for you?",
                        color = Color.White,
                        fontSize = 15.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "Voice language",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        lazyItems(voiceLanguages) { language ->
                            FilterChip(
                                selected = selectedLanguage == language,
                                onClick = { selectedLanguage = language },
                                label = { Text(language.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color.White,
                                    selectedLabelColor = Color(0xFF2563EB),
                                    containerColor = Color(0xFF3B82F6),
                                    labelColor = Color.White
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Box(
                        modifier = Modifier
                            .size(85.dp)
                            .align(Alignment.CenterHorizontally)
                            .background(Color.White, CircleShape)
                            .clickable {
                                if (isListening || isProcessing) {
                                    speechRecognizer?.cancel()
                                    isListening = false
                                    isProcessing = false
                                    voiceStatus = "Listening stopped."
                                } else {
                                    if (ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                    ) {
                                        startListening()
                                    } else {
                                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = if (isListening) "Stop listening" else "Start voice recognition",
                            tint = if (isListening) Color(0xFFDC2626) else Color(0xFF2563EB),
                            modifier = Modifier.size(42.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = if (isListening) "Listening..." else
                            if (isProcessing) "Processing..." else "Tap to speak",
                        color = Color.White,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )

                    if (isListening || isProcessing) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                speechRecognizer?.cancel()
                                isListening = false
                                isProcessing = false
                                voiceStatus = "Listening stopped."
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = null,
                                tint = Color.White
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop listening", color = Color.White)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = voiceStatus,
                        color = Color(0xFFE0E7FF),
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Assistant",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(10.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = response,
                        modifier = Modifier.padding(4.dp),
                        fontSize = 15.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ttsStatus,
                            modifier = Modifier.weight(1f),
                            color = Color.Gray,
                            fontSize = 12.sp
                        )
                        IconButton(onClick = { speakResponse() }) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = "Play response",
                                tint = Color(0xFF2563EB)
                            )
                        }
                        IconButton(
                            onClick = {
                                textToSpeech.stop()
                                isSpeaking = false
                                ttsStatus = "Speaking stopped."
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop speaking",
                                tint = Color(0xFFDC2626)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text("Ask me anything...")
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            val sentMessage = message.trim()
                            if (sentMessage.isBlank()) {
                                response = "Please enter a message first."
                                return@IconButton
                            }
                            if (isLoading) return@IconButton

                            isLoading = true
                            response = "Thinking..."
                            coroutineScope.launch {
                                val result = backendRepository.sendMessage(sentMessage)
                                isLoading = false
                                response = when (result) {
                                    is ChatResult.Success -> result.response
                                    is ChatResult.Failure -> result.message
                                }
                                if (result is ChatResult.Success) {
                                    message = ""
                                }
                            }
                        },
                        enabled = !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.Default.Send,
                                contentDescription = "Send"
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp)
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Quick Actions",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(10.dp))

            actions.chunked(2).forEach { rowActions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowActions.forEach { action ->
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .height(90.dp)
                                .clickable {
                                    response = "${action.first} feature is coming soon!"
                                },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = action.second,
                                    contentDescription = action.first,
                                    tint = Color(0xFF2563EB),
                                    modifier = Modifier.size(28.dp)
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = action.first,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}