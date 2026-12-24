package com.ishar.mangahero

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.ishar.mangahero.ui.MangaHeroApp
import com.ishar.mangahero.ui.MangaHeroTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            MangaHeroTheme {
                MangaHeroApp()
            }
        }
    }
}
