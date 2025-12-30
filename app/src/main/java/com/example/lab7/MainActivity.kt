package com.example.lab7

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {
    private val imageUrls = List(9) { index ->
        "http://cti.ubm.ro/cmo/digits/img$index.jpg"
    }
    private val imageAdapter = DigitImageAdapter()
    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val logTag = "MainActivity"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val recyclerView = findViewById<RecyclerView>(R.id.digitsRecyclerView)
        recyclerView.layoutManager = GridLayoutManager(this, 3)
        recyclerView.adapter = imageAdapter

        loadImages()
    }

    private fun loadImages() {
        coroutineScope.launch {
            val images = imageUrls.map { url ->
                async { downloadImage(url) }
            }.awaitAll().filterNotNull()

            withContext(Dispatchers.Main) {
                imageAdapter.submitList(images)
                if (images.isEmpty()) {
                    Toast.makeText(
                        this@MainActivity,
                        "No images downloaded. Check HTTP access or network.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private suspend fun downloadImage(url: String): Bitmap? {
        var currentUrl = url
        repeat(3) { attempt ->
            val connection = URL(currentUrl).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = true
                connection.requestMethod = "GET"
                connection.doInput = true
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.connect()
                val responseCode = connection.responseCode
                if (responseCode in 300..399) {
                    val location = connection.getHeaderField("Location")
                    if (location.isNullOrBlank()) {
                        Log.w(logTag, "Redirect with no Location for $currentUrl")
                        return null
                    }
                    if (attempt == 2) {
                        Log.w(logTag, "Too many redirects for $url")
                        return null
                    }
                    val resolvedUrl = URL(URL(currentUrl), location).toString()
                    Log.d(logTag, "Redirect $responseCode to $resolvedUrl")
                    currentUrl = resolvedUrl
                    return@repeat
                }
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    Log.w(logTag, "HTTP $responseCode for $currentUrl")
                    return null
                }
                return connection.inputStream.use { inputStream ->
                    BitmapFactory.decodeStream(inputStream)
                }
            } catch (e: Exception) {
                Log.e(logTag, "Failed to download $currentUrl", e)
                return null
            } finally {
                connection.disconnect()
            }
        }
        return null
    }

    override fun onDestroy() {
        super.onDestroy()
        coroutineScope.cancel()
    }
}
