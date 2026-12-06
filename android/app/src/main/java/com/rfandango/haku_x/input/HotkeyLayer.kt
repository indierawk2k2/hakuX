package com.rfandango.haku_x.input

import com.rfandango.haku_x.data.Binding

/**
 * Hotkeys over a controller's inputs: while the modifier is held, pressing
 * an action's button runs the action (fire, with the action's id) instead of
 * reaching the game. Kept apart from the activity (pure logic, the time
 * given) so that it can be tested on the JVM; PadRouter feeds it each
 * controller's levels and asks it what the game should see (filter).
 *
 * The modifier is usually a button the game uses too (select, the Duke's
 * Back). It is held back from the game while it is down, so that a combo
 * never reaches the game:
 * - an action's button pressed while it is down: the action runs, and
 *   neither button reaches the game until it is released;
 * - released alone within HOLD_MS: the game gets it as a tap (down for
 *   TAP_MS), as it would have;
 * - held longer: the game gets it as held from then on (a game that wants it
 *   held), the combos still working (the game then sees it let go).
 *
 * No modifier, or no action bound: nothing is held back, the input is the
 * game's as before.
 */
class HotkeyLayer(private val fire: (action: String) -> Unit) {
  var modifier: Binding? = null
    private set
  /** action id -> its buttons */
  var actions: Map<String, List<Binding>> = emptyMap()
    private set

  fun configure(modifier: Binding?, actions: Map<String, List<Binding>>) {
    this.modifier = modifier
    /* the modifier as an action's button would fire whenever it's pressed */
    this.actions = actions.mapValues { (_, l) -> l.filter { it != modifier } }.filterValues { it.isNotEmpty() }
    devices.clear()
  }

  val enabled get() = modifier != null && actions.isNotEmpty()

  private enum class Mod { UP, PENDING, COMBO, PASSED }

  private class Device {
    var mod = Mod.UP
    var since = 0L
    /** The modifier's tap to the game, released at this time (0: none). */
    var tapUntil = 0L
    /** Actions whose buttons are down (edges). */
    val active = HashSet<String>()
    /** Actions fired, their buttons held back from the game until released. */
    val latched = HashSet<String>()
  }

  private val devices = HashMap<Int, Device>()

  /** Whether the binding is one of the hotkeys' (the modifier or an action's). */
  fun uses(b: Binding): Boolean = enabled && (b == modifier || actions.values.any { b in it })

  /**
   * A controller's inputs changed: level(binding) is its level now (0..1; an
   * axis's along its direction). Runs the actions pressed with the modifier.
   */
  fun update(device: Int, now: Long, level: (Binding) -> Float) {
    val m = modifier ?: return
    if (!enabled) return
    val d = devices.getOrPut(device) { Device() }
    val modLevel = level(m)
    val modDown = if (d.mod == Mod.UP) modLevel >= PRESS else modLevel >= RELEASE
    if (modDown && d.mod == Mod.UP) {
      d.mod = Mod.PENDING
      d.since = now
      d.tapUntil = 0L
    }
    for ((id, binds) in actions) {
      val v = binds.maxOf { level(it) }
      val was = id in d.active
      val down = if (was) v >= RELEASE else v >= PRESS
      if (down && !was) {
        d.active += id
        if (modDown) {
          d.latched += id
          d.mod = Mod.COMBO
          fire(id)
        }
      } else if (!down && was) {
        d.active -= id
        d.latched -= id
      }
    }
    if (!modDown && d.mod != Mod.UP) {
      if (d.mod == Mod.PENDING) d.tapUntil = now + TAP_MS
      d.mod = Mod.UP
    }
  }

  /**
   * Time going on (polled): a modifier held past HOLD_MS goes to the game,
   * a tap ends. The devices whose game state changed.
   */
  fun tick(now: Long): List<Int> {
    if (!enabled) return emptyList()
    val changed = ArrayList<Int>()
    for ((id, d) in devices) {
      if (d.mod == Mod.PENDING && now - d.since >= HOLD_MS) {
        d.mod = Mod.PASSED
        changed += id
      }
      if (d.tapUntil != 0L && now >= d.tapUntil) {
        d.tapUntil = 0L
        changed += id
      }
    }
    return changed
  }

  /**
   * Whether the release of this button is a combo's (a key whose up the
   * activity would otherwise act on: back or the guide button opening the
   * menu). Asked before the release is fed to update.
   */
  fun takesRelease(device: Int, b: Binding): Boolean {
    val d = devices[device] ?: return false
    if (b == modifier) return d.mod == Mod.COMBO
    return d.latched.any { actions[it]?.contains(b) == true }
  }

  /** The level the game sees for binding (raw: the controller's). */
  fun filter(device: Int, b: Binding, raw: Float): Float {
    val d = devices[device] ?: return raw
    if (b == modifier) {
      return when {
        d.mod == Mod.PENDING || d.mod == Mod.COMBO -> 0f
        d.tapUntil != 0L -> 1f
        else -> raw
      }
    }
    if (d.latched.isNotEmpty() && d.latched.any { actions[it]?.contains(b) == true }) return 0f
    return raw
  }

  /** Whether the game's view of the device differs from its raw inputs (filter needed). */
  fun filters(device: Int): Boolean {
    val d = devices[device] ?: return false
    return d.mod != Mod.UP && d.mod != Mod.PASSED || d.tapUntil != 0L || d.latched.isNotEmpty()
  }

  /** Every controller's state forgotten (the game lost the input: a dialog over it). */
  fun clear() = devices.clear()

  companion object {
    /** A button's level from which it is down, and below which it is up again (a trigger's noise). */
    const val PRESS = 0.5f
    const val RELEASE = 0.3f
    /** The modifier held alone this long goes to the game. */
    const val HOLD_MS = 500L
    /** The modifier released alone: the game's tap of it. */
    const val TAP_MS = 100L
  }
}
