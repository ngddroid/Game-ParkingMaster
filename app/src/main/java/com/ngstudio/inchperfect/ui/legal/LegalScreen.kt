package com.ngstudio.carparkingmaster.ui.legal

import android.content.Intent
import android.graphics.Color as AColor
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ngstudio.carparkingmaster.ui.components.Ic
import com.ngstudio.carparkingmaster.ui.components.CityBackground
import com.ngstudio.carparkingmaster.ui.components.RoundButton
import com.ngstudio.carparkingmaster.ui.theme.Palette
import com.ngstudio.carparkingmaster.ui.theme.Type

/** Shows the bundled, game-themed Terms & Conditions or Privacy Policy (assets/legal/{doc}.html).
 *  The same folder doubles as the public website; here each page is loaded with class="in-app" on <html>,
 *  which legal.css uses for an always-dark look with a transparent background over the city. */
@Composable
fun LegalScreen(doc: String, onBack: () -> Unit) {
    var page by remember { mutableStateOf(if (doc == "privacy") "privacy.html" else "terms.html") }
    val title = if (page == "privacy.html") "PRIVACY POLICY" else "TERMS & CONDITIONS"
    Box(Modifier.fillMaxSize()) {
        CityBackground(intensity = 0.4f)
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Ic.BACK, onClick = onBack)
                Spacer(Modifier.width(14.dp))
                Text(title, style = Type.Title.copy(color = Palette.Text))
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(AColor.TRANSPARENT)
                        settings.javaScriptEnabled = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        fun open(name: String) {
                            val html = runCatching { ctx.assets.open("legal/$name").bufferedReader().use { it.readText() } }.getOrNull() ?: return
                            page = name
                            loadDataWithBaseURL(
                                "file:///android_asset/legal/$name",
                                html.replaceFirst("<html lang=\"en\">", "<html lang=\"en\" class=\"in-app\">"),
                                "text/html", "utf-8", null,
                            )
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val uri = request.url
                                when (uri.scheme) {
                                    "mailto" -> runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, uri)) }
                                    "tel" -> runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, uri)) }
                                    "http", "https" -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                    "file" -> {
                                        val name = uri.lastPathSegment.orEmpty()
                                        if (uri.path.orEmpty().startsWith("/android_asset/legal/") && name in PAGES) open(name)
                                    }
                                }
                                return true
                            }
                        }
                        open(page)
                    }
                },
                modifier = Modifier.weight(1f).padding(top = 10.dp).clip(RoundedCornerShape(20.dp)),
            )
        }
    }
}

private val PAGES = setOf("terms.html", "privacy.html")
