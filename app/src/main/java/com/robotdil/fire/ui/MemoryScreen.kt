package com.robotdil.fire.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robotdil.fire.FireViewModel

@Composable
fun MemoryScreen(vm: FireViewModel, onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    ScreenFrame("Memoria de AUREX", onBack) {
        Column(Modifier.fillMaxSize()) {
            TabRow(selectedTabIndex = tab, containerColor = FireColors.Black, contentColor = FireColors.VioletBright) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Recuerdos") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Biblioteca") })
            }
            if (tab == 0) FactsTab(vm) else LibraryTab(vm)
        }
    }
}

@Composable
private fun FactsTab(vm: FireViewModel) {
    val facts by vm.facts.collectAsState()
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text(
            "AUREX solo recuerda lo que tú autorizas: aquí o diciéndole \"recuerda que...\". " +
                "Guardar un dato no es entrenar un modelo: se le entrega a AUREX como contexto cuando conversan.",
            color = FireColors.Muted, fontSize = 13.sp
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.weight(1f), placeholder = { Text("Algo que AUREX deba recordar") }, maxLines = 2
            )
            IconButton(onClick = { vm.addFact(text); text = "" }) {
                Icon(Icons.Filled.Add, contentDescription = "Añadir", tint = FireColors.VioletBright)
            }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (facts.isEmpty()) item { Text("Todavía no hay recuerdos.", color = FireColors.Muted) }
            items(facts, key = { it.id }) { f ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(FireColors.Panel).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(f.text, color = FireColors.Lavender, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.deleteFact(f.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Olvidar", tint = FireColors.Muted)
                    }
                }
            }
        }
        if (facts.isNotEmpty()) {
            OutlinedButton(onClick = { vm.clearFacts() }, modifier = Modifier.fillMaxWidth()) { Text("Olvidar todo") }
        }
    }
}

@Composable
private fun LibraryTab(vm: FireViewModel) {
    val library by vm.library.collectAsState()
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text(
            "Biblioteca de conocimientos (FIRE KNOWLEDGE). Versión 1: búsqueda por palabras clave, no RAG con embeddings. " +
                "Lo que añadas se consulta al conversar; no entrena ningún modelo.",
            color = FireColors.Muted, fontSize = 13.sp
        )
        OutlinedTextField(
            value = title, onValueChange = { title = it }, label = { Text("Título") },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp), maxLines = 1
        )
        OutlinedTextField(
            value = content, onValueChange = { content = it }, label = { Text("Contenido") },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp), maxLines = 4
        )
        OutlinedButton(
            onClick = { vm.addKnowledge(title, content); title = ""; content = "" },
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
        ) { Text("Añadir a la biblioteca") }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(library, key = { it.id }) { k ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(FireColors.Panel).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(k.title, color = FireColors.VioletBright, fontSize = 14.sp)
                        Text(k.content, color = FireColors.Lavender, fontSize = 13.sp)
                        Text(k.source, color = FireColors.Muted, fontSize = 11.sp)
                    }
                    if (k.id > 0) {
                        IconButton(onClick = { vm.deleteKnowledge(k.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Eliminar", tint = FireColors.Muted)
                        }
                    }
                }
            }
        }
    }
}
