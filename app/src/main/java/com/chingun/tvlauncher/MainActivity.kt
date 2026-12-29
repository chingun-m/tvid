package com.blin.tvid

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import dadb.AdbKeyPair
import dadb.Dadb
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

data class VideoItem(val title: String, val url: String)

class MainActivity : AppCompatActivity() {

    private lateinit var buttonsContainer: LinearLayout
    private val prefs by lazy { getSharedPreferences("tv_launcher_prefs", Context.MODE_PRIVATE) }
    private val videos = mutableListOf<VideoItem>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        buttonsContainer = findViewById(R.id.buttonsContainer)

        loadVideos()
        renderButtons()

        findViewById<Button>(R.id.btnSettings).setOnClickListener { showIpDialog() }
        findViewById<Button>(R.id.btnAddVideo).setOnClickListener { showAddVideoDialog() }

        findViewById<Button>(R.id.btnVolDown).setOnClickListener {
            sendAdbCommand("input keyevent 25", "Volume Down")
        }
        findViewById<Button>(R.id.btnPlayPause).setOnClickListener {
            sendAdbCommand("input keyevent 85", "Play / Pause")
        }
        findViewById<Button>(R.id.btnVolUp).setOnClickListener {
            sendAdbCommand("input keyevent 24", "Volume Up")
        }
    }

    private fun getTvIp(): String {
        return prefs.getString("tv_ip", "192.168.1.100") ?: "192.168.1.100"
    }

    private fun getOrCreateKeyPair(): AdbKeyPair {
        val privFile = File(filesDir, "adbkey")
        val pubFile = File(filesDir, "adbkey.pub")
        if (!privFile.exists() || !pubFile.exists()) {
            AdbKeyPair.generate(privFile, pubFile)
        }
        return AdbKeyPair.read(privFile, pubFile)
    }

    private fun sendAdbCommand(command: String, successMsg: String) {
        val ip = getTvIp()
        Toast.makeText(this, "Sending to $ip...", Toast.LENGTH_SHORT).show()

        thread {
            try {
                val keyPair = getOrCreateKeyPair()
                Dadb.create(ip, 5555, keyPair).use { dadb ->
                    dadb.shell(command)
                }
                runOnUiThread {
                    Toast.makeText(this, successMsg, Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun normalizeYouTubeUrl(raw: String): String {
        val trimmed = raw.trim()
        // If user pasted just an ID (11 chars), wrap it
        if (Regex("^[a-zA-Z0-9_-]{11}$").matches(trimmed)) {
            return "https://www.youtube.com/watch?v=$trimmed"
        }
        return trimmed
    }

    private fun renderButtons() {
        buttonsContainer.removeAllViews()
        for ((index, item) in videos.withIndex()) {
            val btn = Button(this).apply {
                text = item.title
                textSize = 16f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = 16
                }
                setOnClickListener {
                    val url = normalizeYouTubeUrl(item.url)
                    sendAdbCommand(
                        "am start -a android.intent.action.VIEW -d \"$url\"",
                        "Playing: ${item.title}"
                    )
                }
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Delete button?")
                        .setMessage("Remove \"${item.title}\"?")
                        .setPositiveButton("Delete") { _, _ ->
                            videos.removeAt(index)
                            saveVideos()
                            renderButtons()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                    true
                }
            }
            buttonsContainer.addView(btn)
        }
    }

    private fun showAddVideoDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }
        val titleInput = EditText(this).apply { hint = "Button Title (e.g. Cartoons)" }
        val urlInput = EditText(this).apply { hint = "YouTube URL or Video ID" }
        layout.addView(titleInput)
        layout.addView(urlInput)

        AlertDialog.Builder(this)
            .setTitle("Add Video Button")
            .setView(layout)
            .setPositiveButton("Add") { _, _ ->
                val title = titleInput.text.toString().trim()
                val url = urlInput.text.toString().trim()
                if (title.isNotEmpty() && url.isNotEmpty()) {
                    videos.add(VideoItem(title, url))
                    saveVideos()
                    renderButtons()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showIpDialog() {
        val input = EditText(this).apply {
            setText(getTvIp())
            hint = "e.g. 192.168.1.15"
        }
        AlertDialog.Builder(this)
            .setTitle("TV IP Address (port 5555)")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val ip = input.text.toString().trim()
                if (ip.isNotEmpty()) {
                    prefs.edit().putString("tv_ip", ip).apply()
                    Toast.makeText(this, "Saved TV IP: $ip", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveVideos() {
        val arr = JSONArray()
        for (v in videos) {
            arr.put(JSONObject().apply {
                put("title", v.title)
                put("url", v.url)
            })
        }
        prefs.edit().putString("videos", arr.toString()).apply()
    }

    private fun loadVideos() {
        videos.clear()
        val json = prefs.getString("videos", null) ?: return
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            videos.add(VideoItem(obj.getString("title"), obj.getString("url")))
        }
    }
}
