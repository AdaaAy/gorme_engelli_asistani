package dev.adim.lab.route

import androidx.compose.foundation.layout.*
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.adim.core.Routing
import dev.adim.lab.*
import dev.adim.lab.R

internal val Routing.title get()=when(this) {
    Routing.LOCAL -> R.string.g_local
    Routing.GOOGLE -> R.string.g_only
    Routing.AUTO -> R.string.g_auto
    Routing.WALK_ONLY -> R.string.g_off
}

@Composable internal fun GoogleCredit() {
    Column(Modifier.padding(horizontal=22.dp,vertical=12.dp)) {
        Text(stringResource(R.string.g_credit))
        Text(stringResource(R.string.g_warning))
    }
}

@Composable internal fun RouteSettings(p:Preferences,save:(Preferences)->Unit) {
    var open by remember { mutableStateOf(false) }
    Zone(stringResource(R.string.g_setting),note=stringResource(p.routing.title),min=80.dp) { open=!open }
    if(!open) return
    BackHandler { open=false }
    val window=LocalActivity.current?.window
    DisposableEffect(window) {
        val flag=WindowManager.LayoutParams.FLAG_SECURE
        val added=window!=null && window.attributes.flags and flag==0
        if(added) window?.addFlags(flag)
        onDispose { if(added) window?.clearFlags(flag) }
    }
    val table=LocalContext.current.let { ctx -> remember { BusData.available(ctx) } }
    Surface(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            var input by remember { mutableStateOf("") }
            var connected by remember { mutableStateOf(RouteAccess.connected) }
            val descriptions=listOf(R.string.g_local_note,R.string.g_auto_note,R.string.g_google_note,R.string.g_off_note)
            for((i,mode) in Routing.entries.withIndex()) {
                if(mode==Routing.LOCAL && !table) continue
                Button(onClick={save(p.copy(routing=mode))},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) {
                    val title=stringResource(mode.title)
                    Text(if(mode==p.routing) stringResource(R.string.g_selected,title) else title)
                }
                Text(stringResource(descriptions[i]))
            }
            Text(stringResource(R.string.g_consent))
            if(BuildConfig.DEBUG && !RouteAccess.embedded) {
                Text(stringResource(if(connected) R.string.g_ready else R.string.g_missing))
                OutlinedTextField(value=input,onValueChange={input=it.trim().take(161)},singleLine=true,
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),
                    visualTransformation=PasswordVisualTransformation(),label={ Text(stringResource(R.string.g_pin)) })
                Text(stringResource(R.string.g_key_info))
                Button(onClick={ RouteAccess.configure(input); input=""; connected=true },
                    enabled=RouteAccess.valid(input),modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) {
                    Text(stringResource(R.string.g_connect))
                }
                if(connected) TextButton(onClick={ RouteAccess.configure(""); input=""; connected=false },
                    modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text(stringResource(R.string.g_disconnect)) }
            }
            Button(onClick={open=false},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) {
                Text(stringResource(R.string.g_close))
            }
        }
    }
}
