package com.rfandango.haku_x.input

import com.rfandango.haku_x.data.Binding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HotkeyLayerTest {
  /* Android's key codes and axes (KeyEvent, MotionEvent) */
  private val select = Binding.Key(109)
  private val a = Binding.Key(96)
  private val x = Binding.Key(99)
  private val r2Key = Binding.Key(105)
  private val r2Axis = Binding.Axis(18, 1)
  private val dev = 7

  private val fired = mutableListOf<String>()
  private val levels = HashMap<Binding, Float>()
  private lateinit var layer: HotkeyLayer
  private var now = 1000L

  @Before
  fun setUp() {
    layer = HotkeyLayer { fired += it }
    layer.configure(select, mapOf("exit" to listOf(a), "fps" to listOf(x), "ff" to listOf(r2Key, r2Axis)))
  }

  private fun set(b: Binding, v: Float, after: Long = 10) {
    now += after
    levels[b] = v
    layer.update(dev, now) { levels[it] ?: 0f }
  }

  /** The level the game sees. */
  private fun game(b: Binding) = layer.filter(dev, b, levels[b] ?: 0f)

  @Test
  fun offWithoutModifier() {
    layer.configure(null, mapOf("exit" to listOf(a)))
    assertFalse(layer.enabled)
    set(select, 1f)
    set(a, 1f)
    assertTrue(fired.isEmpty())
    assertEquals(1f, game(a))
    assertFalse(layer.filters(dev))
  }

  @Test
  fun comboFiresAndHidesBothButtons() {
    set(select, 1f)
    assertEquals(0f, game(select))
    set(a, 1f)
    assertEquals(listOf("exit"), fired)
    assertEquals(0f, game(a))
    assertEquals(0f, game(select))
    /* held: fires once */
    set(a, 1f)
    assertEquals(1, fired.size)
    /* the modifier let go first: the action's button stays hidden until it is */
    set(select, 0f)
    assertTrue(layer.takesRelease(dev, a))
    assertEquals(0f, game(a))
    assertEquals(0f, game(select))
    layer.tick(now + 1000)
    assertEquals(0f, game(select))       /* no tap after a combo */
    set(a, 0f)
    set(a, 1f)
    assertEquals(1f, game(a))
    assertEquals(1, fired.size)
  }

  @Test
  fun modifierReleaseAfterComboIsTaken() {
    set(select, 1f)
    set(x, 1f)
    set(x, 0f)
    assertTrue(layer.takesRelease(dev, select))
    set(select, 0f)
    assertFalse(layer.takesRelease(dev, select))
  }

  @Test
  fun modifierAloneIsATap() {
    set(select, 1f)
    assertEquals(0f, game(select))
    assertFalse(layer.takesRelease(dev, select))
    set(select, 0f, after = 100)
    assertEquals(1f, game(select))
    assertTrue(layer.tick(now + HotkeyLayer.TAP_MS - 1).isEmpty())
    assertEquals(listOf(dev), layer.tick(now + HotkeyLayer.TAP_MS))
    assertEquals(0f, game(select))
    assertTrue(fired.isEmpty())
  }

  @Test
  fun modifierHeldGoesToTheGame() {
    set(select, 1f)
    assertEquals(listOf(dev), layer.tick(now + HotkeyLayer.HOLD_MS))
    assertEquals(1f, game(select))
    /* a combo still works, the modifier then hidden */
    set(x, 1f, after = HotkeyLayer.HOLD_MS + 50)
    assertEquals(listOf("fps"), fired)
    assertEquals(0f, game(select))
  }

  @Test
  fun actionButtonAloneIsTheGames() {
    set(a, 1f)
    assertTrue(fired.isEmpty())
    assertEquals(1f, game(a))
    /* pressed before the modifier: no combo */
    set(select, 1f)
    assertTrue(fired.isEmpty())
    assertEquals(1f, game(a))
  }

  @Test
  fun triggerAxisWithHysteresis() {
    set(select, 1f)
    set(r2Axis, 0.4f)
    assertTrue(fired.isEmpty())
    set(r2Axis, 0.6f)
    assertEquals(listOf("ff"), fired)
    assertEquals(0f, game(r2Axis))
    /* noise around the press point fires nothing more */
    set(r2Axis, 0.45f)
    set(r2Axis, 0.7f)
    assertEquals(1, fired.size)
    /* the trigger's key along with its axis: still one press */
    set(r2Key, 1f)
    assertEquals(1, fired.size)
    assertEquals(0f, game(r2Key))
    set(r2Key, 0f)
    set(r2Axis, 0.1f)
    set(r2Axis, 0.9f)
    assertEquals(2, fired.size)
  }

  @Test
  fun modifierIsNotAnAction() {
    layer.configure(select, mapOf("exit" to listOf(select)))
    assertFalse(layer.enabled)
    set(select, 1f)
    assertTrue(fired.isEmpty())
  }

  @Test
  fun devicesApart() {
    set(select, 1f)
    now += 10
    levels[a] = 1f
    layer.update(dev + 1, now) { if (it == a) 1f else 0f }
    assertTrue(fired.isEmpty())
    assertEquals(1f, layer.filter(dev + 1, a, 1f))
  }

  @Test
  fun clearForgetsHeldButtons() {
    set(select, 1f)
    set(a, 1f)
    layer.clear()
    assertFalse(layer.filters(dev))
    assertEquals(1f, game(a))
  }
}
