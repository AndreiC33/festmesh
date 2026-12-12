package com.festmesh.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.festmesh.ui.screens.ChatScreen
import com.festmesh.ui.screens.GroupScreen
import com.festmesh.ui.screens.MapScreen
import com.festmesh.ui.screens.MeshDebugScreen

/** Dark theme: the festival is mostly used at night. */
@Composable
fun FestMeshTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(), content = content)
}

enum class Tab(val label: String, val icon: ImageVector) {
    MAP("Map", Icons.Filled.Place),
    CHAT("Chat", Icons.Filled.Email),
    GROUP("Group", Icons.Filled.Person),
    MESH("Mesh", Icons.Filled.Settings),
}

@Composable
fun FestMeshApp() {
    var tab by rememberSaveable { mutableStateOf(Tab.MAP) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                Tab.MAP -> MapScreen()
                Tab.CHAT -> ChatScreen()
                Tab.GROUP -> GroupScreen()
                Tab.MESH -> MeshDebugScreen()
            }
        }
    }
}
