package com.souparnapaul.smallaiv2app // IMPORTANT: This MUST match your project's package name

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var permissionRequest: PermissionRequest? = null // For web permissions like mic

    // Request launcher for microphone permission
    private val requestMicrophonePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
            if (isGranted) {
                // Permission granted, grant it to the webview as well
                permissionRequest?.grant(permissionRequest?.resources)
                Toast.makeText(this, "Microphone permission granted.", Toast.LENGTH_SHORT).show()
            } else {
                // Permission denied, deny it to the webview
                permissionRequest?.deny()
                Toast.makeText(this, "Microphone permission denied. Voice input will not work.", Toast.LENGTH_LONG).show()
                showPermissionDeniedDialog("Microphone")
            }
            permissionRequest = null
        }

    // Request launcher for storage permissions (for file uploads on older Android versions)
    private val requestStoragePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            val granted = permissions.entries.all { it.value }
            if (granted) {
                // If storage permissions are granted, proceed with file chooser
                openFileChooser()
            } else {
                Toast.makeText(this, "Storage permission denied. Cannot upload files.", Toast.LENGTH_LONG).show()
                filePathCallback?.onReceiveValue(null)
                filePathCallback = null
                showPermissionDeniedDialog("Storage")
            }
        }


    // ActivityResultLauncher for file picker intent
    private val fileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            var results: Array<Uri>? = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            if (results == null) {
                val data = result.data
                data?.data?.let { uri ->
                    results = arrayOf(uri)
                }
            }
            filePathCallback?.onReceiveValue(results)
        } else {
            filePathCallback?.onReceiveValue(null)
        }
        filePathCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        setupWebView()

        // Load your local HTML file from the assets folder
        webView.loadUrl("file:///android_asset/index.html")
    }

    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true // Enable JavaScript
            domStorageEnabled = true // Enable DOM storage (for localStorage)
            databaseEnabled = true // Enable database storage
            allowFileAccess = true // Allow access to file:/// scheme
            mediaPlaybackRequiresUserGesture = false // Allow autoplay for media (e.g., TTS)
            // Other useful settings for modern web apps
            cacheMode = WebSettings.LOAD_DEFAULT // Use default cache policy
            builtInZoomControls = false // Disable built-in zoom controls
            displayZoomControls = false // Hide zoom controls
            loadWithOverviewMode = true // Load pages in overview mode, roughly zoom out the page
            useWideViewPort = true // Make the webview behave like a desktop browser
            setSupportMultipleWindows(true) // Enable support for opening new windows (if needed)
            userAgentString = "SmallAIV2AndroidApp" // Custom user agent (optional)
        }

        // WebViewClient handles page navigation
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                url?.let {
                    // Check if it's an external link (not our asset or internal navigation)
                    if (!it.startsWith("file:///android_asset/")) {
                        // Open external links in the default browser
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(it))
                        startActivity(intent)
                        return true // Indicate that we've handled the URL
                    }
                }
                return false // Let WebView load the URL internally
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // You can perform actions here after the page has loaded
                // Example: webView.evaluateJavascript("javascript:console.log('Page loaded');", null)
            }
        }

        // WebChromeClient handles UI-related events like alerts, prompts, and file choosers
        webView.webChromeClient = object : WebChromeClient() {
            // For console.log messages to appear in Logcat
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                consoleMessage?.let {
                    // Use Logcat with tag "WebViewConsole"
                    android.util.Log.d("WebViewConsole", "${it.message()} -- From ${it.sourceId()}:${it.lineNumber()}")
                }
                return super.onConsoleMessage(consoleMessage)
            }

            // For handling file uploads
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback = filePathCallback
                checkAndRequestStoragePermissionsAndOpenFileChooser()
                return true
            }

            // For handling web permissions (e.g., microphone, camera)
            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.let {
                    permissionRequest = it
                    // Request for microphone permission
                    if (it.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                        checkAndRequestMicrophonePermission()
                    } else {
                        // Deny other permissions if not specifically handled
                        it.deny()
                    }
                }
            }
        }
    }

    // Handle back button press for WebView navigation
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    private fun checkAndRequestMicrophonePermission() {
        when {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED -> {
                // Permission already granted
                permissionRequest?.grant(permissionRequest?.resources)
                permissionRequest = null // Clear the request once granted
            }
            shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) -> {
                // Explain why we need the permission
                AlertDialog.Builder(this)
                    .setTitle("Microphone Permission Needed")
                    .setMessage("This app needs microphone access for voice input in chat. Please grant the permission.")
                    .setPositiveButton("OK") { _, _ ->
                        requestMicrophonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                    .setNegativeButton("Cancel") { _, _ ->
                        permissionRequest?.deny()
                        permissionRequest = null
                        Toast.makeText(this, "Microphone permission denied.", Toast.LENGTH_LONG).show()
                    }
                    .show()
            }
            else -> {
                // Directly request the permission
                requestMicrophonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    private fun checkAndRequestStoragePermissionsAndOpenFileChooser() {
        val permissionsToRequest = mutableListOf<String>()

        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) { // Android 9 and below
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) { // Android 10, 11, 12
            // READ_EXTERNAL_STORAGE for API 32 and below
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        // For Android 13 (API 33) and above, READ_MEDIA_IMAGES etc. are used,
        // but for generic file pickers, usually no explicit storage permission is needed
        // as Android provides scoped storage access via the file picker intent itself.

        if (permissionsToRequest.isNotEmpty()) {
            if (shouldShowRequestPermissionRationale(Manifest.permission.READ_EXTERNAL_STORAGE) || // Check any of the requested
                (permissionsToRequest.contains(Manifest.permission.WRITE_EXTERNAL_STORAGE) && shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE))) {
                AlertDialog.Builder(this)
                    .setTitle("Storage Permission Needed")
                    .setMessage("This app needs storage access to upload files from your device. Please grant the permission.")
                    .setPositiveButton("OK") { _, _ ->
                        requestStoragePermissionLauncher.launch(permissionsToRequest.toTypedArray())
                    }
                    .setNegativeButton("Cancel") { _, _ ->
                        filePathCallback?.onReceiveValue(null)
                        filePathCallback = null
                        Toast.makeText(this, "Storage permission denied. Cannot upload files.", Toast.LENGTH_LONG).show()
                    }
                    .show()
            } else {
                requestStoragePermissionLauncher.launch(permissionsToRequest.toTypedArray())
            }
        } else {
            // Permissions not needed or already granted, proceed directly
            openFileChooser()
        }
    }

    private fun openFileChooser() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*" // Allow all file types
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) // Allow multiple files
        }
        fileChooserLauncher.launch(intent)
    }

    private fun showPermissionDeniedDialog(permissionName: String) {
        AlertDialog.Builder(this)
            .setTitle("$permissionName Permission Denied")
            .setMessage("The $permissionName permission was denied. You can grant it in the app settings to enable full functionality.")
            .setPositiveButton("Go to Settings") { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }
}