package com.mohitmali.notes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mohitmali.notes.ui.navigation.NoteNavGraph
import com.mohitmali.notes.ui.theme.NoteAppTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NoteAppRoot()
        }
    }
}

@Composable
fun NoteAppRoot() {
    NoteAppTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            NoteNavGraph()
        }
    }
}
