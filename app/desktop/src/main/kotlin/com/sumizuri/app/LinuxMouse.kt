package com.sumizuri.app

import java.awt.AWTEvent
import java.awt.EventQueue
import java.awt.Toolkit
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent

// The buttons Java gives a sideways scroll on Linux, and the ones it gives the back and forward buttons of a mouse there.
private const val ScrollsLeft = 4
private const val ScrollsRight = 5
private const val BackButton = 6
private const val ForwardButton = 7

// How many lines one step of a wheel stands for, as Java says for a scroll up or down.
private const val StepLines = 3

// Java on Linux sends a sideways scroll of a touchpad or a wheel as presses of buttons 4 and 5, which the app would take for back and forward, and the real back and forward buttons as 6 and 7. This puts both right before anything hears them.
internal class LinuxMouse : EventQueue() {
    override fun dispatchEvent(event: AWTEvent) {
        super.dispatchEvent(if (event is MouseEvent) event.asMeant() ?: return else event)
    }

    companion object {
        fun install() = Toolkit.getDefaultToolkit().systemEventQueue.push(LinuxMouse())
    }
}

// The event this one stands for, or null for the parts of a sideways scroll that say nothing more, such as letting its button go.
internal fun MouseEvent.asMeant(): MouseEvent? = when (button) {
    ScrollsLeft, ScrollsRight -> if (id == MouseEvent.MOUSE_PRESSED) sidewaysScroll() else null
    BackButton, ForwardButton -> withButton(button - 2)
    else -> this
}

// Every system but Linux gives a sideways scroll as a turn of the wheel with Shift held.
private fun MouseEvent.sidewaysScroll() = MouseWheelEvent(
    component,
    MouseEvent.MOUSE_WHEEL,
    `when`,
    withoutSideButtons() or InputEvent.SHIFT_DOWN_MASK,
    x,
    y,
    xOnScreen,
    yOnScreen,
    0,
    false,
    MouseWheelEvent.WHEEL_UNIT_SCROLL,
    StepLines,
    if (button == ScrollsLeft) -1 else 1,
)

private fun MouseEvent.withButton(number: Int) = MouseEvent(
    component,
    id,
    `when`,
    if (id == MouseEvent.MOUSE_PRESSED) {
        withoutSideButtons() or InputEvent.getMaskForButton(number)
    } else {
        withoutSideButtons()
    },
    x,
    y,
    xOnScreen,
    yOnScreen,
    clickCount,
    isPopupTrigger,
    number,
)

// The keys and buttons held, without any of the side buttons.
private fun MouseEvent.withoutSideButtons(): Int = (ScrollsLeft..ForwardButton).fold(modifiersEx) { held, button ->
    held and InputEvent.getMaskForButton(button).inv()
}
