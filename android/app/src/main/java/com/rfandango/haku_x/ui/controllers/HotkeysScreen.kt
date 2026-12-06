package com.rfandango.haku_x.ui.controllers

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rfandango.haku_x.R
import com.rfandango.haku_x.data.Binding
import com.rfandango.haku_x.data.Controllers
import com.rfandango.haku_x.data.HotkeyAction
import com.rfandango.haku_x.data.Hotkeys
import com.rfandango.haku_x.data.SaveStateStore
import com.rfandango.haku_x.input.InputCapture
import com.rfandango.haku_x.ui.common.ActionItem
import com.rfandango.haku_x.ui.common.ChoiceDialog
import com.rfandango.haku_x.ui.common.Hint
import com.rfandango.haku_x.ui.common.Section
import com.rfandango.haku_x.ui.common.SubScreen

/** The hotkeys' actions, as the screen names them. */
private val ACTION_NAMES = mapOf(
  HotkeyAction.EXIT to R.string.hotkeys_exit,
  HotkeyAction.MENU to R.string.hotkeys_menu,
  HotkeyAction.SAVE_STATE to R.string.hotkeys_save_state,
  HotkeyAction.LOAD_STATE to R.string.hotkeys_load_state,
  HotkeyAction.FPS to R.string.hotkeys_fps,
)

/**
 * The binding an event makes: a key pressed, or the axis moved furthest past
 * half its range from where it rested (a trigger), in the direction it moved.
 */
private fun captured(e: android.view.InputEvent, rest: FloatArray): Binding? {
  if (e is KeyEvent) {
    if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount != 0) return null
    return Binding.Key(e.keyCode)
  }
  if (e !is MotionEvent || e.actionMasked != MotionEvent.ACTION_MOVE) return null
  var best = -1
  var delta = 0f
  for (a in rest.indices) {
    val d = e.getAxisValue(a) - rest[a]
    if (kotlin.math.abs(d) > kotlin.math.abs(delta)) {
      delta = d
      best = a
    }
  }
  if (best < 0 || kotlin.math.abs(delta) < 0.6f) return null
  return Binding.Axis(best, if (delta < 0) -1 else 1)
}

/** What is being bound: the modifier (null action) or an action. */
private data class Target(val action: HotkeyAction?)

/**
 * The hotkeys: a modifier button, and the buttons that, pressed while it is
 * held, run an action in a game instead of reaching it. Any controller's
 * buttons; read when a game starts.
 */
@Composable
fun HotkeysScreen(onBack: () -> Unit) {
  val context = LocalContext.current
  var hotkeys by remember { mutableStateOf(Hotkeys.load(context)) }
  var capturing by remember { mutableStateOf<Target?>(null) }
  var pickingSlot by remember { mutableStateOf(false) }
  /* each controller's axes where they rested when the capture began */
  val rest = remember { HashMap<Int, FloatArray>() }

  fun store(h: Hotkeys) {
    Hotkeys.save(context, h)
    hotkeys = h
  }

  fun bind(t: Target, b: Binding?) {
    store(
      when {
        t.action == null -> hotkeys.copy(modifier = b)
        b == null -> hotkeys.copy(actions = hotkeys.actions - t.action.id)
        else -> hotkeys.copy(actions = hotkeys.actions + (t.action.id to listOf(b)))
      },
    )
    capturing = null
  }

  DisposableEffect(Unit) {
    InputCapture.listener = { e ->
      val t = capturing
      if (t == null || !Controllers.isGameController(InputDevice.getDevice(e.deviceId))) {
        false
      } else {
        val r = rest.getOrPut(e.deviceId) {
          /* the first event: the axes as they are now are the rest */
          FloatArray(MotionEvent.AXIS_GENERIC_16 + 1).also { a ->
            if (e is MotionEvent) for (i in a.indices) a[i] = e.getAxisValue(i)
          }
        }
        captured(e, r)?.let { bind(t, it) }
        true      /* while capturing, the controllers' input is the capture's */
      }
    }
    onDispose { InputCapture.listener = null }
  }

  BackHandler(enabled = capturing != null) { capturing = null }

  fun label(list: List<Binding>?) =
    list.orEmpty().joinToString(" / ") { Controllers.label(it) }

  Box(Modifier.fillMaxSize()) {
    SubScreen(title = stringResource(R.string.hotkeys_title), onBack = onBack) { padding ->
      Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
        Hint(stringResource(R.string.hotkeys_desc))
        ListItem(
          headlineContent = { Text(stringResource(R.string.hotkeys_modifier)) },
          supportingContent = {
            Text(hotkeys.modifier?.let { Controllers.label(it) } ?: stringResource(R.string.hotkeys_modifier_none))
          },
          modifier = Modifier.clickable {
            rest.clear()
            capturing = Target(null)
          },
        )
        Section(stringResource(R.string.hotkeys_actions))
        for (action in HotkeyAction.entries) {
          ListItem(
            headlineContent = { Text(stringResource(ACTION_NAMES.getValue(action))) },
            supportingContent = {
              Text(label(hotkeys.actions[action.id]).ifEmpty { stringResource(R.string.controllers_unbound) })
            },
            modifier = Modifier.clickable {
              rest.clear()
              capturing = Target(action)
            },
          )
        }
        ActionItem(
          title = stringResource(R.string.hotkeys_slot),
          summary = stringResource(R.string.state_slot, hotkeys.slot),
          icon = null,
        ) { pickingSlot = true }
      }
    }

    /* drawn in the screen, not as a dialog: a dialog's window would get the controller's events (ControllerMappingScreen) */
    capturing?.let { t ->
      Box(
        Modifier.fillMaxSize()
          .background(Color.Black.copy(alpha = 0.32f))
          .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { capturing = null },
        contentAlignment = Alignment.Center,
      ) {
        Surface(
          shape = MaterialTheme.shapes.extraLarge,
          tonalElevation = 6.dp,
          modifier = Modifier.widthIn(max = 560.dp).padding(24.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
          Column(Modifier.padding(24.dp)) {
            Text(
              stringResource(t.action?.let { ACTION_NAMES.getValue(it) } ?: R.string.hotkeys_modifier),
              style = MaterialTheme.typography.headlineSmall,
            )
            Text(
              stringResource(R.string.hotkeys_capture),
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.padding(top = 16.dp, bottom = 24.dp),
            )
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              TextButton(onClick = { capturing = null }) { Text(stringResource(android.R.string.cancel)) }
              TextButton(onClick = { bind(t, null) }) { Text(stringResource(R.string.controllers_clear)) }
            }
          }
        }
      }
    }
  }

  if (pickingSlot) {
    val options = (1..SaveStateStore.SLOTS).map { it to stringResource(R.string.state_slot, it) }
    ChoiceDialog(
      title = stringResource(R.string.hotkeys_slot),
      options = options,
      current = hotkeys.slot,
      onPick = {
        store(hotkeys.copy(slot = it))
        pickingSlot = false
      },
      onDismiss = { pickingSlot = false },
    )
  }
}
