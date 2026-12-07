package com.ngstudio.carparkingmaster.game.input

import com.ngstudio.carparkingmaster.game.ControlState

/** Bridges hardware input (keyboard / tilt sensor) from the Activity to the running level. */
object ActiveInput {
    @Volatile var controls: Controls? = null
    @Volatile var state: ControlState? = null
    @Volatile var roll = 0f
}
