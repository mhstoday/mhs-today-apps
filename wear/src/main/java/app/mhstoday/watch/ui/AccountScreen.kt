package app.mhstoday.watch.ui

import android.app.RemoteInput
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.input.RemoteInputIntentHelper
import androidx.wear.input.wearableExtender
import app.mhstoday.common.Repo
import app.mhstoday.common.Snapshot
import kotlinx.coroutines.launch

/**
 * Sign in, sign out and sync. MHS Today signs in with Google only, which a watch can't show, so the
 * watch borrows a session from a browser where you're signed in: sent over adb from a computer
 * (wear/tools/link-watch.sh), or typed here.
 */
@Composable
fun AccountScreen(snap: Snapshot, repo: Repo) {
    val listState = rememberScalingLazyListState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val typeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val typed = result.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence(KEY) }?.toString()
        if (typed.isNullOrBlank()) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            message = when (val r = repo.link(typed)) {
                is Repo.LinkResult.Linked -> "Signed in as ${r.name}"
                is Repo.LinkResult.Failed -> r.message
            }
            busy = false
        }
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text(if (snap.signedIn) "Account" else "Sign in") } }
            message?.let { m -> item { Text(m, textAlign = TextAlign.Center, fontSize = 13.sp) } }
            if (snap.signedIn) {
                item { Text("Signed in as ${snap.userName ?: "you"}", textAlign = TextAlign.Center) }
                item {
                    Text(
                        if (snap.classes.isEmpty()) "No classes yet: add them on mhstoday.com (Profile → My classes)."
                        else "Showing your ${snap.classes.size} classes and lunch.",
                        textAlign = TextAlign.Center, fontSize = 12.sp,
                    )
                }
            } else {
                item {
                    Text(
                        (if (snap.signInEnded) "Your session ended. " else "") +
                            "Sign in on the MHS Today phone app: the watch signs in too. " +
                            "Or send the watch a session with adb (wear/tools/link-watch.sh), or type it here.",
                        textAlign = TextAlign.Center, fontSize = 12.sp,
                    )
                }
                item {
                    Button(
                        enabled = !busy, modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                            RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(
                                RemoteInput.Builder(KEY).setLabel("Session").wearableExtender {
                                    setEmojisAllowed(false)
                                    setInputActionType(EditorInfo.IME_ACTION_DONE)
                                }.build(),
                            ))
                            typeLauncher.launch(intent)
                        },
                        label = { Text("Type session") },
                    )
                }
            }
            item {
                Button(
                    enabled = !busy && !snap.syncing, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    onClick = {
                        scope.launch { message = if (repo.sync()) "Up to date" else "Can't reach mhstoday.com: using the saved copy" }
                    },
                    label = { Text(if (snap.syncing) "Updating…" else "Update now") },
                    secondaryLabel = { if (snap.lastSync > 0) Text("Saved ${ago(snap.lastSync)}") },
                )
            }
            if (snap.signedIn) item {
                Button(
                    enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(),
                    onClick = { busy = true; scope.launch { repo.signOut(); message = "Signed out"; busy = false } },
                    label = { Text("Sign out") },
                )
            }
        }
    }
}

private const val KEY = "session"
